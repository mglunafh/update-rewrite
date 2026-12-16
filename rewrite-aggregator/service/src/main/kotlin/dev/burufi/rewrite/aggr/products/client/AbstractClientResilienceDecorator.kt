package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ResponseCode
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.model.ResponseTechData
import dev.burufi.rewrite.aggr.products.DownstreamCallExecutor
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import dev.burufi.rewrite.aggr.products.config.ResilienceRegistries
import feign.FeignException
import feign.RetryableException
import feign.codec.DecodeException
import io.github.resilience4j.circuitbreaker.CallNotPermittedException
import io.github.resilience4j.reactor.bulkhead.operator.BulkheadOperator
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator
import io.github.resilience4j.reactor.timelimiter.TimeLimiterOperator
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

abstract class AbstractClientResilienceDecorator<T>(
    private val providerName: String,
    private val providerDisplayName: String,
    commandKey: String,
    bulkheadKey: String,
    private val dataType: Class<T>,
    private val properties: AggregatorProperties,
    private val downstreamErrorResponseExtractor: DownstreamErrorResponseExtractor,
    resilienceRegistries: ResilienceRegistries
) {
    private val circuitBreaker = resilienceRegistries.circuitBreakers.circuitBreaker(commandKey)
    private val timeLimiter = resilienceRegistries.timeLimiters.timeLimiter(commandKey)
    private val bulkhead = resilienceRegistries.bulkheads.bulkhead(bulkheadKey)

    protected fun execute(
        request: ProductDetailsRequest,
        call: () -> ResponseSection<T>
    ): Mono<ResponseSection<T>> =
        Mono.defer {
            val startedAtNanos = System.nanoTime()

            DownstreamCallExecutor.execute(call)
                .transformDeferred(BulkheadOperator.of(bulkhead))
                .transformDeferred(TimeLimiterOperator.of(timeLimiter))
                .transformDeferred(CircuitBreakerOperator.of(circuitBreaker))
                .onErrorResume { cause ->
                    Mono.fromCallable { getDetailsFallback(request, cause) }
                }
                .doOnNext { response ->
                    if (response is LocalFallbackResponseSection) {
                        response.techData.elapsedMs = TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - startedAtNanos
                        )
                    }
                }
        }

    private fun getDetailsFallback(
        request: ProductDetailsRequest,
        cause: Throwable
    ): ResponseSection<T> {
        val downstreamResponse = downstreamErrorResponseExtractor.extract(cause, dataType)
        if (downstreamResponse != null) {
            logger.warn("$providerDisplayName request failed; reusing downstream HTTP error response", cause)
            return downstreamResponse
        }

        val failure = describeFailure(cause)
        logger.warn("$providerDisplayName request failed; returning ${failure.responseCode} fallback", cause)

        return LocalFallbackResponseSection<T>(
            ResponseTechData(
                request.techData?.requestId.orEmpty(),
                providerName,
                properties.instanceId,
                0,
                failure.responseCode,
                failure.errorMessage
            )
        )
    }

    private fun describeFailure(cause: Throwable): Failure = when (cause) {
        is CallNotPermittedException -> Failure(
            ResponseCode.CIRCUIT_OPEN,
            "$providerDisplayName circuit is open"
        )
        is TimeoutException -> Failure(ResponseCode.TIMEOUT, "$providerDisplayName request timed out")
        is RetryableException -> cause.cause
            ?.takeIf { it is SocketTimeoutException }
            ?.let { Failure(ResponseCode.TIMEOUT, "$providerDisplayName request timed out") }
            ?: Failure(
                ResponseCode.CONNECTION_ERROR,
                "Could not connect to $providerName service"
            )
        is DecodeException -> Failure(ResponseCode.UNKNOWN, "$providerDisplayName request failed")
        is FeignException -> if (cause.status() in 400..599) {
            Failure(
                ResponseCode.HTTP_ERROR,
                "$providerDisplayName service returned HTTP ${cause.status()}"
            )
        } else {
            Failure(ResponseCode.UNKNOWN, "$providerDisplayName request failed")
        }
        is SocketTimeoutException -> Failure(
            ResponseCode.TIMEOUT,
            "$providerDisplayName request timed out"
        )
        is ConnectException -> Failure(
            ResponseCode.CONNECTION_ERROR,
            "Could not connect to $providerName service"
        )
        else -> cause.cause
            ?.takeIf { it !== cause }
            ?.let(::describeFailure)
            ?: Failure(ResponseCode.UNKNOWN, "$providerDisplayName request failed")
    }

    private companion object {
        val logger = LoggerFactory.getLogger(AbstractClientResilienceDecorator::class.java)
    }
}
