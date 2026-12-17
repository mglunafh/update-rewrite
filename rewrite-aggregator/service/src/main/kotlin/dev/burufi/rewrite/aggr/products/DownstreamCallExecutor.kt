package dev.burufi.rewrite.aggr.products

import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.products.client.LocalFallbackResponseSection
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers
import java.util.concurrent.TimeUnit

/**
 * Adapts blocking downstream calls to cold [Mono] instances on a bounded elastic scheduler.
 */
object DownstreamCallExecutor {

    fun <T> execute(call: () -> ResponseSection<T>): Mono<ResponseSection<T>> =
        Mono.fromCallable {
            val startedAtNanos = System.nanoTime()
            val response = call()

            if (response is LocalFallbackResponseSection) {
                response.techData.elapsedMs = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - startedAtNanos
                )
            }

            response
        }.subscribeOn(Schedulers.boundedElastic())
}
