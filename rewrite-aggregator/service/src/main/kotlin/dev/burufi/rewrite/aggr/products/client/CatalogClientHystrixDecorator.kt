package dev.burufi.rewrite.aggr.products.client

import com.netflix.hystrix.contrib.javanica.annotation.HystrixCommand
import com.netflix.hystrix.exception.HystrixRuntimeException
import com.netflix.hystrix.exception.HystrixTimeoutException
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductInfo
import dev.burufi.rewrite.aggr.model.ResponseCode
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.model.ResponseTechData
import feign.FeignException
import feign.RetryableException
import feign.codec.DecodeException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.net.ConnectException
import java.net.SocketTimeoutException

@Component
class CatalogClientHystrixDecorator(
    private val catalogClient: CatalogClient,
    private val properties: AggregatorProperties,
    private val downstreamErrorResponseExtractor: DownstreamErrorResponseExtractor
) {

    @HystrixCommand(
        commandKey = "catalogDetails",
        threadPoolKey = "catalog",
        fallbackMethod = "getDetailsFallback"
    )
    fun getDetails(request: ProductDetailsRequest): ResponseSection<ProductInfo> =
        catalogClient.getDetails(request)

    fun getDetailsFallback(
        request: ProductDetailsRequest,
        cause: Throwable
    ): ResponseSection<ProductInfo> {
        val downstreamResponse = downstreamErrorResponseExtractor.extract(
            cause,
            ProductInfo::class.java
        )
        if (downstreamResponse != null) {
            logger.warn("Catalog request failed; reusing downstream HTTP error response", cause)
            return downstreamResponse
        }

        val failure = describeFailure(cause)
        logger.warn("Catalog request failed; returning ${failure.responseCode} fallback", cause)

        return LocalFallbackResponseSection<ProductInfo>(
            ResponseTechData(
                request.techData?.requestId.orEmpty(),
                "catalog",
                properties.instanceId,
                0,
                failure.responseCode,
                failure.errorMessage
            )
        )
    }

    private fun describeFailure(cause: Throwable): Failure = when (cause) {
        is HystrixTimeoutException -> Failure(ResponseCode.TIMEOUT, "Catalog request timed out")
        is HystrixRuntimeException -> when (cause.failureType) {
            HystrixRuntimeException.FailureType.TIMEOUT -> Failure(
                ResponseCode.TIMEOUT,
                "Catalog request timed out"
            )
            HystrixRuntimeException.FailureType.SHORTCIRCUIT -> Failure(
                ResponseCode.CIRCUIT_OPEN,
                "Catalog circuit is open"
            )
            else -> cause.cause
                ?.takeIf { it !== cause }
                ?.let(::describeFailure)
                ?: Failure(ResponseCode.UNKNOWN, "Catalog request failed")
        }
        is RetryableException -> cause.cause
            ?.takeIf { it is SocketTimeoutException }
            ?.let { Failure(ResponseCode.TIMEOUT, "Catalog request timed out") }
            ?: Failure(ResponseCode.CONNECTION_ERROR, "Could not connect to catalog service")
        is DecodeException -> Failure(ResponseCode.UNKNOWN, "Catalog request failed")
        is FeignException -> if (cause.status() in 400..599) {
            Failure(
                ResponseCode.HTTP_ERROR,
                "Catalog service returned HTTP ${cause.status()}"
            )
        } else {
            Failure(ResponseCode.UNKNOWN, "Catalog request failed")
        }
        is SocketTimeoutException -> Failure(ResponseCode.TIMEOUT, "Catalog request timed out")
        is ConnectException -> Failure(
            ResponseCode.CONNECTION_ERROR,
            "Could not connect to catalog service"
        )
        else -> when {
            cause is RuntimeException && cause.message == HYSTRIX_SHORT_CIRCUIT_MESSAGE -> Failure(
                ResponseCode.CIRCUIT_OPEN,
                "Catalog circuit is open"
            )
            else -> cause.cause
                ?.takeIf { it !== cause }
                ?.let(::describeFailure)
                ?: Failure(ResponseCode.UNKNOWN, "Catalog request failed")
        }
    }

    private companion object {
        const val HYSTRIX_SHORT_CIRCUIT_MESSAGE = "Hystrix circuit short-circuited and is OPEN"
        val logger = LoggerFactory.getLogger(CatalogClientHystrixDecorator::class.java)
    }
}
