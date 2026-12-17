package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.AvailabilityInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import dev.burufi.rewrite.aggr.products.config.ResilienceRegistries
import org.springframework.stereotype.Component

@Component
class AvailabilityClientResilienceDecorator(
    private val client: AvailabilityClient,
    properties: AggregatorProperties,
    downstreamErrorResponseExtractor: DownstreamErrorResponseExtractor,
    resilienceRegistries: ResilienceRegistries
) : AbstractClientResilienceDecorator<AvailabilityInfo>(
    "availability",
    "Availability",
    "availabilityDetails",
    "availability",
    AvailabilityInfo::class.java,
    properties,
    downstreamErrorResponseExtractor,
    resilienceRegistries
) {
    suspend fun getDetails(request: ProductDetailsRequest) =
        execute(request) { client.getDetails(request) }
}
