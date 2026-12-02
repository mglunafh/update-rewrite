package dev.burufi.rewrite.aggr.products.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "aggregator")
data class AggregatorProperties(
    var instanceId: String = "local"
)
