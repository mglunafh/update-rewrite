package dev.burufi.rewrite.aggr.products.client

import com.fasterxml.jackson.databind.ObjectMapper
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import com.github.tomakehurst.wiremock.http.Fault
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.RequestTechData
import dev.burufi.rewrite.aggr.model.ResponseCode
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.products.config.ResilienceRegistries
import feign.Feign
import feign.Request
import feign.Retryer
import feign.jackson.JacksonDecoder
import feign.jackson.JacksonEncoder
import io.github.resilience4j.bulkhead.BulkheadConfig
import io.github.resilience4j.bulkhead.BulkheadRegistry
import io.github.resilience4j.circuitbreaker.CircuitBreaker
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import io.github.resilience4j.timelimiter.TimeLimiterConfig
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.cloud.openfeign.support.SpringMvcContract
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Shared Feign and Resilience4j decorator tests against a WireMock server.
 *
 * The test manually creates each Feign client and decorator with fresh registries.
 * It does not start a full-blown Spring Boot test or application context.
 *
 * @param C The Feign client interface type.
 * @param D The resilience decorator type that calls the Feign client.
 * @param T The business data type contained in the client's [ResponseSection].
 */
abstract class AbstractClientDecoratorTest<C : Any, D : Any, T : Any> {

    protected val downstreamErrorResponseExtractor = DownstreamErrorResponseExtractor(ObjectMapper())

    protected abstract val clientClass: Class<C>
    protected abstract val endpointPath: String
    protected abstract val providerName: String
    protected abstract val providerDisplayName: String
    protected abstract val commandKey: String
    protected abstract val successDataJson: String

    protected abstract fun createDecorator(client: C): D
    protected abstract fun execute(decorator: D, request: ProductDetailsRequest): ResponseSection<T>
    protected abstract fun assertBusinessData(data: T)

    protected lateinit var resilienceRegistries: ResilienceRegistries

    private lateinit var wireMock: WireMockServer

    @BeforeEach
    fun startWireMock() {
        resilienceRegistries = ResilienceRegistries.createDefault()
        wireMock = WireMockServer(options().dynamicPort())
        wireMock.start()
    }

    @AfterEach
    fun cleanUp() {
        wireMock.stop()
    }

    @Test
    fun `returns the provider section when the request succeeds`() {
        stubResponse(successResponse())

        val response = execute(resilienceDecorator(), request())

        assertProviderSuccess(response)
        verifyRequestId()
    }

    @ParameterizedTest
    @ValueSource(ints = [400, 404, 500, 503])
    fun `returns HTTP_ERROR fallback when the provider returns an error`(status: Int) {
        stubResponse(aResponse().withStatus(status))

        val response = execute(resilienceDecorator(), request())

        assertFallback(
            response,
            ResponseCode.HTTP_ERROR,
            "$providerDisplayName service returned HTTP $status"
        )
        verifyRequestId()
    }

    @ParameterizedTest
    @ValueSource(ints = [400, 500])
    fun `reuses structured downstream HTTP error response`(status: Int) {
        stubResponse(
            aResponse()
                .withStatus(status)
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(structuredErrorBody(status))
        )

        val response = execute(resilienceDecorator(), request())

        assertNull(response.data)
        assertEquals(REQUEST_ID, response.techData.requestId)
        assertEquals(providerName, response.techData.serviceName)
        assertEquals("$providerName-test", response.techData.instanceId)
        assertEquals(23, response.techData.elapsedMs)
        assertEquals(ResponseCode.HTTP_ERROR, response.techData.responseCode)
        assertEquals(
            "Request failed with configured HTTP status $status",
            response.techData.errorMessage
        )
        verifyRequestId()
    }

    @Test
    fun `returns generic HTTP_ERROR fallback when downstream error body is malformed`() {
        stubResponse(
            aResponse()
                .withStatus(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody("{not-json")
        )

        val response = execute(resilienceDecorator(), request())

        assertFallback(
            response,
            ResponseCode.HTTP_ERROR,
            "$providerDisplayName service returned HTTP 500"
        )
        verifyRequestId()
    }

    @Test
    fun `returns generic HTTP_ERROR fallback when downstream error body has no tech data`() {
        stubResponse(
            aResponse()
                .withStatus(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody("""{"data":null}""")
        )

        val response = execute(resilienceDecorator(), request())

        assertFallback(
            response,
            ResponseCode.HTTP_ERROR,
            "$providerDisplayName service returned HTTP 500"
        )
        verifyRequestId()
    }

    @Test
    fun `returns TIMEOUT fallback when time limiter times out before Feign`() {
        configureTimeLimiter(timeoutMs = 150)
        stubResponse(successResponse(delayMs = 1_000))

        val response = execute(resilienceDecorator(readTimeoutMs = 2_000), request())

        assertFallback(response, ResponseCode.TIMEOUT, "$providerDisplayName request timed out")
        verifyRequestId()
    }

    @Test
    fun `returns TIMEOUT fallback when Feign read times out before time limiter`() {
        configureTimeLimiter(timeoutMs = 2_000)
        stubResponse(successResponse(delayMs = 1_000))

        val response = execute(resilienceDecorator(readTimeoutMs = 100), request())

        assertFallback(response, ResponseCode.TIMEOUT, "$providerDisplayName request timed out")
        verifyRequestId()
    }

    @Test
    fun `returns CONNECTION_ERROR fallback when the connection fails`() {
        stubResponse(aResponse().withFault(Fault.EMPTY_RESPONSE))

        val response = execute(resilienceDecorator(), request())

        assertFallback(
            response,
            ResponseCode.CONNECTION_ERROR,
            "Could not connect to $providerName service"
        )
    }

    @Test
    fun `returns CIRCUIT_OPEN fallback without calling the provider when the circuit is open`() {
        configureCircuitBreaker(requestVolumeThreshold = 2, sleepWindowMs = 5_000)
        stubResponse(aResponse().withStatus(HttpStatus.SERVICE_UNAVAILABLE.value()))
        val decorator = resilienceDecorator()

        val first = execute(decorator, request())
        val second = execute(decorator, request())
        awaitCircuitOpen()
        val third = execute(decorator, request())

        assertFallback(first, ResponseCode.HTTP_ERROR, "$providerDisplayName service returned HTTP 503")
        assertFallback(second, ResponseCode.HTTP_ERROR, "$providerDisplayName service returned HTTP 503")
        assertFallback(third, ResponseCode.CIRCUIT_OPEN, "$providerDisplayName circuit is open")
        verifyRequestId(expectedRequests = 2)
    }

    @Test
    fun `allows a request after the circuit sleep window and closes the circuit on success`() {
        configureCircuitBreaker(requestVolumeThreshold = 1, sleepWindowMs = 150)
        stubResponse(aResponse().withStatus(HttpStatus.SERVICE_UNAVAILABLE.value()))
        val decorator = resilienceDecorator()

        val failure = execute(decorator, request())
        assertFallback(failure, ResponseCode.HTTP_ERROR, "$providerDisplayName service returned HTTP 503")
        awaitCircuitOpen()
        verifyRequestId(expectedRequests = 1)

        wireMock.resetMappings()
        stubResponse(successResponse())
        Thread.sleep(350)

        val recovered = execute(decorator, request())

        assertProviderSuccess(recovered)
        assertEquals(CircuitBreaker.State.CLOSED, circuitBreaker().state)
        verifyRequestId(expectedRequests = 2)
    }

    @Test
    fun `records structured downstream errors as circuit failures before reusing the response`() {
        configureCircuitBreaker(requestVolumeThreshold = 1, sleepWindowMs = 5_000)
        stubResponse(
            aResponse()
                .withStatus(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(structuredErrorBody(HttpStatus.INTERNAL_SERVER_ERROR.value()))
        )

        val response = execute(resilienceDecorator(), request())

        assertNull(response.data)
        assertEquals(23, response.techData.elapsedMs)
        assertEquals(ResponseCode.HTTP_ERROR, response.techData.responseCode)
        awaitCircuitOpen()
        verifyRequestId()
    }

    @Test
    fun `records time limiter timeouts as circuit failures before fallback`() {
        configureCircuitBreaker(requestVolumeThreshold = 1, sleepWindowMs = 5_000)
        configureTimeLimiter(timeoutMs = 150)
        stubResponse(successResponse(delayMs = 1_000))

        val response = execute(resilienceDecorator(readTimeoutMs = 2_000), request())

        assertFallback(response, ResponseCode.TIMEOUT, "$providerDisplayName request timed out")
        awaitCircuitOpen()
        verifyRequestId()
    }

    @Test
    fun `returns UNKNOWN fallback and releases the semaphore after bulkhead rejection`() {
        configureBulkhead(maxConcurrentCalls = 1)
        stubResponse(successResponse(delayMs = 250))
        val decorator = resilienceDecorator()
        val first = CompletableFuture.supplyAsync { execute(decorator, request()) }

        try {
            awaitProviderRequests(expectedRequests = 1)

            val rejected = execute(decorator, request())

            assertFallback(rejected, ResponseCode.UNKNOWN, "$providerDisplayName request failed")
            assertProviderSuccess(first.get(2, TimeUnit.SECONDS))
            assertProviderSuccess(execute(decorator, request()))
            verifyRequestId(expectedRequests = 2)
        } finally {
            first.cancel(true)
        }
    }

    @Test
    fun `returns UNKNOWN fallback without exposing decoder failure details`() {
        stubResponse(
            aResponse()
                .withStatus(HttpStatus.OK.value())
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody("{not-json")
        )

        val response = execute(resilienceDecorator(), request())

        assertFallback(response, ResponseCode.UNKNOWN, "$providerDisplayName request failed")
        verifyRequestId()
    }

    @Test
    fun `fallback tolerates missing request metadata`() {
        stubResponse(aResponse().withStatus(HttpStatus.SERVICE_UNAVAILABLE.value()))

        val response = execute(
            resilienceDecorator(),
            ProductDetailsRequest("product-100", null, null)
        )

        assertNull(response.data)
        assertEquals("", response.techData.requestId)
        assertEquals(ResponseCode.HTTP_ERROR, response.techData.responseCode)
    }

    private fun resilienceDecorator(readTimeoutMs: Long = 2_000): D {
        val client = Feign.builder()
            .contract(SpringMvcContract())
            .encoder(JacksonEncoder())
            .decoder(JacksonDecoder())
            .options(
                Request.Options(
                    1_000,
                    TimeUnit.MILLISECONDS,
                    readTimeoutMs,
                    TimeUnit.MILLISECONDS,
                    true
                )
            )
            .retryer(Retryer.NEVER_RETRY)
            .target(clientClass, wireMock.baseUrl())
        return createDecorator(client)
    }

    private fun configureTimeLimiter(timeoutMs: Long) {
        val config = TimeLimiterConfig.custom()
            .timeoutDuration(Duration.ofMillis(timeoutMs))
            .cancelRunningFuture(true)
            .build()
        resilienceRegistries = resilienceRegistries.copy(
            timeLimiters = TimeLimiterRegistry.of(config)
        )
    }

    private fun configureCircuitBreaker(requestVolumeThreshold: Int, sleepWindowMs: Long) {
        val config = CircuitBreakerConfig.custom()
            .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.TIME_BASED)
            .slidingWindowSize(10)
            .minimumNumberOfCalls(requestVolumeThreshold)
            .failureRateThreshold(50f)
            .waitDurationInOpenState(Duration.ofMillis(sleepWindowMs))
            .permittedNumberOfCallsInHalfOpenState(1)
            .build()
        resilienceRegistries = resilienceRegistries.copy(
            circuitBreakers = CircuitBreakerRegistry.of(config)
        )
    }

    private fun configureBulkhead(maxConcurrentCalls: Int) {
        val config = BulkheadConfig.custom()
            .maxConcurrentCalls(maxConcurrentCalls)
            .maxWaitDuration(Duration.ZERO)
            .build()
        resilienceRegistries = resilienceRegistries.copy(
            bulkheads = BulkheadRegistry.of(config)
        )
    }

    private fun circuitBreaker(): CircuitBreaker =
        resilienceRegistries.circuitBreakers.circuitBreaker(commandKey)

    private fun awaitCircuitOpen() {
        val circuitBreaker = circuitBreaker()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        while (circuitBreaker.state != CircuitBreaker.State.OPEN && System.nanoTime() < deadline) {
            Thread.sleep(10)
        }
        assertTrue(circuitBreaker.state == CircuitBreaker.State.OPEN) {
            "$providerDisplayName circuit did not open"
        }
    }

    private fun awaitProviderRequests(expectedRequests: Int) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        while (requestCount() < expectedRequests && System.nanoTime() < deadline) {
            Thread.sleep(10)
        }
        assertEquals(expectedRequests, requestCount())
    }

    private fun requestCount(): Int =
        wireMock.findAll(postRequestedFor(urlEqualTo(endpointPath))).size

    private fun stubResponse(response: ResponseDefinitionBuilder) {
        wireMock.stubFor(post(urlEqualTo(endpointPath)).willReturn(response))
    }

    private fun successResponse(delayMs: Int = 0): ResponseDefinitionBuilder {
        val response = aResponse()
            .withStatus(HttpStatus.OK.value())
            .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .withBody(successBody())
        return if (delayMs > 0) response.withFixedDelay(delayMs) else response
    }

    private fun structuredErrorBody(status: Int) =
        """
        {
          "data": null,
          "techData": {
            "requestId": "$REQUEST_ID",
            "serviceName": "$providerName",
            "instanceId": "$providerName-test",
            "elapsedMs": 23,
            "responseCode": "HTTP_ERROR",
            "errorMessage": "Request failed with configured HTTP status $status"
          }
        }
        """.trimIndent()

    private fun successBody() =
        """
        {
          "data": $successDataJson,
          "techData": {
            "requestId": "$REQUEST_ID",
            "serviceName": "$providerName",
            "instanceId": "$providerName-test",
            "elapsedMs": 3,
            "responseCode": "OK",
            "errorMessage": null
          }
        }
        """.trimIndent()

    private fun assertProviderSuccess(response: ResponseSection<T>) {
        assertBusinessData(response.data)
        assertEquals(REQUEST_ID, response.techData.requestId)
        assertEquals("$providerName-test", response.techData.instanceId)
        assertEquals(ResponseCode.OK, response.techData.responseCode)
    }

    private fun assertFallback(
        response: ResponseSection<T>,
        responseCode: String,
        errorMessage: String
    ) {
        assertNull(response.data)
        assertEquals(REQUEST_ID, response.techData.requestId)
        assertEquals(providerName, response.techData.serviceName)
        assertEquals(AGGREGATOR_INSTANCE_ID, response.techData.instanceId)
        assertEquals(responseCode, response.techData.responseCode)
        assertEquals(errorMessage, response.techData.errorMessage)
    }

    private fun verifyRequestId(expectedRequests: Int = 1) {
        wireMock.verify(
            expectedRequests,
            postRequestedFor(urlEqualTo(endpointPath))
                .withRequestBody(
                    matchingJsonPath("$.techData.requestId", equalTo(REQUEST_ID))
                )
        )
    }

    private fun request() = ProductDetailsRequest(
        "product-100",
        null,
        RequestTechData(REQUEST_ID)
    )

    private companion object {
        const val REQUEST_ID = "request-123"
        const val AGGREGATOR_INSTANCE_ID = "aggregator-test"
    }
}
