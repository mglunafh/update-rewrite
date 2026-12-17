package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ResponseCode
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.model.ResponseTechData
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import dev.burufi.rewrite.aggr.products.config.ResilienceRegistries
import io.github.resilience4j.circuitbreaker.CallNotPermittedException
import io.github.resilience4j.reactor.bulkhead.operator.BulkheadOperator
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator
import io.github.resilience4j.reactor.timelimiter.TimeLimiterOperator
import io.netty.handler.timeout.ReadTimeoutException
import org.slf4j.LoggerFactory
import org.springframework.core.codec.CodecException
import org.springframework.web.reactive.function.client.WebClientRequestException
import org.springframework.web.reactive.function.client.WebClientResponseException
import reactor.core.publisher.Mono
import reactor.netty.http.client.PrematureCloseException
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
        call: () -> Mono<ResponseSection<T>>
    ): Mono<ResponseSection<T>> =
        Mono.defer {
            val startedAtNanos = System.nanoTime()

            call()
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
        is TimeoutException, is ReadTimeoutException, is SocketTimeoutException -> Failure(
            ResponseCode.TIMEOUT,
            "$providerDisplayName request timed out"
        )
        is ConnectException, is PrematureCloseException -> Failure(
            ResponseCode.CONNECTION_ERROR,
            "Could not connect to $providerName service"
        )
        is WebClientResponseException -> if (cause.statusCode.value() in 400..599) {
            Failure(
                ResponseCode.HTTP_ERROR,
                "$providerDisplayName service returned HTTP ${cause.statusCode.value()}"
            )
        } else {
            Failure(ResponseCode.UNKNOWN, "$providerDisplayName request failed")
        }
        is CodecException -> Failure(ResponseCode.UNKNOWN, "$providerDisplayName request failed")
        is WebClientRequestException -> if (cause.hasTimeoutCause()) {
            Failure(ResponseCode.TIMEOUT, "$providerDisplayName request timed out")
        } else {
            Failure(ResponseCode.CONNECTION_ERROR, "Could not connect to $providerName service")
        }
        else -> cause.cause
            ?.takeIf { it !== cause }
            ?.let(::describeFailure)
            ?: Failure(ResponseCode.UNKNOWN, "$providerDisplayName request failed")
    }

    private fun Throwable.hasTimeoutCause(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is TimeoutException ||
                current is ReadTimeoutException ||
                current is SocketTimeoutException
            ) {
                return true
            }
            val next = current.cause
            if (next === current) return false
            current = next
        }
        return false
    }

    private companion object {
        val logger = LoggerFactory.getLogger(AbstractClientResilienceDecorator::class.java)
    }
}
