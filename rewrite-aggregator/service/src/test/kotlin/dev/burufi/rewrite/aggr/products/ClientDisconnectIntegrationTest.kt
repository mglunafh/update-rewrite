package dev.burufi.rewrite.aggr.products

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import dev.burufi.rewrite.aggr.products.config.ResilienceRegistries
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.Socket
import java.util.concurrent.TimeUnit

/**
 * Verifies that an inbound HTTP client disconnect cancels the aggregator request path.
 *
 * This recreates the situation where an external caller sends a valid
 * aggregation request to the running WebFlux server and then closes the
 * connection before the aggregator has received all downstream responses.
 * WebFlux cancels the canceled request handler coroutine, the service's
 * `coroutineScope` cancels its four child provider coroutines, and cancellation
 * propagates through the Resilience4j decorators to the WebClient calls.
 *
 * The test uses delayed WireMock responses so the downstream calls are still
 * in flight when the socket is closed. It then observes the bulkhead metrics:
 * all permits must return to their maximum well before the delayed provider
 * responses complete, proving that cancellation reached the decorators and
 * released the semaphore permits rather than waiting for or swallowing the
 * abandoned calls.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ClientDisconnectIntegrationTest {

    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var resilienceRegistries: ResilienceRegistries

    /**
     * Sends an aggregation request over a raw TCP socket, waits until all four
     * provider calls occupy their bulkhead permits, closes the socket, and then
     * asserts the permits are released while the provider responses are still
     * delayed.
     */
    @Test
    fun `client disconnect cancels provider calls and releases bulkhead permits`() {
        val bulkheads = BULKHEAD_KEYS.map { resilienceRegistries.bulkheads.bulkhead(it) }
        bulkheads.forEach { bulkhead ->
            assertEquals(
                bulkhead.bulkheadConfig.maxConcurrentCalls,
                bulkhead.metrics.availableConcurrentCalls
            )
        }

        val socket = Socket("localhost", port)
        socket.use { socket ->
            val body = """{"productId":"$PRODUCT_ID","techData":{"requestId":"$REQUEST_ID"}}"""
            val requestBytes = body.toByteArray()
            val headers = "POST /products/details HTTP/1.1\r\n" +
                    "Host: localhost:$port\r\n" +
                    "Content-Type: application/json\r\n" +
                    "Content-Length: ${requestBytes.size}\r\n" +
                    "Connection: close\r\n\r\n"

            socket.getOutputStream().apply {
                write(headers.toByteArray())
                write(requestBytes)
                flush()
            }

            awaitCondition(
                description = "all four provider calls to start",
                timeoutMs = 2_000
            ) {
                PROVIDER_PATHS.sumOf { requestCount(it) } == 4
            }
            awaitCondition(
                description = "all four bulkhead permits to be held",
                timeoutMs = 2_000
            ) {
                bulkheads.all {
                    it.metrics.availableConcurrentCalls == it.bulkheadConfig.maxConcurrentCalls - 1
                }
            }
        }

        awaitCondition(
            description = "bulkhead permits to be released after client disconnect",
            timeoutMs = 2_000
        ) {
            bulkheads.all {
                it.metrics.availableConcurrentCalls == it.bulkheadConfig.maxConcurrentCalls
            }
        }

        assertTrue(socket.isClosed)
        bulkheads.forEach { bulkhead ->
            assertEquals(
                bulkhead.bulkheadConfig.maxConcurrentCalls,
                bulkhead.metrics.availableConcurrentCalls
            )
        }
    }

    private fun awaitCondition(
        description: String,
        timeoutMs: Long,
        condition: () -> Boolean
    ) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (!condition() && System.nanoTime() < deadline) {
            Thread.sleep(10)
        }
        assertTrue(condition(), "Timed out waiting for $description")
    }

    private fun requestCount(path: String): Int =
        wireMock.findAll(postRequestedFor(urlEqualTo(path))).size

    private companion object {
        const val REQUEST_ID = "disconnect-request"
        const val PRODUCT_ID = "product-100"

        const val RESOLVER_PATH = "/resolver/details"
        const val CATALOG_PATH = "/catalog/details"
        const val PRICING_PATH = "/pricing/details"
        const val AVAILABILITY_PATH = "/availability/details"

        val PROVIDER_PATHS = listOf(RESOLVER_PATH, CATALOG_PATH, PRICING_PATH, AVAILABILITY_PATH)
        val BULKHEAD_KEYS = listOf("resolver", "catalog", "pricing", "availability")

        private val wireMock = WireMockServer(options().dynamicPort()).apply {
            start()
            PROVIDER_PATHS.forEach { path ->
                stubFor(
                    post(urlEqualTo(path)).willReturn(
                        aResponse()
                            .withStatus(200)
                            .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                            .withBody(successBody(path))
                            .withFixedDelay(5_000)
                    )
                )
            }
        }

        private fun successBody(path: String): String {
            val (serviceName, dataJson) = when (path) {
                RESOLVER_PATH -> "resolver" to """{"productId":"$PRODUCT_ID","name":"Wireless keyboard"}"""
                CATALOG_PATH -> "catalog" to
                    """{"id":"$PRODUCT_ID","name":"Wireless keyboard","description":"Compact wireless keyboard","category":"Accessories"}"""
                PRICING_PATH -> "pricing" to
                    """{"productId":"$PRODUCT_ID","amount":79.90,"currency":"EUR"}"""
                else -> "availability" to
                    """{"productId":"$PRODUCT_ID","quantity":12,"inStock":true}"""
            }
            return """
                {
                  "data": $dataJson,
                  "techData": {
                    "requestId": "$REQUEST_ID",
                    "serviceName": "$serviceName",
                    "instanceId": "$serviceName-downstream",
                    "elapsedMs": 3,
                    "responseCode": "OK",
                    "errorMessage": null
                  }
                }
            """.trimIndent()
        }

        @JvmStatic
        @DynamicPropertySource
        fun applicationProperties(registry: DynamicPropertyRegistry) {
            registry.add("downstream.resolver-url") { wireMock.baseUrl() }
            registry.add("downstream.catalog-url") { wireMock.baseUrl() }
            registry.add("downstream.pricing-url") { wireMock.baseUrl() }
            registry.add("downstream.availability-url") { wireMock.baseUrl() }
            registry.add("aggregator.instance-id") { "aggregator-disconnect-test" }
        }

        @JvmStatic
        @AfterAll
        fun stopWireMock() {
            wireMock.stop()
        }
    }
}
