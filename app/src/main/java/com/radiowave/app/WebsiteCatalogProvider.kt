package com.radiowave.app

import java.io.IOException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

/** Adapters for public website data. No site scripts are executed. */
internal class WebsiteCatalogProvider(override val source: String) : StationCatalogProvider {
    private val base = if (source == "rp") "https://radiopotok.ru" else "https://top-radio.ru"
    private val details = ConcurrentHashMap<String, Pair<Long, Station>>()
    private val listings = ConcurrentHashMap<String, Pair<Long, String>>()

    override suspend fun search(query: CatalogQuery): List<Station> = page(query, null).stations

    override suspend fun page(query: CatalogQuery, cursor: String?): CatalogPage = withContext(Dispatchers.IO) {
        searchInternal(query, cursor)
    }

    private suspend fun cached(key: String, fetch: suspend () -> String): String {
        listings[key]?.takeIf { System.nanoTime() - it.first < 600_000_000_000L }?.let { return it.second }
        val html = fetch()
        if (listings.size >= 16) listings.clear()
        listings[key] = System.nanoTime() to html
        return html
    }

    private suspend fun searchInternal(query: CatalogQuery, cursor: String?): CatalogPage {
        val (offset, index) = parseCursor(cursor)
        // Website catalogs have different taxonomies: only send the name query to them.
        if (source == "rp" && query.name.isBlank()) {
            val html = cached("home") { CatalogHttp.get("$base/") }
            val stations = parseRadioPotok(html)
            if (stations.isEmpty()) throw IOException("RadioPotok format changed")
            return CatalogPage(stations.drop(index).take(24), if (index + 24 < stations.size) "0:${index + 24}" else null)
        }
        val links: List<Pair<String, String>> = if (source == "rp") {
            val body = JSONObject(cached("search:${query.name}") {
                CatalogHttp.request("$base/api/radio/search", mapOf("query" to query.name.trim()))
            })
            if (body.optBoolean("error")) throw IOException("RadioPotok search failed")
            val content = body.opt("content")
            if (content == "" || content == JSONObject.NULL) return CatalogPage(emptyList())
            val array = content as? JSONArray ?: throw IOException("RadioPotok search format changed")
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val path = item.optString("url")
                val id = item.optString("id")
                if (id.matches(Regex("\\d+")) && safePage(base, path) != null) id to path else null
            }
        } else {
            val html = cached("top:${query.name}:$offset") {
                if (query.name.isBlank()) {
                    if (offset == 0) CatalogHttp.get("$base/web") else
                        CatalogHttp.request("$base/ajax", mapOf("action" to "web-radio", "offset" to offset.toString()))
                } else CatalogHttp.request("$base/ajax", mapOf("action" to "ajax_poisk", "value" to query.name.trim()))
            }
            parseTopLinks(html, query.name.isNotBlank() || offset > 0).also {
                if (it.isEmpty() && query.name.isBlank() && offset == 0) throw IOException("TOP-Radio format changed")
                if (it.isEmpty() && query.name.isNotBlank() && html.contains("<html", true))
                    throw IOException("Unexpected TOP-Radio search response")
            }
        }
        val uniqueLinks = links.distinct()
        val semaphore = Semaphore(4)
        val stations = coroutineScope {
            uniqueLinks.drop(index).take(24).map { (id, path) ->
                async {
                    semaphore.withPermit {
                        details[id]?.takeIf { System.nanoTime() - it.first < 600_000_000_000L }?.second ?: try {
                            val html = CatalogHttp.get(safePage(base, path) ?: throw IOException("Invalid station URL"))
                            val station = if (source == "rp") parseRadioPotok(html).firstOrNull { it.id == "rp:$id" }
                                else parseTopStation(html, id)
                            if (station == null) throw IOException("Station has no supported stream")
                            details[id] = System.nanoTime() to station
                            station
                        } catch (error: CancellationException) { throw error }
                        catch (_: Exception) { null }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        if (index < uniqueLinks.size && stations.isEmpty()) throw IOException("Station streams unavailable")
        return CatalogPage(stations, nextCursor(source, query.name, offset, index, uniqueLinks.size))
    }

    companion object {
        internal fun parseCursor(cursor: String?): Pair<Int, Int> {
            if (cursor == null) return 0 to 0
            val parts = cursor.split(':')
            require(parts.size == 2)
            val offset = parts[0].toInt(); val index = parts[1].toInt()
            require(offset >= 0 && index >= 0)
            return offset to index
        }

        internal fun nextCursor(source: String, name: String, offset: Int, index: Int, size: Int): String? = when {
            index + 24 < size -> "$offset:${index + 24}"
            source == "top" && name.isBlank() && size >= 100 -> "${offset + 100}:0"
            else -> null
        }
        private val radioPotokRecord = Regex("STATIONS\\[\\d+\\]\\s*=\\s*(\\{[^\\r\\n]+\\})\\s*;")
        private val topStreams = Regex("(?:var\\s+)?STREAMS\\s*=\\s*'([^']+)'", RegexOption.IGNORE_CASE)

        internal fun parseRadioPotok(html: String): List<Station> {
            val doc = Jsoup.parse(html, "https://radiopotok.ru/")
            return radioPotokRecord.findAll(html).mapNotNull { match ->
                try {
                    val item = JSONObject(match.groupValues[1])
                    if (item.optString("type") != "radio") return@mapNotNull null
                    val id = item.optString("id")
                    val name = item.optString("name").trim()
                    if (!id.matches(Regex("\\d+")) || name.isBlank()) return@mapNotNull null
                    val streams = JSONArray(item.optString("stream", "[]"))
                    val url = (0 until streams.length()).firstNotNullOfOrNull { index ->
                        streams.optJSONObject(index)?.optString("file")?.takeIf(::validStream)
                    } ?: return@mapNotNull null
                    val logo = doc.select("[data-id='$id'] img.radio-card__image").firstOrNull()?.absUrl("src")
                        ?: doc.select("meta[property=og:image]").firstOrNull()?.attr("content")
                    Station("rp:$id", name, url, country = "", genre = "RadioPotok", logoUrl = logo?.takeIf(::validStream))
                } catch (_: Exception) { null }
            }.distinctBy { it.id }.toList()
        }

        internal fun parseTopLinks(html: String, search: Boolean): List<Pair<String, String>> {
            val doc = Jsoup.parse(html, "https://top-radio.ru/")
            return doc.select(if (search) "li a[href]" else "ul.catalog li a[href]").mapNotNull { anchor ->
                val url = safePage("https://top-radio.ru", anchor.attr("href")) ?: return@mapNotNull null
                val path = URI(url).path
                if (!path.startsWith("/web/") || path.removePrefix("/web/").isBlank()) return@mapNotNull null
                path.removePrefix("/web/") to path
            }.distinct()
        }

        internal fun parseTopStation(html: String, id: String): Station? {
            val doc = Jsoup.parse(html, "https://top-radio.ru/")
            val name = doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val json = topStreams.find(html)?.groupValues?.get(1) ?: return null
            val streams = JSONArray(json)
            val url = (0 until streams.length()).firstNotNullOfOrNull { index ->
                streams.optJSONObject(index)?.optString("url")?.takeIf(::validStream)
            } ?: return null
            val country = doc.select("p").firstOrNull { it.text().startsWith("Страна:") }?.selectFirst("a")?.text().orEmpty()
            val genre = doc.select("p.genres a").joinToString(", ") { it.text() }.ifBlank { "TOP-Radio" }
            val logo = doc.selectFirst("meta[property=og:image]")?.attr("content")?.takeIf(::validStream)
            return Station("top:$id", name, url, country, genre, logoUrl = logo)
        }

        private fun validStream(url: String): Boolean = try {
            val uri = URI(url)
            uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null
        } catch (_: Exception) { false }

        private fun safePage(base: String, value: String): String? = try {
            val uri = URI(base + "/").resolve(value)
            uri.toString().takeIf { uri.scheme == "https" && uri.host == URI(base).host && uri.userInfo == null }
        } catch (_: Exception) { null }
    }
}
