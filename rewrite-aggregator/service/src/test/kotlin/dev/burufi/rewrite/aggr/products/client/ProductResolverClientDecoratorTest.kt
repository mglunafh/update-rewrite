package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductReference
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import org.junit.jupiter.api.Assertions.assertEquals

/**
 * Tests [ProductResolverClient] and [ProductResolverClientHystrixDecorator] against WireMock.
 *
 * The shared base manually creates the Feign client and AspectJ decorator proxy;
 * no full-blown Spring Boot test or application context is started.
 */
class ProductResolverClientDecoratorTest :
    AbstractClientDecoratorTest<ProductResolverClient, ProductResolverClientHystrixDecorator, ProductReference>() {

    override val clientClass = ProductResolverClient::class.java
    override val decoratorClass = ProductResolverClientHystrixDecorator::class.java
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

    override fun createDecorator(client: ProductResolverClient) =
        ProductResolverClientHystrixDecorator(
            client,
            AggregatorProperties(instanceId = "aggregator-test"),
            downstreamErrorResponseExtractor
        )

    override fun execute(
        decorator: ProductResolverClientHystrixDecorator,
        request: ProductDetailsRequest
    ): ResponseSection<ProductReference> = decorator.getDetails(request)

    override fun assertBusinessData(data: ProductReference) {
        assertEquals("product-100", data.productId)
        assertEquals("Wireless keyboard", data.name)
    }
}
