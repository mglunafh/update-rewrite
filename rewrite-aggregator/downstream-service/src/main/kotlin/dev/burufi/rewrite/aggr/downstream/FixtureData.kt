package dev.burufi.rewrite.aggr.downstream

import dev.burufi.rewrite.aggr.model.AvailabilityInfo
import dev.burufi.rewrite.aggr.model.PriceInfo
import dev.burufi.rewrite.aggr.model.ProductInfo
import java.math.BigDecimal
import org.springframework.stereotype.Component

@Component
class FixtureData {

    private val products = mapOf(
        "product-100" to ProductInfo(
            "product-100",
            "Wireless keyboard",
            "Compact wireless keyboard",
            "Accessories"
        ),
        "product-200" to ProductInfo(
            "product-200",
            "External monitor",
            "27-inch external monitor",
            "Displays"
        ),
        "product-300" to ProductInfo(
            "product-300",
            "USB-C dock",
            "USB-C docking station",
            "Accessories"
        )
    )

    private val prices = mapOf(
        "product-100" to PriceInfo("product-100", BigDecimal("79.90"), "EUR"),
        "product-200" to PriceInfo("product-200", BigDecimal("349.00"), "EUR"),
        "product-300" to PriceInfo("product-300", BigDecimal("49.90"), "EUR")
    )

    private val availability = mapOf(
        "product-100" to AvailabilityInfo("product-100", 12, true),
        "product-200" to AvailabilityInfo("product-200", 4, true),
        "product-300" to AvailabilityInfo("product-300", 0, false)
    )

    fun product(productId: String): ProductInfo? = products[productId]

    fun price(productId: String): PriceInfo? = prices[productId]

    fun availability(productId: String): AvailabilityInfo? = availability[productId]
}
