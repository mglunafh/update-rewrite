package dev.burufi.rewrite.aggr.downstream

import org.hamcrest.Matchers.greaterThanOrEqualTo
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@SpringBootTest
@AutoConfigureMockMvc
class DownstreamControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var properties: DownstreamProperties

    @Test
    fun `returns catalog data and propagated request id`() {
        mockMvc.perform(post("/catalog/details").request())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value("product-100"))
            .andExpect(jsonPath("$.data.name").value("Wireless keyboard"))
            .andExpect(jsonPath("$.techData.requestId").value(REQUEST_ID))
            .andExpect(jsonPath("$.techData.serviceName").value("catalog"))
            .andExpect(jsonPath("$.techData.responseCode").value("OK"))
            .andExpect(jsonPath("$.techData.errorMessage").doesNotExist())
    }

    @Test
    fun `returns pricing data and technical metadata`() {
        mockMvc.perform(post("/pricing/details").request())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.productId").value("product-100"))
            .andExpect(jsonPath("$.data.amount").value(79.9))
            .andExpect(jsonPath("$.data.currency").value("EUR"))
            .andExpect(jsonPath("$.techData.requestId").value(REQUEST_ID))
            .andExpect(jsonPath("$.techData.serviceName").value("pricing"))
    }

    @Test
    fun `returns availability data and technical metadata`() {
        mockMvc.perform(post("/availability/details").request())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.quantity").value(12))
            .andExpect(jsonPath("$.data.inStock").value(true))
            .andExpect(jsonPath("$.techData.requestId").value(REQUEST_ID))
            .andExpect(jsonPath("$.techData.serviceName").value("availability"))
    }

    @Test
    fun `returns not found with technical metadata`() {
        mockMvc.perform(post("/catalog/details").request("missing-product"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.data").doesNotExist())
            .andExpect(jsonPath("$.techData.requestId").value(REQUEST_ID))
            .andExpect(jsonPath("$.techData.responseCode").value("HTTP_ERROR"))
            .andExpect(
                jsonPath("$.techData.errorMessage")
                    .value("Product 'missing-product' was not found")
            )
    }

    @Test
    fun `returns configured HTTP failure with structured technical metadata`() {
        properties.pricing.failureStatus = 500
        try {
            mockMvc.perform(post("/pricing/details").request())
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.techData.requestId").value(REQUEST_ID))
                .andExpect(jsonPath("$.techData.serviceName").value("pricing"))
                .andExpect(jsonPath("$.techData.instanceId").value("local"))
                .andExpect(jsonPath("$.techData.elapsedMs").isNumber())
                .andExpect(jsonPath("$.techData.responseCode").value("HTTP_ERROR"))
                .andExpect(
                    jsonPath("$.techData.errorMessage")
                        .value("Request failed with configured HTTP status 500")
                )
        } finally {
            properties.pricing.failureStatus = null
        }
    }

    @Test
    fun `includes configured delay in elapsed time`() {
        properties.catalog.delayMs = 50
        try {
            mockMvc.perform(post("/catalog/details").request())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.techData.elapsedMs").value(greaterThanOrEqualTo(25)))
        } finally {
            properties.catalog.delayMs = 0
        }
    }

    @Test
    fun `generates request id when technical metadata is absent`() {
        mockMvc.perform(
            post("/catalog/details")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"productId":"product-100"}""")
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.techData.requestId").isNotEmpty())
    }

    @Test
    fun `resolves a product reference by product id`() {
        mockMvc.perform(post("/resolver/details").request())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.productId").value("product-100"))
            .andExpect(jsonPath("$.data.name").value("Wireless keyboard"))
            .andExpect(jsonPath("$.techData.requestId").value(REQUEST_ID))
            .andExpect(jsonPath("$.techData.serviceName").value("resolver"))
            .andExpect(jsonPath("$.techData.responseCode").value("OK"))
    }

    @Test
    fun `resolves a product reference by product name`() {
        mockMvc.perform(post("/resolver/details").requestWithName("External monitor"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.productId").value("product-200"))
            .andExpect(jsonPath("$.data.name").value("External monitor"))
            .andExpect(jsonPath("$.techData.requestId").value(REQUEST_ID))
    }

    @Test
    fun `returns not found when the product name cannot be resolved`() {
        mockMvc.perform(post("/resolver/details").requestWithName("Missing product"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.data").doesNotExist())
            .andExpect(jsonPath("$.techData.responseCode").value("HTTP_ERROR"))
            .andExpect(
                jsonPath("$.techData.errorMessage")
                    .value("Product with name 'Missing product' was not found")
            )
    }

    @Test
    fun `rejects a resolver request without product id or name`() {
        mockMvc.perform(
            post("/resolver/details")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"techData":{"requestId":"$REQUEST_ID"}}""")
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.data").doesNotExist())
            .andExpect(jsonPath("$.techData.responseCode").value("HTTP_ERROR"))
            .andExpect(
                jsonPath("$.techData.errorMessage")
                    .value("Either productId or productName must be provided")
            )
    }

    private fun MockHttpServletRequestBuilder.requestWithName(
        productName: String
    ): MockHttpServletRequestBuilder =
        contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {
                  "productName": "$productName",
                  "techData": {
                    "requestId": "$REQUEST_ID"
                  }
                }
                """.trimIndent()
            )

    private fun MockHttpServletRequestBuilder.request(
        productId: String = "product-100"
    ): MockHttpServletRequestBuilder =
        contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {
                  "productId": "$productId",
                  "techData": {
                    "requestId": "$REQUEST_ID"
                  }
                }
                """.trimIndent()
            )

    private companion object {
        const val REQUEST_ID = "request-123"
    }
}
