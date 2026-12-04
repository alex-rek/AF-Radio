package com.radiowave.app

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal data class CatalogQuery(val name: String, val country: String = "", val language: String = "", val tag: String = "")
internal data class CatalogResult(val source: String, val stations: List<Station>)
internal interface StationCatalogProvider {
    val source: String
    suspend fun search(query: CatalogQuery): List<Station>
}

/** One browsing session. Reopening the catalog creates a fresh session starting at Radio Browser. */
internal class CatalogSession(
    choice: String,
    providers: List<StationCatalogProvider> = defaultCatalogProviders
) {
    private val candidates = if (choice == "auto") providers else listOf(providers.first { it.source == choice })
    private var activeIndex = 0

    suspend fun search(query: CatalogQuery, onTrying: (String) -> Unit = {}): CatalogResult {
        var lastError: Exception? = null
        for (index in activeIndex until candidates.size) {
            currentCoroutineContext().ensureActive()
            val provider = candidates[index]
            onTrying(provider.source)
            try {
                val stations = withTimeoutOrNull(if (provider.source == "rb") 9_000L else 22_000L) {
                    provider.search(query)
                } ?: throw IOException("Catalog timeout")
                currentCoroutineContext().ensureActive()
                activeIndex = index
                // A valid empty search is not a connection failure.
                return CatalogResult(provider.source, stations)
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { lastError = error }
        }
        throw IOException("No catalog available", lastError)
    }
}

private val defaultCatalogProviders = listOf(
    object : StationCatalogProvider {
        override val source = "rb"
        override suspend fun search(query: CatalogQuery) = RadioBrowserRepository.search(query.name, query.country, query.language, query.tag)
    },
    WebsiteCatalogProvider("rp"),
    WebsiteCatalogProvider("top")
)

internal fun Station.isCatalogStation(): Boolean = id.startsWith("rb:") || id.startsWith("rp:") || id.startsWith("top:")
