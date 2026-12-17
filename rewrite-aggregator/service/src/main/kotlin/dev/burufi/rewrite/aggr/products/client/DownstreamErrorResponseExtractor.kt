package dev.burufi.rewrite.aggr.products.client

import com.fasterxml.jackson.databind.ObjectMapper
import dev.burufi.rewrite.aggr.model.ResponseSection
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClientResponseException
import java.io.IOException

@Component
class DownstreamErrorResponseExtractor(
    private val objectMapper: ObjectMapper
) {

    fun <T> extract(cause: Throwable, dataType: Class<T>): ResponseSection<T>? {
        val exception = findWebClientResponseException(cause) ?: return null
        if (exception.statusCode.value() !in 400..599) return null

        val body = exception.responseBodyAsString
        if (body.isNullOrBlank()) return null

        val responseType = objectMapper.typeFactory.constructParametricType(
            ResponseSection::class.java,
            dataType
        )

        return try {
            objectMapper.readValue<ResponseSection<T>>(body, responseType)
                .takeIf { it.techData != null }
        } catch (exception: IOException) {
            null
        }
    }

    private fun findWebClientResponseException(cause: Throwable): WebClientResponseException? {
        var current: Throwable? = cause
        while (current != null) {
            if (current is WebClientResponseException) return current
            val next = current.cause
            if (next === current) return null
            current = next
        }
        return null
    }
}
