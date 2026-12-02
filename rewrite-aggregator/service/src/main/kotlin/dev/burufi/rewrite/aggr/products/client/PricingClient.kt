package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.PriceInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ResponseSection
import org.springframework.cloud.openfeign.FeignClient
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody

@FeignClient(name = "pricing", url = "\${downstream.pricing-url}")
interface PricingClient {

    @PostMapping("/pricing/details")
    fun getDetails(@RequestBody request: ProductDetailsRequest): ResponseSection<PriceInfo>
}
