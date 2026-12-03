package dev.burufi.rewrite.aggr.products.client

internal data class Failure(
    val responseCode: String,
    val errorMessage: String
)
