package com.radiowave.app

import org.junit.Assert.*
import org.junit.Test

class RadioTrackTextTest {
    @Test fun showsStructuredArtistAndTitle() {
        assertEquals("Исполнитель — Композиция", radioTrackText("Композиция", "Исполнитель", "Радио"))
    }
    @Test fun preservesCombinedIcyTitleWithoutGuessingSeparators() {
        assertEquals("Artist - Song - Live", radioTrackText("Artist - Song - Live", "Station", "Station"))
    }
    @Test fun hidesStationFallbackWhenStreamHasNoTitle() {
        assertNull(radioTrackText("Station", "Station", "Station"))
        assertNull(radioTrackText(null, "Artist", "Station"))
        assertNull(radioTrackText("  \u0000\n", null, "Station"))
    }
    @Test fun cleansStreamControlCharactersAndRetainsUnicode() {
        assertEquals("歌手 — 歌曲 名称", radioTrackText("歌曲\u0000\n名称", " 歌手 ", "Radio"))
    }
    @Test fun doesNotRepeatArtistWhenItMatchesTitle() {
        assertEquals("Live show", radioTrackText("Live show", "Live show", "Station"))
    }
    @Test fun clearsTrackWhenSwitchingToStationWithoutMetadata() {
        assertNotNull(radioTrackText("Song", "Artist", "First station"))
        assertNull(radioTrackText("Second station", "Second station", "Second station"))
    }
}
