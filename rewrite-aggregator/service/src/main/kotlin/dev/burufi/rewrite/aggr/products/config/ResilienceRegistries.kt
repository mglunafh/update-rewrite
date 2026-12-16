package dev.burufi.rewrite.aggr.products.config

import io.github.resilience4j.bulkhead.BulkheadConfig
import io.github.resilience4j.bulkhead.BulkheadRegistry
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import io.github.resilience4j.timelimiter.TimeLimiterConfig
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import java.time.Duration

data class ResilienceRegistries(
    val circuitBreakers: CircuitBreakerRegistry,
    val timeLimiters: TimeLimiterRegistry,
    val bulkheads: BulkheadRegistry
) {
    companion object {
        fun createDefault(): ResilienceRegistries {
            val circuitBreakerConfig = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.TIME_BASED)
                .slidingWindowSize(10)
                .minimumNumberOfCalls(20)
                .failureRateThreshold(50f)
                .waitDurationInOpenState(Duration.ofSeconds(5))
                .permittedNumberOfCallsInHalfOpenState(1)
                .build()
            val timeLimiterConfig = TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(3))
                .cancelRunningFuture(true)
                .build()
            val bulkheadConfig = BulkheadConfig.custom()
                .maxConcurrentCalls(10)
                .maxWaitDuration(Duration.ZERO)
                .build()

            return ResilienceRegistries(
                CircuitBreakerRegistry.of(circuitBreakerConfig),
                TimeLimiterRegistry.of(timeLimiterConfig),
                BulkheadRegistry.of(bulkheadConfig)
            )
        }
    }
}
