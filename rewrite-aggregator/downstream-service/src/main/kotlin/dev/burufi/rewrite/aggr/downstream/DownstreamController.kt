package dev.burufi.rewrite.aggr.downstream

import dev.burufi.rewrite.aggr.model.AvailabilityInfo
import dev.burufi.rewrite.aggr.model.PriceInfo
import dev.burufi.rewrite.aggr.model.ProductDetailsRequest
import dev.burufi.rewrite.aggr.model.ProductInfo
import dev.burufi.rewrite.aggr.model.ProductReference
import dev.burufi.rewrite.aggr.model.ResponseCode
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.model.ResponseTechData
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.util.UUID
import java.util.concurrent.TimeUnit

@RestController
class DownstreamController(
    private val properties: DownstreamProperties,
    private val fixtureData: FixtureData
) {

    @PostMapping("/resolver/details")
    fun resolver(
        @RequestBody request: ProductDetailsRequest
    ): ResponseEntity<ResponseSection<ProductReference>> =
        respond(
            request = request,
            serviceName = "resolver",
            endpoint = properties.resolver,
            noDataStatus = if (request.hasProductQuery()) {
                HttpStatus.NOT_FOUND
            } else {
                HttpStatus.BAD_REQUEST
            },
            noDataMessage = { resolverNoDataMessage(it) }
        ) {
            fixtureData.reference(it)
        }

    @PostMapping("/catalog/details")
    fun catalog(
        @RequestBody request: ProductDetailsRequest
    ): ResponseEntity<ResponseSection<ProductInfo>> =
        respond(request, "catalog", properties.catalog) {
            fixtureData.product(it.productId)
        }

    @PostMapping("/pricing/details")
    fun pricing(
        @RequestBody request: ProductDetailsRequest
    ): ResponseEntity<ResponseSection<PriceInfo>> =
        respond(request, "pricing", properties.pricing) {
            fixtureData.price(it.productId)
        }

    @PostMapping("/availability/details")
    fun availability(
        @RequestBody request: ProductDetailsRequest
    ): ResponseEntity<ResponseSection<AvailabilityInfo>> =
        respond(request, "availability", properties.availability) {
            fixtureData.availability(it.productId)
        }

    private fun <T> respond(
        request: ProductDetailsRequest,
        serviceName: String,
        endpoint: DownstreamProperties.EndpointProperties,
        noDataStatus: HttpStatus = HttpStatus.NOT_FOUND,
        noDataMessage: (ProductDetailsRequest) -> String = {
            "Product '${it.productId}' was not found"
        },
        dataProvider: (ProductDetailsRequest) -> T?
    ): ResponseEntity<ResponseSection<T>> {
        val startedAtNanos = System.nanoTime()

        if (endpoint.delayMs > 0) {
            Thread.sleep(endpoint.delayMs)
        }

        val failureStatus = endpoint.failureStatus
        val data = if (failureStatus == null) dataProvider(request) else null
        val dataMissing = failureStatus == null && data == null
        val status = when {
            failureStatus != null -> HttpStatus.valueOf(failureStatus)
            data == null -> noDataStatus
            else -> HttpStatus.OK
        }
        val techData = responseTechData(
            request,
            serviceName,
            startedAtNanos,
            status,
            dataMissing,
            noDataMessage
        )

        return ResponseEntity.status(status).body(ResponseSection<T>(data, techData))
    }

    private fun responseTechData(
        request: ProductDetailsRequest,
        serviceName: String,
        startedAtNanos: Long,
        status: HttpStatus,
        dataMissing: Boolean,
        noDataMessage: (ProductDetailsRequest) -> String
    ): ResponseTechData {
        val requestId = request.techData?.requestId
            ?.takeUnless { it.isBlank() }
            ?: UUID.randomUUID().toString()
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAtNanos)
        val responseCode = if (status == HttpStatus.OK) ResponseCode.OK else ResponseCode.HTTP_ERROR
        val errorMessage = when {
            status == HttpStatus.OK -> null
            dataMissing -> noDataMessage(request)
            status == HttpStatus.NOT_FOUND -> "Product '${request.productId}' was not found"
            else -> "Request failed with configured HTTP status ${status.value()}"
        }

        return ResponseTechData(
            requestId,
            serviceName,
            properties.instanceId,
            elapsedMs,
            responseCode,
            errorMessage
        )
    }

    private fun resolverNoDataMessage(request: ProductDetailsRequest): String = when {
        !request.productId.isNullOrBlank() -> "Product '${request.productId}' was not found"
        !request.productName.isNullOrBlank() ->
            "Product with name '${request.productName}' was not found"
        else -> "Either productId or productName must be provided"
    }

    private fun ProductDetailsRequest.hasProductQuery(): Boolean =
        !productId.isNullOrBlank() || !productName.isNullOrBlank()
}
