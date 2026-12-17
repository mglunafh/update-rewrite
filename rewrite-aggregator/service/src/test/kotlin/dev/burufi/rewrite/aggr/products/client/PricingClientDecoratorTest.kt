package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.PriceInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono
import java.math.BigDecimal

/**
 * Tests [PricingClient] and [PricingClientResilienceDecorator] against WireMock.
 */
class PricingClientDecoratorTest :
    AbstractClientDecoratorTest<PricingClient, PricingClientResilienceDecorator, PriceInfo>() {

    override val endpointPath = "/pricing/details"
    override val providerName = "pricing"
    override val providerDisplayName = "Pricing"
    override val commandKey = "pricingDetails"
    override val successDataJson =
        """
        {
          "productId": "product-100",
          "amount": 79.90,
          "currency": "EUR"
        }
        """.trimIndent()

    override fun createClient(webClient: WebClient) = PricingClient(webClient)

    override fun createDecorator(client: PricingClient) =
        PricingClientResilienceDecorator(
            client,
            AggregatorProperties(instanceId = "aggregator-test"),
            downstreamErrorResponseExtractor,
            resilienceRegistries
        )

    override fun call(
        decorator: PricingClientResilienceDecorator,
        request: ProductDetailsRequest
    ): Mono<ResponseSection<PriceInfo>> = decorator.getDetails(request)

    override fun assertBusinessData(data: PriceInfo) {
        assertEquals("product-100", data.productId)
        assertEquals(BigDecimal("79.90"), data.amount)
        assertEquals("EUR", data.currency)
    }
}
