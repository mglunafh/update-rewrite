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
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@WebMvcTest(ProductDetailsController::class)
@Import(ProductDetailsService::class, AggregatorConfig::class)
class ProductDetailsRequestValidationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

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
        val request = post("/products/details")
            .contentType(MediaType.APPLICATION_JSON)
        if (content != null) {
            request.content(content)
        }

        mockMvc.perform(request)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.resolution").doesNotExist())
            .andExpect(jsonPath("$.product").doesNotExist())
            .andExpect(jsonPath("$.price").doesNotExist())
            .andExpect(jsonPath("$.availability").doesNotExist())
            .andExpect(jsonPath("$.techData.requestId").isNotEmpty())
            .andExpect(jsonPath("$.techData.serviceName").value("aggregator"))
            .andExpect(jsonPath("$.techData.instanceId").value("local"))
            .andExpect(jsonPath("$.techData.elapsedMs").value(0))
            .andExpect(jsonPath("$.techData.responseCode").value("HTTP_ERROR"))
            .andExpect(jsonPath("$.techData.errorMessage").value(errorMessage))
    }
}
