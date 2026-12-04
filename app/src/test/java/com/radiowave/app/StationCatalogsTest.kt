package com.radiowave.app

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class StationCatalogsTest {
    private fun provider(name: String, search: suspend (CatalogQuery) -> List<Station>) = object : StationCatalogProvider {
        override val source = name
        override suspend fun search(query: CatalogQuery) = search.invoke(query)
    }
    private val station = Station("test", "Test station", "https://example.com/live.m3u8")

    @Test fun autoFallsBackInOrderAndKeepsWorkingSourceForSession() = runBlocking {
        val tried = mutableListOf<String>()
        val providers = listOf(provider("rb") { throw IOException() }, provider("rp") { throw IOException() }, provider("top") { listOf(station) })
        val session = CatalogSession("auto", providers)
        assertEquals("top", session.search(CatalogQuery("test"), tried::add).source)
        assertEquals(listOf("rb", "rp", "top"), tried)
        tried.clear()
        session.search(CatalogQuery("other"), tried::add)
        assertEquals(listOf("top"), tried)
        tried.clear()
        CatalogSession("auto", providers).search(CatalogQuery(""), tried::add)
        assertEquals(listOf("rb", "rp", "top"), tried)
    }
    @Test fun emptySearchIsNotAFailure() = runBlocking {
        val session = CatalogSession("auto", listOf(provider("rb") { emptyList() }, provider("rp") { error("Must not be called") }))
        val result = session.search(CatalogQuery("missing"))
        assertEquals("rb", result.source)
        assertTrue(result.stations.isEmpty())
    }
    @Test fun manualChoiceDoesNotSilentlySwitch() = runBlocking {
        val calls = mutableListOf<String>()
        val session = CatalogSession("rp", listOf(provider("rb") { error("Wrong source") }, provider("rp") { throw IOException() }, provider("top") { error("Wrong source") }))
        try { session.search(CatalogQuery(""), calls::add); fail("Expected failure") } catch (_: IOException) { }
        assertEquals(listOf("rp"), calls)
    }
    @Test fun cancellationDoesNotTriggerFallback() = runBlocking {
        val calls = mutableListOf<String>()
        val session = CatalogSession("auto", listOf(provider("rb") { throw CancellationException() }, provider("rp") { error("Wrong source") }))
        try { session.search(CatalogQuery(""), calls::add); fail("Expected cancellation") } catch (_: CancellationException) { }
        assertEquals(listOf("rb"), calls)
    }
    @Test fun radioPotokParserKeepsStableIdsUnicodeAndHls() {
        val html = """<script>STATIONS[12] = {"id":"12","type":"radio","name":"Тестовая станция","stream":"[{\"file\":\"javascript:bad\"},{\"file\":\"https://example.com/live.m3u8\"}]"};</script>"""
        val parsed = WebsiteCatalogProvider.parseRadioPotok(html)
        assertEquals("rp:12", parsed.single().id)
        assertEquals("Тестовая станция", parsed.single().name)
        assertEquals(station.url, parsed.single().url)
    }
    @Test fun topParserReadsStreamsAndRejectsForeignStationPages() {
        val html = """<h1>Тест FM</h1><p class="genres"><a>Рок</a></p><script>var STREAMS = '[{"url":"https://example.com/live.m3u8"}]';</script>"""
        val parsed = WebsiteCatalogProvider.parseTopStation(html, "test-fm")!!
        assertEquals("top:test-fm", parsed.id)
        assertEquals(station.url, parsed.url)
        assertEquals("Рок", parsed.genre)
        val links = WebsiteCatalogProvider.parseTopLinks("""<ul><li><a href="/web/test-fm">Test</a></li><li><a href="https://evil.example/web/other">Other</a></li></ul>""", true)
        assertEquals(listOf("test-fm" to "/web/test-fm"), links)
        assertNull(WebsiteCatalogProvider.parseTopStation("<h1>Broken</h1>", "broken"))
    }
    @Test fun allCatalogResultsAreRecognizedForPersistence() {
        for (id in listOf("rb:1", "rp:1", "top:one")) assertTrue(station.copy(id = id).isCatalogStation())
        assertFalse(station.copy(id = "custom:1").isCatalogStation())
    }
    @Test fun liveAlternativeCatalogSearches() = runBlocking {
        assumeTrue(System.getenv("AF_CATALOG_LIVE_TEST") == "1")
        for (source in listOf("rp", "top")) {
            val results = WebsiteCatalogProvider(source).search(CatalogQuery("Маяк"))
            assertTrue("$source returned no stations", results.isNotEmpty())
            assertTrue(results.any { it.name.contains("Маяк", ignoreCase = true) })
            assertTrue(results.all { it.url.startsWith("http") && it.isCatalogStation() })
            println("$source: ${results.size} valid station streams")
        }
    }
}
