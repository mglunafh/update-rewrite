package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductReference
import dev.burufi.rewrite.aggr.model.ResponseSection
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono

class ProductResolverClient(
    private val webClient: WebClient
) {
    fun getDetails(request: ProductDetailsRequest): Mono<ResponseSection<ProductReference>> =
        webClient.post()
            .uri("/resolver/details")
            .contentType(MediaType.APPLICATION_JSON)
            .accept(MediaType.APPLICATION_JSON)
            .bodyValue(request)
            .retrieve()
            .bodyToMono(responseType)

    private companion object {
        val responseType = object : ParameterizedTypeReference<ResponseSection<ProductReference>>() {}
    }
}
