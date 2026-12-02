package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductInfo
import dev.burufi.rewrite.aggr.model.ResponseSection
import org.springframework.cloud.openfeign.FeignClient
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody

@FeignClient(name = "catalog", url = "\${downstream.catalog-url}")
interface CatalogClient {

    @PostMapping("/catalog/details")
    fun getDetails(@RequestBody request: ProductDetailsRequest): ResponseSection<ProductInfo>
}
