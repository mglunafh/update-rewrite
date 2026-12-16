package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductReference
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import dev.burufi.rewrite.aggr.products.config.ResilienceRegistries
import org.springframework.stereotype.Component

@Component
class ProductResolverClientResilienceDecorator(
    private val productResolverClient: ProductResolverClient,
    properties: AggregatorProperties,
    downstreamErrorResponseExtractor: DownstreamErrorResponseExtractor,
    resilienceRegistries: ResilienceRegistries
) : AbstractClientResilienceDecorator<ProductReference>(
    "resolver",
    "Resolver",
    "resolverDetails",
    "resolver",
    ProductReference::class.java,
    properties,
    downstreamErrorResponseExtractor,
    resilienceRegistries
) {
    fun getDetails(request: ProductDetailsRequest) =
        execute(request) { productResolverClient.getDetails(request) }
}
