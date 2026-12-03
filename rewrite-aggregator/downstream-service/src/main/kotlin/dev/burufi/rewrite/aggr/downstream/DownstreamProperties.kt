package dev.burufi.rewrite.aggr.downstream

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "downstream")
class DownstreamProperties {

    var instanceId: String = "local"
    var resolver: EndpointProperties = EndpointProperties()
    var catalog: EndpointProperties = EndpointProperties()
    var pricing: EndpointProperties = EndpointProperties()
    var availability: EndpointProperties = EndpointProperties()

    class EndpointProperties {
        var delayMs: Long = 0
        var failureStatus: Int? = null
    }
}
