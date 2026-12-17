package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductReference
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono

/**
 * Tests [ProductResolverClient] and [ProductResolverClientResilienceDecorator] against WireMock.
 */
class ProductResolverClientDecoratorTest :
    AbstractClientDecoratorTest<ProductResolverClient, ProductResolverClientResilienceDecorator, ProductReference>() {

    override val endpointPath = "/resolver/details"
    override val providerName = "resolver"
    override val providerDisplayName = "Resolver"
    override val commandKey = "resolverDetails"
    override val successDataJson =
        """
        {
          "productId": "product-100",
          "name": "Wireless keyboard"
        }
        """.trimIndent()

    override fun createClient(webClient: WebClient) = ProductResolverClient(webClient)

    override fun createDecorator(client: ProductResolverClient) =
        ProductResolverClientResilienceDecorator(
            client,
            AggregatorProperties(instanceId = "aggregator-test"),
            downstreamErrorResponseExtractor,
            resilienceRegistries
        )

    override fun call(
        decorator: ProductResolverClientResilienceDecorator,
        request: ProductDetailsRequest
    ): Mono<ResponseSection<ProductReference>> = decorator.getDetails(request)

    override fun assertBusinessData(data: ProductReference) {
        assertEquals("product-100", data.productId)
        assertEquals("Wireless keyboard", data.name)
    }
}
