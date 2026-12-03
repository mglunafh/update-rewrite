package dev.burufi.rewrite.aggr.products

import dev.burufi.rewrite.aggr.model.ResponseCode
import dev.burufi.rewrite.aggr.model.ResponseSection
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers
import java.util.concurrent.TimeUnit

/**
 * Adapts blocking downstream calls to cold [Mono] instances on an elastic scheduler.
 */
object DownstreamCallExecutor {

    fun <T> execute(call: () -> ResponseSection<T>): Mono<ResponseSection<T>> =
        Mono.fromCallable {
            val startedAtNanos = System.nanoTime()
            val response = call()

            if (response.techData.responseCode != ResponseCode.OK) {
                response.techData.elapsedMs = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - startedAtNanos
                )
            }

            response
        }.subscribeOn(Schedulers.elastic())
}
