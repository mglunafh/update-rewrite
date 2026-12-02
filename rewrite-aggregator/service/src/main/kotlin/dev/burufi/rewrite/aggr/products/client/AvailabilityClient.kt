package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.AvailabilityInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ResponseSection
import org.springframework.cloud.openfeign.FeignClient
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody

@FeignClient(name = "availability", url = "\${downstream.availability-url}")
interface AvailabilityClient {

    @PostMapping("/availability/details")
    fun getDetails(@RequestBody request: ProductDetailsRequest): ResponseSection<AvailabilityInfo>
}
