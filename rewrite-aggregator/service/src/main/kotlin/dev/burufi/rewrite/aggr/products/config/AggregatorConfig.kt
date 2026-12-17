package dev.burufi.rewrite.aggr.products.config

import dev.burufi.rewrite.aggr.products.client.AvailabilityClient
import dev.burufi.rewrite.aggr.products.client.CatalogClient
import dev.burufi.rewrite.aggr.products.client.PricingClient
import dev.burufi.rewrite.aggr.products.client.ProductResolverClient
import io.netty.channel.ChannelOption
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.reactive.ReactorClientHttpConnector
import org.springframework.web.reactive.function.client.WebClient
import reactor.netty.http.client.HttpClient
import java.time.Duration

@Configuration
@EnableConfigurationProperties(AggregatorProperties::class, DownstreamProperties::class)
class AggregatorConfig {
    @Bean
    fun resilienceRegistries(): ResilienceRegistries = ResilienceRegistries.createDefault()

    @Bean
    fun productResolverClient(properties: DownstreamProperties): ProductResolverClient =
        ProductResolverClient(webClient(properties.resolverUrl, properties))

    @Bean
    fun catalogClient(properties: DownstreamProperties): CatalogClient =
        CatalogClient(webClient(properties.catalogUrl, properties))

    @Bean
    fun pricingClient(properties: DownstreamProperties): PricingClient =
        PricingClient(webClient(properties.pricingUrl, properties))

    @Bean
    fun availabilityClient(properties: DownstreamProperties): AvailabilityClient =
        AvailabilityClient(webClient(properties.availabilityUrl, properties))

    private fun webClient(baseUrl: String, properties: DownstreamProperties): WebClient {
        val httpClient = HttpClient.create()
            .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, properties.connectTimeoutMs)
            .responseTimeout(Duration.ofMillis(properties.readTimeoutMs))

        return WebClient.builder()
            .baseUrl(baseUrl)
            .clientConnector(ReactorClientHttpConnector(httpClient))
            .build()
    }
}
