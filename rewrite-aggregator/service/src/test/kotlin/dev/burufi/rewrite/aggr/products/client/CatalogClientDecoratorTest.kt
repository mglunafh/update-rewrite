package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductInfo
import dev.burufi.rewrite.aggr.model.ResponseSection
import org.junit.jupiter.api.Assertions.assertEquals

/**
 * Tests [CatalogClient] and [CatalogClientHystrixDecorator] against WireMock.
 *
 * The shared base manually creates the Feign client and AspectJ decorator proxy;
 * no full-blown Spring Boot test or application context is started.
 */
class CatalogClientDecoratorTest :
    AbstractClientDecoratorTest<CatalogClient, CatalogClientHystrixDecorator, ProductInfo>() {

    override val clientClass = CatalogClient::class.java
    override val decoratorClass = CatalogClientHystrixDecorator::class.java
    override val endpointPath = "/catalog/details"
    override val providerName = "catalog"
    override val providerDisplayName = "Catalog"
    override val commandKey = "catalogDetails"
    override val successDataJson =
        """
        {
          "id": "product-100",
          "name": "Wireless keyboard",
          "description": "Compact wireless keyboard",
          "category": "Accessories"
        }
        """.trimIndent()

    override fun createDecorator(client: CatalogClient) =
        CatalogClientHystrixDecorator(
            client,
            AggregatorProperties(instanceId = "aggregator-test"),
            downstreamErrorResponseExtractor
        )

    override fun execute(
        decorator: CatalogClientHystrixDecorator,
        request: ProductDetailsRequest
    ): ResponseSection<ProductInfo> = decorator.getDetails(request)

    override fun assertBusinessData(data: ProductInfo) {
        assertEquals("product-100", data.id)
        assertEquals("Wireless keyboard", data.name)
    }
}
