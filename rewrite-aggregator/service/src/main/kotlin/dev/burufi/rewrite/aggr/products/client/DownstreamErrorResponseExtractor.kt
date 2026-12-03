package dev.burufi.rewrite.aggr.products.client

import com.fasterxml.jackson.databind.ObjectMapper
import dev.burufi.rewrite.aggr.model.ResponseSection
import feign.FeignException
import org.springframework.stereotype.Component
import java.io.IOException

@Component
class DownstreamErrorResponseExtractor(
    private val objectMapper: ObjectMapper
) {

    fun <T> extract(cause: Throwable, dataType: Class<T>): ResponseSection<T>? {
        val exception = findFeignException(cause) ?: return null
        if (exception.status() !in 400..599) return null

        val body = exception.contentUTF8()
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

    private fun findFeignException(cause: Throwable): FeignException? {
        var current: Throwable? = cause
        while (current != null) {
            if (current is FeignException) return current
            val next = current.cause
            if (next === current) return null
            current = next
        }
        return null
    }
}
