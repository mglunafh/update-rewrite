package dev.burufi.rewrite.aggr.products.client

import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.model.ResponseTechData

/**
 * Marks a section created locally by a resilience fallback rather than returned by a provider.
 */
internal class LocalFallbackResponseSection<T>(
    techData: ResponseTechData
) : ResponseSection<T>(null, techData)
