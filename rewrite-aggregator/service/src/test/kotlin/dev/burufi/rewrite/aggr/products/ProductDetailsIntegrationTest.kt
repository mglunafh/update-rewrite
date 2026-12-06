package dev.burufi.rewrite.aggr.products

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import com.github.tomakehurst.wiremock.http.Fault
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ProductDetailsIntegrationTest {

    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @BeforeEach
    fun resetWireMock() {
        wireMock.resetAll()
    }

    @Test
    fun `aggregates all sections using product id when id and name are present`() {
        stubAllProviders()

        val response = postDetails(
            """
            {
              "productId": "$PRODUCT_ID",
              "productName": "External monitor",
              "techData": {"requestId": "$REQUEST_ID"}
            }
            """.trimIndent()
        )
        val json = responseJson(response)

        assertEquals(HttpStatus.OK, response.statusCode)
        assertEquals(PRODUCT_ID, json.at("/resolution/data/productId").asText())
        assertEquals("Wireless keyboard", json.at("/resolution/data/name").asText())
        assertEquals(PRODUCT_ID, json.at("/product/data/id").asText())
        assertEquals(79.9, json.at("/price/data/amount").asDouble(), 0.0001)
        assertEquals(12, json.at("/availability/data/quantity").asInt())
        assertTrue(json.at("/availability/data/inStock").asBoolean())
        assertEquals(7, json.at("/price/techData/elapsedMs").asLong())
        assertEquals(REQUEST_ID, json.at("/techData/requestId").asText())
        assertEquals("aggregator", json.at("/techData/serviceName").asText())
        assertEquals(AGGREGATOR_INSTANCE, json.at("/techData/instanceId").asText())
        assertEquals("OK", json.at("/techData/responseCode").asText())
        assertTrue(json.at("/techData/errorMessage").isNull)

        PROVIDER_PATHS.forEach { path ->
            val downstreamRequest = downstreamRequest(path)
            assertEquals(PRODUCT_ID, downstreamRequest.at("/productId").asText())
            assertEquals(REQUEST_ID, downstreamRequest.at("/techData/requestId").asText())
        }
    }

    @Test
    fun `generates a request id and passes it to all providers`() {
        stubAllProviders(responseRequestId = "provider-response-id")

        val response = postDetails("""{"productId":"$PRODUCT_ID"}""")
        val json = responseJson(response)
        val generatedRequestId = json.at("/techData/requestId").asText()

        assertEquals(HttpStatus.OK, response.statusCode)
        assertTrue(generatedRequestId.isNotBlank())
        PROVIDER_PATHS.forEach { path ->
            assertEquals(
                generatedRequestId,
                downstreamRequest(path).at("/techData/requestId").asText()
            )
        }
    }

    @Test
    fun `resolves a product name and propagates the resolved id`() {
        stubAllProviders()

        val response = postDetails(
            """
            {
              "productName": "Wireless keyboard",
              "techData": {"requestId": "$REQUEST_ID"}
            }
            """.trimIndent()
        )
        val json = responseJson(response)

        assertEquals(HttpStatus.OK, response.statusCode)
        assertEquals(PRODUCT_ID, json.at("/resolution/data/productId").asText())
        assertEquals(PRODUCT_ID, json.at("/product/data/id").asText())
        assertEquals(
            "Wireless keyboard",
            downstreamRequest(RESOLVER_PATH).at("/productName").asText()
        )
        PROVIDER_PATHS.forEach { path ->
            assertEquals(REQUEST_ID, downstreamRequest(path).at("/techData/requestId").asText())
        }
        listOf(CATALOG_PATH, PRICING_PATH, AVAILABILITY_PATH).forEach { path ->
            assertEquals(PRODUCT_ID, downstreamRequest(path).at("/productId").asText())
        }
    }

    @Test
    fun `preserves failed name resolution and skips the remaining providers`() {
        val errorMessage = "Product with name 'Missing product' was not found"
        stubError(RESOLVER_PATH, "resolver", 404, 17, errorMessage)

        val response = postDetails(
            """
            {
              "productName": "Missing product",
              "techData": {"requestId": "$REQUEST_ID"}
            }
            """.trimIndent()
        )
        val json = responseJson(response)

        assertEquals(HttpStatus.OK, response.statusCode)
        assertTrue(json.at("/resolution/data").isNull)
        assertEquals("HTTP_ERROR", json.at("/resolution/techData/responseCode").asText())
        assertEquals("resolver-downstream", json.at("/resolution/techData/instanceId").asText())
        assertEquals(17, json.at("/resolution/techData/elapsedMs").asLong())
        assertEquals(errorMessage, json.at("/resolution/techData/errorMessage").asText())
        assertTrue(json.at("/product").isNull)
        assertTrue(json.at("/price").isNull)
        assertTrue(json.at("/availability").isNull)
        assertEquals("OK", json.at("/techData/responseCode").asText())

        assertEquals(1, requestCount(RESOLVER_PATH))
        assertEquals(0, requestCount(CATALOG_PATH))
        assertEquals(0, requestCount(PRICING_PATH))
        assertEquals(0, requestCount(AVAILABILITY_PATH))
    }

    @Test
    fun `reuses a structured provider error while retaining independent sections`() {
        stubResolverCatalogAndAvailability()
        val errorMessage = "Request failed with configured HTTP status 500"
        stubError(PRICING_PATH, "pricing", 500, 23, errorMessage)

        val response = postDetails(requestWithId())
        val json = responseJson(response)

        assertEquals(HttpStatus.OK, response.statusCode)
        assertTrue(json.at("/resolution/data").isObject)
        assertTrue(json.at("/product/data").isObject)
        assertTrue(json.at("/availability/data").isObject)
        assertTrue(json.at("/price/data").isNull)
        assertEquals("pricing", json.at("/price/techData/serviceName").asText())
        assertEquals("pricing-downstream", json.at("/price/techData/instanceId").asText())
        assertEquals(23, json.at("/price/techData/elapsedMs").asLong())
        assertEquals("HTTP_ERROR", json.at("/price/techData/responseCode").asText())
        assertEquals(errorMessage, json.at("/price/techData/errorMessage").asText())
        assertEquals("OK", json.at("/techData/responseCode").asText())
    }

    @Test
    fun `returns a local fallback for a provider connection failure`() {
        stubResolverCatalogAndAvailability()
        wireMock.stubFor(
            post(urlEqualTo(PRICING_PATH))
                .willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE))
        )

        val response = postDetails(requestWithId())
        val json = responseJson(response)

        assertEquals(HttpStatus.OK, response.statusCode)
        assertTrue(json.at("/resolution/data").isObject)
        assertTrue(json.at("/product/data").isObject)
        assertTrue(json.at("/availability/data").isObject)
        assertTrue(json.at("/price/data").isNull)
        assertEquals("CONNECTION_ERROR", json.at("/price/techData/responseCode").asText())
        assertEquals(AGGREGATOR_INSTANCE, json.at("/price/techData/instanceId").asText())
        assertEquals(
            "Could not connect to pricing service",
            json.at("/price/techData/errorMessage").asText()
        )
    }

    @Test
    fun `returns multiple local fallbacks while retaining successful sections`() {
        stubSuccess(RESOLVER_PATH, "resolver", RESOLUTION_DATA)
        stubSuccess(CATALOG_PATH, "catalog", PRODUCT_DATA)
        wireMock.stubFor(
            post(urlEqualTo(PRICING_PATH))
                .willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE))
        )
        wireMock.stubFor(
            post(urlEqualTo(AVAILABILITY_PATH))
                .willReturn(aResponse().withStatus(503))
        )

        val response = postDetails(requestWithId())
        val json = responseJson(response)

        assertEquals(HttpStatus.OK, response.statusCode)
        assertTrue(json.at("/resolution/data").isObject)
        assertTrue(json.at("/product/data").isObject)
        assertTrue(json.at("/price/data").isNull)
        assertTrue(json.at("/availability/data").isNull)
        assertEquals("CONNECTION_ERROR", json.at("/price/techData/responseCode").asText())
        assertEquals("HTTP_ERROR", json.at("/availability/techData/responseCode").asText())
        assertEquals(AGGREGATOR_INSTANCE, json.at("/price/techData/instanceId").asText())
        assertEquals(AGGREGATOR_INSTANCE, json.at("/availability/techData/instanceId").asText())
        assertEquals(REQUEST_ID, json.at("/price/techData/requestId").asText())
        assertEquals(REQUEST_ID, json.at("/availability/techData/requestId").asText())
        assertEquals("OK", json.at("/techData/responseCode").asText())
    }

    @Test
    fun `returns a local timeout fallback without failing independent sections`() {
        stubAllProviders(pricingDelayMs = 2_100)

        val response = postDetails(requestWithId())
        val json = responseJson(response)

        assertEquals(HttpStatus.OK, response.statusCode)
        assertTrue(json.at("/resolution/data").isObject)
        assertTrue(json.at("/product/data").isObject)
        assertTrue(json.at("/availability/data").isObject)
        assertTrue(json.at("/price/data").isNull)
        assertEquals("TIMEOUT", json.at("/price/techData/responseCode").asText())
        assertEquals(AGGREGATOR_INSTANCE, json.at("/price/techData/instanceId").asText())
        assertEquals("Pricing request timed out", json.at("/price/techData/errorMessage").asText())
        assertTrue(json.at("/price/techData/elapsedMs").asLong() > 0)
    }

    @Test
    fun `returns a safe structured error response for unexpected aggregation failure`() {
        wireMock.stubFor(
            post(urlEqualTo(RESOLVER_PATH)).willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .withBody("""{"data":$RESOLUTION_DATA,"techData":null}""")
            )
        )

        val response = postDetails(
            """
            {
              "productName": "Wireless keyboard",
              "techData": {"requestId": "$REQUEST_ID"}
            }
            """.trimIndent()
        )
        val json = responseJson(response)

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.statusCode)
        assertTrue(json.at("/resolution").isNull)
        assertTrue(json.at("/product").isNull)
        assertTrue(json.at("/price").isNull)
        assertTrue(json.at("/availability").isNull)
        assertTrue(json.at("/techData/requestId").asText().isNotBlank())
        assertEquals("aggregator", json.at("/techData/serviceName").asText())
        assertEquals(AGGREGATOR_INSTANCE, json.at("/techData/instanceId").asText())
        assertEquals("UNKNOWN", json.at("/techData/responseCode").asText())
        assertEquals(
            "Product details aggregation failed",
            json.at("/techData/errorMessage").asText()
        )
        assertEquals(1, requestCount(RESOLVER_PATH))
        assertEquals(0, requestCount(CATALOG_PATH))
        assertEquals(0, requestCount(PRICING_PATH))
        assertEquals(0, requestCount(AVAILABILITY_PATH))
    }

    @Test
    fun `calls independent providers concurrently for an id based request`() {
        stubAllProviders(delayMs = 500)

        val response = postDetails(requestWithId())
        val json = responseJson(response)
        val elapsedMs = json.at("/techData/elapsedMs").asLong()

        assertEquals(HttpStatus.OK, response.statusCode)
        PROVIDER_PATHS.forEach { path -> assertEquals(1, requestCount(path)) }
        assertTrue(
            elapsedMs < 1_500,
            "Four 500 ms calls executed sequentially would take about 2000 ms; actual was $elapsedMs ms"
        )
    }

    private fun postDetails(content: String): ResponseEntity<String> {
        val headers = HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }
        return restTemplate.postForEntity(
            "/products/details",
            HttpEntity(content, headers),
            String::class.java
        )
    }

    private fun responseJson(response: ResponseEntity<String>): JsonNode =
        objectMapper.readTree(response.body ?: throw AssertionError("Response body is missing"))

    private fun requestWithId() =
        """{"productId":"$PRODUCT_ID","techData":{"requestId":"$REQUEST_ID"}}"""

    private fun stubAllProviders(
        delayMs: Int = 0,
        pricingDelayMs: Int = delayMs,
        responseRequestId: String = REQUEST_ID
    ) {
        stubSuccess(RESOLVER_PATH, "resolver", RESOLUTION_DATA, delayMs, responseRequestId)
        stubSuccess(CATALOG_PATH, "catalog", PRODUCT_DATA, delayMs, responseRequestId)
        stubSuccess(PRICING_PATH, "pricing", PRICE_DATA, pricingDelayMs, responseRequestId)
        stubSuccess(AVAILABILITY_PATH, "availability", AVAILABILITY_DATA, delayMs, responseRequestId)
    }

    private fun stubResolverCatalogAndAvailability() {
        stubSuccess(RESOLVER_PATH, "resolver", RESOLUTION_DATA)
        stubSuccess(CATALOG_PATH, "catalog", PRODUCT_DATA)
        stubSuccess(AVAILABILITY_PATH, "availability", AVAILABILITY_DATA)
    }

    private fun stubSuccess(
        path: String,
        serviceName: String,
        dataJson: String,
        delayMs: Int = 0,
        responseRequestId: String = REQUEST_ID
    ) {
        stubJson(
            path,
            200,
            """
            {
              "data": $dataJson,
              "techData": {
                "requestId": "$responseRequestId",
                "serviceName": "$serviceName",
                "instanceId": "$serviceName-downstream",
                "elapsedMs": 7,
                "responseCode": "OK",
                "errorMessage": null
              }
            }
            """.trimIndent(),
            delayMs
        )
    }

    private fun stubError(
        path: String,
        serviceName: String,
        status: Int,
        elapsedMs: Int,
        errorMessage: String
    ) {
        stubJson(
            path,
            status,
            """
            {
              "data": null,
              "techData": {
                "requestId": "$REQUEST_ID",
                "serviceName": "$serviceName",
                "instanceId": "$serviceName-downstream",
                "elapsedMs": $elapsedMs,
                "responseCode": "HTTP_ERROR",
                "errorMessage": "$errorMessage"
              }
            }
            """.trimIndent()
        )
    }

    private fun stubJson(path: String, status: Int, body: String, delayMs: Int = 0) {
        val response = aResponse()
            .withStatus(status)
            .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .withBody(body)
        wireMock.stubFor(
            post(urlEqualTo(path)).willReturn(
                if (delayMs > 0) response.withFixedDelay(delayMs) else response
            )
        )
    }

    private fun downstreamRequest(path: String): JsonNode {
        val requests = wireMock.findAll(postRequestedFor(urlEqualTo(path)))
        assertEquals(1, requests.size, "Expected one request to $path")
        return objectMapper.readTree(requests.single().bodyAsString)
    }

    private fun requestCount(path: String): Int =
        wireMock.findAll(postRequestedFor(urlEqualTo(path))).size

    private companion object {
        const val REQUEST_ID = "request-123"
        const val PRODUCT_ID = "product-100"
        const val AGGREGATOR_INSTANCE = "aggregator-integration-test"

        const val RESOLVER_PATH = "/resolver/details"
        const val CATALOG_PATH = "/catalog/details"
        const val PRICING_PATH = "/pricing/details"
        const val AVAILABILITY_PATH = "/availability/details"

        const val RESOLUTION_DATA =
            """{"productId":"product-100","name":"Wireless keyboard"}"""
        const val PRODUCT_DATA =
            """{"id":"product-100","name":"Wireless keyboard","description":"Compact wireless keyboard","category":"Accessories"}"""
        const val PRICE_DATA =
            """{"productId":"product-100","amount":79.90,"currency":"EUR"}"""
        const val AVAILABILITY_DATA =
            """{"productId":"product-100","quantity":12,"inStock":true}"""

        val PROVIDER_PATHS = listOf(RESOLVER_PATH, CATALOG_PATH, PRICING_PATH, AVAILABILITY_PATH)

        private val wireMock = WireMockServer(options().dynamicPort()).apply { start() }

        @JvmStatic
        @DynamicPropertySource
        fun applicationProperties(registry: DynamicPropertyRegistry) {
            registry.add("downstream.resolver-url") { wireMock.baseUrl() }
            registry.add("downstream.catalog-url") { wireMock.baseUrl() }
            registry.add("downstream.pricing-url") { wireMock.baseUrl() }
            registry.add("downstream.availability-url") { wireMock.baseUrl() }
            registry.add("aggregator.instance-id") { AGGREGATOR_INSTANCE }
        }

        @JvmStatic
        @AfterAll
        fun stopWireMock() {
            wireMock.stop()
        }
    }
}
