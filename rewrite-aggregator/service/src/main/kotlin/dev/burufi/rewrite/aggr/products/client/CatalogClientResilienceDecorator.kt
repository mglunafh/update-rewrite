package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductInfo
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import dev.burufi.rewrite.aggr.products.config.ResilienceRegistries
import org.springframework.stereotype.Component

@Component
class CatalogClientResilienceDecorator(
    private val catalogClient: CatalogClient,
    properties: AggregatorProperties,
    downstreamErrorResponseExtractor: DownstreamErrorResponseExtractor,
    resilienceRegistries: ResilienceRegistries
) : AbstractClientResilienceDecorator<ProductInfo>(
    "catalog",
    "Catalog",
    "catalogDetails",
    "catalog",
    ProductInfo::class.java,
    properties,
    downstreamErrorResponseExtractor,
    resilienceRegistries
) {
    fun getDetails(request: ProductDetailsRequest) =
        execute(request) { catalogClient.getDetails(request) }
}
