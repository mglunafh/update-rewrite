package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductInfo
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono

/**
 * Tests [CatalogClient] and [CatalogClientResilienceDecorator] against WireMock.
 */
class CatalogClientDecoratorTest :
    AbstractClientDecoratorTest<CatalogClient, CatalogClientResilienceDecorator, ProductInfo>() {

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

    override fun createClient(webClient: WebClient) = CatalogClient(webClient)

    override fun createDecorator(client: CatalogClient) =
        CatalogClientResilienceDecorator(
            client,
            AggregatorProperties(instanceId = "aggregator-test"),
            downstreamErrorResponseExtractor,
            resilienceRegistries
        )

    override fun call(
        decorator: CatalogClientResilienceDecorator,
        request: ProductDetailsRequest
    ): Mono<ResponseSection<ProductInfo>> = decorator.getDetails(request)

    override fun assertBusinessData(data: ProductInfo) {
        assertEquals("product-100", data.id)
        assertEquals("Wireless keyboard", data.name)
    }
}
