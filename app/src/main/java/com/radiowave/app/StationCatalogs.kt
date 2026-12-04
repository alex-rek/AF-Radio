package com.radiowave.app

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal data class CatalogQuery(val name: String, val country: String = "", val language: String = "", val tag: String = "")
internal data class CatalogPage(val stations: List<Station>, val nextCursor: String? = null)
internal data class CatalogResult(val source: String, val stations: List<Station>, val nextCursor: String? = null)
internal interface StationCatalogProvider {
    val source: String
    suspend fun search(query: CatalogQuery): List<Station>
    suspend fun page(query: CatalogQuery, cursor: String?): CatalogPage = CatalogPage(search(query))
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
                val page = withTimeoutOrNull(if (provider.source == "rb") 9_000L else 22_000L) {
                    provider.page(query, null)
                } ?: throw IOException("Catalog timeout")
                currentCoroutineContext().ensureActive()
                activeIndex = index
                // A valid empty search is not a connection failure.
                return CatalogResult(provider.source, page.stations, page.nextCursor)
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { lastError = error }
        }
        throw IOException("No catalog available", lastError)
    }

    suspend fun loadMore(query: CatalogQuery, cursor: String): CatalogResult {
        // Keep one source per result list; a page error must not mix catalogs.
        val provider = candidates[activeIndex]
        val page = withTimeoutOrNull(22_000L) { provider.page(query, cursor) }
            ?: throw IOException("Catalog timeout")
        return CatalogResult(provider.source, page.stations, page.nextCursor)
    }
}

private val defaultCatalogProviders = listOf(
    object : StationCatalogProvider {
        override val source = "rb"
        override suspend fun search(query: CatalogQuery) = RadioBrowserRepository.search(query.name, query.country, query.language, query.tag)
        override suspend fun page(query: CatalogQuery, cursor: String?): CatalogPage {
            val offset = cursor?.toInt() ?: 0
            return RadioBrowserRepository.searchPage(query.name, query.country, query.language, query.tag, offset)
        }
    },
    WebsiteCatalogProvider("rp"),
    WebsiteCatalogProvider("top")
)

internal fun Station.isCatalogStation(): Boolean = id.startsWith("rb:") || id.startsWith("rp:") || id.startsWith("top:")
