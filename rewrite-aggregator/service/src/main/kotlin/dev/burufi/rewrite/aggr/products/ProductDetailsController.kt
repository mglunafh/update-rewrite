package dev.burufi.rewrite.aggr.products

import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductDetailsResponse
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@RestController
class ProductDetailsController(
    private val productDetailsService: ProductDetailsService
) {

    @PostMapping("/products/details")
    fun getDetails(@RequestBody request: ProductDetailsRequest): ProductDetailsResponse =
        productDetailsService.getDetails(request)
}
