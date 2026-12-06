package dev.burufi.rewrite.aggr.products

import dev.burufi.rewrite.aggr.model.AvailabilityInfo
import dev.burufi.rewrite.aggr.model.PriceInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductDetailsResponse
import dev.burufi.rewrite.aggr.model.ProductInfo
import dev.burufi.rewrite.aggr.model.ProductReference
import dev.burufi.rewrite.aggr.model.RequestTechData
import dev.burufi.rewrite.aggr.model.ResponseCode
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.model.ResponseTechData
import dev.burufi.rewrite.aggr.products.client.AvailabilityClientHystrixDecorator
import dev.burufi.rewrite.aggr.products.client.CatalogClientHystrixDecorator
import dev.burufi.rewrite.aggr.products.client.PricingClientHystrixDecorator
import dev.burufi.rewrite.aggr.products.client.ProductResolverClientHystrixDecorator
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import org.springframework.stereotype.Service
import reactor.core.publisher.Mono
import java.util.UUID
import java.util.concurrent.TimeUnit

@Service
class ProductDetailsService(
    private val productResolverClient: ProductResolverClientHystrixDecorator,
    private val catalogClient: CatalogClientHystrixDecorator,
    private val pricingClient: PricingClientHystrixDecorator,
    private val availabilityClient: AvailabilityClientHystrixDecorator,
    private val properties: AggregatorProperties
) {

    fun getDetails(request: ProductDetailsRequest): ProductDetailsResponse {
        val normalizedRequest = normalizeRequest(request)
        val requestId = normalizedRequest.techData.requestId
        val startedAtNanos = System.nanoTime()

        val response = if (!normalizedRequest.productId.isNullOrBlank()) {
            aggregateByProductId(normalizedRequest, requestId, startedAtNanos)
        } else {
            aggregateByProductName(normalizedRequest, requestId, startedAtNanos)
        }

        return response.block()!!
    }

    private fun aggregateByProductId(
        request: ProductDetailsRequest,
        requestId: String,
        startedAtNanos: Long
    ): Mono<ProductDetailsResponse> =
        Mono.zip(
            resolve(request),
            getCatalogDetails(request),
            getPricingDetails(request),
            getAvailabilityDetails(request)
        ).map { sections ->
            response(
                requestId,
                startedAtNanos,
                sections.t1,
                sections.t2,
                sections.t3,
                sections.t4
            )
        }

    private fun aggregateByProductName(
        request: ProductDetailsRequest,
        requestId: String,
        startedAtNanos: Long
    ): Mono<ProductDetailsResponse> =
        resolve(request).flatMap { resolution ->
            val productId = resolution.usableProductId()
            if (productId == null) {
                Mono.just(response(requestId, startedAtNanos, resolution))
            } else {
                val resolvedRequest = ProductDetailsRequest(
                    productId,
                    null,
                    RequestTechData(requestId)
                )
                Mono.zip(
                    getCatalogDetails(resolvedRequest),
                    getPricingDetails(resolvedRequest),
                    getAvailabilityDetails(resolvedRequest)
                ).map { sections ->
                    response(
                        requestId,
                        startedAtNanos,
                        resolution,
                        sections.t1,
                        sections.t2,
                        sections.t3
                    )
                }
            }
        }

    private fun resolve(request: ProductDetailsRequest): Mono<ResponseSection<ProductReference>> =
        DownstreamCallExecutor.execute { productResolverClient.getDetails(request) }

    private fun getCatalogDetails(request: ProductDetailsRequest): Mono<ResponseSection<ProductInfo>> =
        DownstreamCallExecutor.execute { catalogClient.getDetails(request) }

    private fun getPricingDetails(request: ProductDetailsRequest): Mono<ResponseSection<PriceInfo>> =
        DownstreamCallExecutor.execute { pricingClient.getDetails(request) }

    private fun getAvailabilityDetails(
        request: ProductDetailsRequest
    ): Mono<ResponseSection<AvailabilityInfo>> =
        DownstreamCallExecutor.execute { availabilityClient.getDetails(request) }

    private fun normalizeRequest(request: ProductDetailsRequest): ProductDetailsRequest {
        val productId = request.productId?.takeUnless { it.isBlank() }
        val productName = request.productName?.takeUnless { it.isBlank() }
        require(productId != null || productName != null) {
            "Either productId or productName must be provided"
        }

        val requestId = request.techData?.requestId
            ?.takeUnless { it.isBlank() }
            ?: UUID.randomUUID().toString()

        return ProductDetailsRequest(
            productId,
            productName,
            RequestTechData(requestId)
        )
    }

    private fun ResponseSection<ProductReference>.usableProductId(): String? =
        if (techData.responseCode == ResponseCode.OK) {
            data?.productId?.takeUnless { it.isBlank() }
        } else {
            null
        }

    private fun response(
        requestId: String,
        startedAtNanos: Long,
        resolution: ResponseSection<ProductReference>,
        product: ResponseSection<ProductInfo>? = null,
        price: ResponseSection<PriceInfo>? = null,
        availability: ResponseSection<AvailabilityInfo>? = null
    ): ProductDetailsResponse =
        ProductDetailsResponse(
            resolution,
            product,
            price,
            availability,
            ResponseTechData(
                requestId,
                SERVICE_NAME,
                properties.instanceId,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAtNanos)
            )
        )

    private companion object {
        const val SERVICE_NAME = "aggregator"
    }
}
