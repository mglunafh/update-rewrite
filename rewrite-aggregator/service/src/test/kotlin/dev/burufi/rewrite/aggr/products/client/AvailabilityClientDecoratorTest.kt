package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.AvailabilityInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono

/**
 * Tests [AvailabilityClient] and [AvailabilityClientResilienceDecorator] against WireMock.
 */
class AvailabilityClientDecoratorTest :
    AbstractClientDecoratorTest<AvailabilityClient, AvailabilityClientResilienceDecorator, AvailabilityInfo>() {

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

    override fun createClient(webClient: WebClient) = AvailabilityClient(webClient)

    override fun createDecorator(client: AvailabilityClient) =
        AvailabilityClientResilienceDecorator(
            client,
            AggregatorProperties(instanceId = "aggregator-test"),
            downstreamErrorResponseExtractor,
            resilienceRegistries
        )

    override fun call(
        decorator: AvailabilityClientResilienceDecorator,
        request: ProductDetailsRequest
    ): Mono<ResponseSection<AvailabilityInfo>> = decorator.getDetails(request)

    override fun assertBusinessData(data: AvailabilityInfo) {
        assertEquals("product-100", data.productId)
        assertEquals(12, data.quantity)
        assertTrue(data.isInStock())
    }
}
