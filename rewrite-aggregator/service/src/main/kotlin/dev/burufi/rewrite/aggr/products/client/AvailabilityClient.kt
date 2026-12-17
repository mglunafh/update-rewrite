package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.AvailabilityInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ResponseSection
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient
import kotlinx.coroutines.reactive.awaitSingle

class AvailabilityClient(
    private val webClient: WebClient
) {
    suspend fun getDetails(request: ProductDetailsRequest): ResponseSection<AvailabilityInfo> =
        webClient.post()
            .uri("/availability/details")
            .contentType(MediaType.APPLICATION_JSON)
            .accept(MediaType.APPLICATION_JSON)
            .bodyValue(request)
            .retrieve()
            .bodyToMono(responseType)
            .awaitSingle()

    private companion object {
        val responseType = object : ParameterizedTypeReference<ResponseSection<AvailabilityInfo>>() {}
    }
}
