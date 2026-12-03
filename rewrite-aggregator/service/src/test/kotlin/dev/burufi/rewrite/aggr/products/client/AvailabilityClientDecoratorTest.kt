package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import dev.burufi.rewrite.aggr.model.AvailabilityInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ResponseSection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

/**
 * Tests [AvailabilityClient] and [AvailabilityClientHystrixDecorator] against WireMock.
 *
 * The shared base manually creates the Feign client and AspectJ decorator proxy;
 * no full-blown Spring Boot test or application context is started.
 */
class AvailabilityClientDecoratorTest :
    AbstractClientDecoratorTest<AvailabilityClient, AvailabilityClientHystrixDecorator, AvailabilityInfo>() {

    override val clientClass = AvailabilityClient::class.java
    override val decoratorClass = AvailabilityClientHystrixDecorator::class.java
    override val endpointPath = "/availability/details"
    override val providerName = "availability"
    override val providerDisplayName = "Availability"
    override val commandKey = "availabilityDetails"
    override val successDataJson =
        """
        {
          "productId": "product-100",
          "quantity": 12,
          "inStock": true
        }
        """.trimIndent()

    override fun createDecorator(client: AvailabilityClient) =
        AvailabilityClientHystrixDecorator(
            client,
            AggregatorProperties(instanceId = "aggregator-test"),
            downstreamErrorResponseExtractor
        )

    override fun execute(
        decorator: AvailabilityClientHystrixDecorator,
        request: ProductDetailsRequest
    ): ResponseSection<AvailabilityInfo> = decorator.getDetails(request)

    override fun assertBusinessData(data: AvailabilityInfo) {
        assertEquals("product-100", data.productId)
        assertEquals(12, data.quantity)
        assertTrue(data.isInStock())
    }
}
