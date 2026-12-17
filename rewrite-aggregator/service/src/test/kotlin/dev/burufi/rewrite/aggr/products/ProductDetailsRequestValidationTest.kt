package dev.burufi.rewrite.aggr.products

import dev.burufi.rewrite.aggr.products.client.AvailabilityClientResilienceDecorator
import dev.burufi.rewrite.aggr.products.client.CatalogClientResilienceDecorator
import dev.burufi.rewrite.aggr.products.client.PricingClientResilienceDecorator
import dev.burufi.rewrite.aggr.products.client.ProductResolverClientResilienceDecorator
import dev.burufi.rewrite.aggr.products.config.AggregatorConfig
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient

@WebFluxTest(ProductDetailsController::class)
@Import(ProductDetailsService::class, AggregatorConfig::class)
class ProductDetailsRequestValidationTest {

    @Autowired
    private lateinit var webClient: WebTestClient

    @MockBean
    private lateinit var productResolverClient: ProductResolverClientResilienceDecorator

    @MockBean
    private lateinit var catalogClient: CatalogClientResilienceDecorator

    @MockBean
    private lateinit var pricingClient: PricingClientResilienceDecorator

    @MockBean
    private lateinit var availabilityClient: AvailabilityClientResilienceDecorator

    @AfterEach
    fun verifyNoDownstreamCalls() {
        verifyNoInteractions(
            productResolverClient,
            catalogClient,
            pricingClient,
            availabilityClient
        )
    }

    @Test
    fun `rejects request without product id or name`() {
        assertBadRequest(
            """{"techData":{"requestId":"request-123"}}""",
            "Either productId or productName must be provided"
        )
    }

    @Test
    fun `rejects request with blank product id and name`() {
        assertBadRequest(
            """{"productId":" ","productName":"","techData":{"requestId":"request-123"}}""",
            "Either productId or productName must be provided"
        )
    }

    @Test
    fun `rejects missing request body`() {
        assertBadRequest(null, "Request body is missing or malformed")
    }

    @Test
    fun `rejects malformed request body`() {
        assertBadRequest(
            """{"productId":""",
            "Request body is missing or malformed"
        )
    }

    private fun assertBadRequest(content: String?, errorMessage: String) {
        val request = webClient.post()
            .uri("/products/details")
            .contentType(MediaType.APPLICATION_JSON)
        val bodySpec = if (content != null) {
            request.bodyValue(content)
        } else {
            request
        }

        bodySpec.exchange()
            .expectStatus().isBadRequest
            .expectBody()
            .jsonPath("$.resolution").doesNotExist()
            .jsonPath("$.product").doesNotExist()
            .jsonPath("$.price").doesNotExist()
            .jsonPath("$.availability").doesNotExist()
            .jsonPath("$.techData.requestId").isNotEmpty()
            .jsonPath("$.techData.serviceName").isEqualTo("aggregator")
            .jsonPath("$.techData.instanceId").isEqualTo("local")
            .jsonPath("$.techData.elapsedMs").isEqualTo(0)
            .jsonPath("$.techData.responseCode").isEqualTo("HTTP_ERROR")
            .jsonPath("$.techData.errorMessage").isEqualTo(errorMessage)
    }
}
