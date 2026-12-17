package dev.burufi.rewrite.aggr.products

import dev.burufi.rewrite.aggr.model.ProductDetailsResponse
import dev.burufi.rewrite.aggr.model.ResponseCode
import dev.burufi.rewrite.aggr.model.ResponseTechData
import dev.burufi.rewrite.aggr.products.config.AggregatorProperties
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.server.ServerWebInputException
import java.util.UUID

@RestControllerAdvice
class ServiceExceptionHandler(
    private val properties: AggregatorProperties
) {

    @ExceptionHandler(
        IllegalArgumentException::class,
        HttpMessageNotReadableException::class,
        ServerWebInputException::class
    )
    fun handleBadRequest(exception: Exception): ResponseEntity<ProductDetailsResponse> {
        val errorMessage = when (exception) {
            is IllegalArgumentException -> exception.message ?: "Invalid product details request"
            else -> "Request body is missing or malformed"
        }

        return errorResponse(HttpStatus.BAD_REQUEST, ResponseCode.HTTP_ERROR, errorMessage)
    }

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(exception: Exception): ResponseEntity<ProductDetailsResponse> {
        logger.error("Unexpected product details aggregation failure", exception)
        return errorResponse(
            HttpStatus.INTERNAL_SERVER_ERROR,
            ResponseCode.UNKNOWN,
            "Product details aggregation failed"
        )
    }

    private fun errorResponse(
        status: HttpStatus,
        responseCode: String,
        errorMessage: String
    ): ResponseEntity<ProductDetailsResponse> {
        val response = ProductDetailsResponse(
            null,
            null,
            null,
            null,
            ResponseTechData(
                UUID.randomUUID().toString(),
                SERVICE_NAME,
                properties.instanceId,
                0,
                responseCode,
                errorMessage
            )
        )
        return ResponseEntity.status(status).body(response)
    }

    private companion object {
        const val SERVICE_NAME = "aggregator"
        val logger = LoggerFactory.getLogger(ServiceExceptionHandler::class.java)
    }
}
