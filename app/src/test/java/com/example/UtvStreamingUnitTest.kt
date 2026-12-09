package com.example

import com.example.data.provider.OpenCinemaProvider
import com.example.data.remote.asCleanString
import com.example.data.remote.asCleanStringList
import com.example.data.remote.stripHtmlTags
import com.example.data.repository.RealCatalogRepository
import com.example.domain.model.ContinueWatchingEntry
import com.example.domain.model.Episode
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackSession
import com.example.domain.model.StreamFormat
import com.example.domain.provider.StreamUrlValidator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UtvStreamingUnitTest {

    @Test
    fun streamUrlValidator_enforcesHttpsAndDetectsFormats() {
        assertTrue(StreamUrlValidator.isValidPlayableUrl("https://cdn.example.org/stream/master.m3u8"))
        assertTrue(StreamUrlValidator.isValidPlayableUrl("https://archive.org/download/sample/video.mp4?token=1"))
        assertFalse(StreamUrlValidator.isValidPlayableUrl("http://insecure.example.org/video.mp4"))
        assertFalse(StreamUrlValidator.isValidPlayableUrl(""))
        assertFalse(StreamUrlValidator.isValidPlayableUrl("not a url"))

        assertEquals(StreamFormat.HLS, StreamUrlValidator.detectFormat("https://host.org/master.m3u8?auth=abc"))
        assertEquals(StreamFormat.DASH, StreamUrlValidator.detectFormat("https://host.org/manifest.mpd"))
        assertEquals(StreamFormat.MP4, StreamUrlValidator.detectFormat("https://host.org/movie.mp4"))
    }

    @Test
    fun openCinemaProvider_returnsValidHttpsStreams() = runBlocking {
        val provider = OpenCinemaProvider()
        val catalog = provider.getAuthorizedOpenCinemaItems()
        assertTrue("Expected at least 4 authorized CC BY films", catalog.size >= 4)

        catalog.forEach { film ->
            assertTrue(provider.canHandle(film))
            val streams = provider.resolveStreams(film, episode = null)
            assertTrue("Expected playable streams for ${film.title}", streams.isNotEmpty())
            streams.forEach { source ->
                assertTrue(
                    "Expected HTTPS URL for ${film.title}: ${source.url}",
                    StreamUrlValidator.isValidPlayableUrl(source.url),
                )
            }
        }
    }

    @Test
    fun remoteFieldNormalizers_handleStringsListsAndHtml() {
        assertEquals("Public Domain", "  Public Domain  ".asCleanString())
        assertEquals("First Item", listOf("First Item", "Second").asCleanString())
        assertEquals(listOf("Sci-Fi", "Drama"), "Sci-Fi; Drama".asCleanStringList())
        assertEquals(listOf("Telugu", "Action"), listOf("Telugu", "Action").asCleanStringList())
        assertEquals("A gripping story & mystery.", "<p>A <b>gripping</b> story &amp; mystery.</p>".stripHtmlTags())
    }

    @Test
    fun playbackSession_computesNextAndPreviousEpisodes() {
        val film = OpenCinemaProvider().getAuthorizedOpenCinemaItems().first()
        val episodes = listOf(
            Episode(id = "ep1", seriesId = film.id, seasonNumber = 1, episodeNumber = 1, title = "Pilot", overview = ""),
            Episode(id = "ep2", seriesId = film.id, seasonNumber = 1, episodeNumber = 2, title = "Second", overview = ""),
            Episode(id = "ep3", seriesId = film.id, seasonNumber = 1, episodeNumber = 3, title = "Finale", overview = ""),
        )

        val sessionMid = PlaybackSession(
            mediaItem = film,
            episode = episodes[1],
            allEpisodes = episodes,
            sources = film.directStreams,
        )

        assertEquals("ep1", sessionMid.previousEpisode?.id)
        assertEquals("ep3", sessionMid.nextEpisode?.id)
        assertEquals("${film.id}_s1_e2", sessionMid.contentKey)
        assertEquals("S01E02", episodes[1].episodeCode)

        val sessionEnd = sessionMid.copy(episode = episodes[2])
        assertNull(sessionEnd.nextEpisode)
        assertEquals("ep2", sessionEnd.previousEpisode?.id)
    }

    @Test
    fun continueWatchingEntry_formatsProgressAndRemainingTime() {
        val entry = ContinueWatchingEntry(
            contentKey = "ia_classic_s1_e2",
            mediaId = "ia_classic",
            mediaType = MediaType.TV_SERIES,
            title = "Classic Sci-Fi",
            subtitle = "1955 • Sci-Fi",
            artworkUrl = "https://archive.org/services/img/classic_scifi",
            seasonNumber = 1,
            episodeNumber = 2,
            episodeTitle = "Orbit Zero",
            positionMs = 600_000L,
            durationMs = 2_400_000L,
            providerId = "internet_archive",
            sourceIdentifier = "classic_scifi",
            streamUrl = "https://archive.org/download/classic_scifi/ep2.mp4",
            updatedAt = 1L,
        )
        assertEquals(0.25f, entry.progressFraction, 0.01f)
        assertEquals("30m left", entry.remainingLabel)
    }

    @Test
    fun similarItems_excludesSelfAndPrioritizesSharedGenres() {
        val catalog = OpenCinemaProvider().getAuthorizedOpenCinemaItems()
        val repo = RealCatalogRepository()
        val target = catalog.first()
        val similar = repo.getSimilarItems(target, catalog)
        assertTrue(similar.none { it.id == target.id })
        assertEquals(catalog.size - 1, similar.size)
    }
}
