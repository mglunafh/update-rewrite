package dev.burufi.rewrite.aggr.downstream

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication

@SpringBootApplication
@EnableConfigurationProperties(DownstreamProperties::class)
class DownstreamApplication

fun main(args: Array<String>) {
    runApplication<DownstreamApplication>(*args)
}
