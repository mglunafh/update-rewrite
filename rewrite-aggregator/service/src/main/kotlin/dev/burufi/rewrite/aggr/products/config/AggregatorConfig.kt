package dev.burufi.rewrite.aggr.products.config

import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
@EnableConfigurationProperties(AggregatorProperties::class)
class AggregatorConfig {
    @Bean
    fun resilienceRegistries(): ResilienceRegistries = ResilienceRegistries.createDefault()
}
