package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import dev.burufi.rewrite.aggr.model.PriceInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ResponseSection
import org.junit.jupiter.api.Assertions.assertEquals
import java.math.BigDecimal

/**
 * Tests [PricingClient] and [PricingClientHystrixDecorator] against WireMock.
 *
 * The shared base manually creates the Feign client and AspectJ decorator proxy;
 * no full-blown Spring Boot test or application context is started.
 */
class PricingClientDecoratorTest :
    AbstractClientDecoratorTest<PricingClient, PricingClientHystrixDecorator, PriceInfo>() {

    override val clientClass = PricingClient::class.java
    override val decoratorClass = PricingClientHystrixDecorator::class.java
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

    override fun createDecorator(client: PricingClient) =
        PricingClientHystrixDecorator(
            client,
            AggregatorProperties(instanceId = "aggregator-test"),
            downstreamErrorResponseExtractor
        )

    override fun execute(
        decorator: PricingClientHystrixDecorator,
        request: ProductDetailsRequest
    ): ResponseSection<PriceInfo> = decorator.getDetails(request)

    override fun assertBusinessData(data: PriceInfo) {
        assertEquals("product-100", data.productId)
        assertEquals(BigDecimal("79.90"), data.amount)
        assertEquals("EUR", data.currency)
    }
}
