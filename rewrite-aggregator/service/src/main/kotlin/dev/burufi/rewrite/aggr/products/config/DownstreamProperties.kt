package dev.burufi.rewrite.aggr.products.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "downstream")
data class DownstreamProperties(
    var resolverUrl: String = "http://localhost:8081",
    var catalogUrl: String = "http://localhost:8081",
    var pricingUrl: String = "http://localhost:8081",
    var availabilityUrl: String = "http://localhost:8081",
    var connectTimeoutMs: Int = 1000,
    var readTimeoutMs: Long = 2000
)
