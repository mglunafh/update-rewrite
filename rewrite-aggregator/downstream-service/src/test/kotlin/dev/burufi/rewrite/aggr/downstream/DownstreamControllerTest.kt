package dev.burufi.rewrite.aggr.downstream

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
    fun `generates request id when technical metadata is absent`() {
        mockMvc.perform(
            post("/catalog/details")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"productId":"product-100"}""")
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.techData.requestId").isNotEmpty())
    }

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
