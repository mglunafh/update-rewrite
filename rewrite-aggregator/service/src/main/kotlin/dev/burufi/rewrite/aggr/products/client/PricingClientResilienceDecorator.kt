package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.PriceInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import dev.burufi.rewrite.aggr.products.config.ResilienceRegistries
import org.springframework.stereotype.Component

@Component
class PricingClientResilienceDecorator(
    private val pricingClient: PricingClient,
    properties: AggregatorProperties,
    downstreamErrorResponseExtractor: DownstreamErrorResponseExtractor,
    resilienceRegistries: ResilienceRegistries
) : AbstractClientResilienceDecorator<PriceInfo>(
    "pricing",
    "Pricing",
    "pricingDetails",
    "pricing",
    PriceInfo::class.java,
    properties,
    downstreamErrorResponseExtractor,
    resilienceRegistries
) {
    fun getDetails(request: ProductDetailsRequest) =
        execute(request) { pricingClient.getDetails(request) }
}
