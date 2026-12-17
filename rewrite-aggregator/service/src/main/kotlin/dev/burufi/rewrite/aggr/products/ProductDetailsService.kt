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
import dev.burufi.rewrite.aggr.products.client.AvailabilityClientResilienceDecorator
import dev.burufi.rewrite.aggr.products.client.CatalogClientResilienceDecorator
import dev.burufi.rewrite.aggr.products.client.PricingClientResilienceDecorator
import dev.burufi.rewrite.aggr.products.client.ProductResolverClientResilienceDecorator
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.springframework.stereotype.Service
import java.util.UUID
import java.util.concurrent.TimeUnit

@Service
class ProductDetailsService(
    private val productResolverClient: ProductResolverClientResilienceDecorator,
    private val catalogClient: CatalogClientResilienceDecorator,
    private val pricingClient: PricingClientResilienceDecorator,
    private val availabilityClient: AvailabilityClientResilienceDecorator,
    private val properties: AggregatorProperties
) {

    suspend fun getDetails(request: ProductDetailsRequest): ProductDetailsResponse {
        val normalizedRequest = normalizeRequest(request)
        val requestId = normalizedRequest.techData.requestId
        val startedAtNanos = System.nanoTime()

        return if (!normalizedRequest.productId.isNullOrBlank()) {
            aggregateByProductId(normalizedRequest, requestId, startedAtNanos)
        } else {
            aggregateByProductName(normalizedRequest, requestId, startedAtNanos)
        }
    }

    private suspend fun aggregateByProductId(
        request: ProductDetailsRequest,
        requestId: String,
        startedAtNanos: Long
    ): ProductDetailsResponse = coroutineScope {
        val resolution = async { resolve(request) }
        val product = async { getCatalogDetails(request) }
        val price = async { getPricingDetails(request) }
        val availability = async { getAvailabilityDetails(request) }

        response(
            requestId,
            startedAtNanos,
            resolution.await(),
            product.await(),
            price.await(),
            availability.await()
        )
    }

    private suspend fun aggregateByProductName(
        request: ProductDetailsRequest,
        requestId: String,
        startedAtNanos: Long
    ): ProductDetailsResponse {
        val resolution = resolve(request)
        val productId = resolution.usableProductId()
            ?: return response(requestId, startedAtNanos, resolution)

        val resolvedRequest = ProductDetailsRequest(
            productId,
            null,
            RequestTechData(requestId)
        )

        return coroutineScope {
            val product = async { getCatalogDetails(resolvedRequest) }
            val price = async { getPricingDetails(resolvedRequest) }
            val availability = async { getAvailabilityDetails(resolvedRequest) }

            response(
                requestId,
                startedAtNanos,
                resolution,
                product.await(),
                price.await(),
                availability.await()
            )
        }
    }

    private suspend fun resolve(request: ProductDetailsRequest): ResponseSection<ProductReference> =
        productResolverClient.getDetails(request)

    private suspend fun getCatalogDetails(request: ProductDetailsRequest): ResponseSection<ProductInfo> =
        catalogClient.getDetails(request)

    private suspend fun getPricingDetails(request: ProductDetailsRequest): ResponseSection<PriceInfo> =
        pricingClient.getDetails(request)

    private suspend fun getAvailabilityDetails(
        request: ProductDetailsRequest
    ): ResponseSection<AvailabilityInfo> =
        availabilityClient.getDetails(request)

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
