package com.novera.app.util

import com.novera.app.data.MusicTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.9.29: ranking hasil "Lagu" — lagu nyata di atas rekaman kata/podcast. */
class MusicSearchRankTest {

    private fun track(title: String, artist: String?, provider: String,
                      dur: Int = 200): MusicTrack = MusicTrack(
        id = title + provider,
        title = title,
        artistId = "na:x",
        albumId = null,
        folderId = "net",
        durationSec = dur,
        tag = "Internet",
        addedOrder = 0,
        path = null,
        streamUrl = "https://example.test/a.mp3",
        netArtUrl = null,
        netArtist = artist,
        netAlbum = null,
        netProvider = provider,
        netFull = provider == "Audius"
    )

    @Test
    fun normRemovesAccentsAndPunctuation() {
        assertEquals("montagem nada tropica", MusicSearchRank.norm("Montagem Nada Trópica!"))
    }

    @Test
    fun spokenWordAndPodcastsArePenalized() {
        assertTrue(MusicSearchRank.isSpokenWord(
            track("LL-Q150 (fra)-WikiLucas00-surface.wav", "WikiLucas00", "Wikimedia Commons")))
        assertTrue(MusicSearchRank.isSpokenWord(
            track("En-us-surface mount technology.ogg", "Someone", "Wikimedia Commons")))
        assertTrue(MusicSearchRank.isSpokenWord(
            track("Podcast da rede HUMANAS", "Rede", "Internet Archive")))
    }

    @Test
    fun realSongRanksAboveDictionaryRecordingForSameQuery() {
        val song = track("Montagem Nada Tropica", "Eternxlkz", "Audius")
        val spoken = track("LL-Q150 (fra)-WikiLucas00-montagem.wav", "WikiLucas00", "Wikimedia Commons")
        val ranked = MusicSearchRank.rank(listOf(spoken, song), "Montagem")
        assertEquals(song, ranked.first())
        assertTrue(MusicSearchRank.score(song, "Montagem") >
            MusicSearchRank.score(spoken, "Montagem"))
    }

    @Test
    fun exactTitleBeatsPrefixAndProviderBonus() {
        val exact = track("Montagem", "X", "Apple")
        val prefix = track("Montagem Nada", "Y", "Audius")
        assertTrue(MusicSearchRank.score(exact, "Montagem") >
            MusicSearchRank.score(prefix, "Montagem"))
    }
}
