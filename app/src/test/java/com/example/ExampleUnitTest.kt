package com.example

import com.example.data.media.AudioScannerRepository
import com.example.model.AccentPalette
import com.example.model.EqualizerBandInfo
import com.example.model.PlaybackOrderMode
import com.example.model.SortDirection
import com.example.model.TrackSortField
import com.example.model.UserSettings
import com.example.model.formatDurationMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    private data class DummyTrack(
        val id: String,
        val title: String,
        val createdAtMs: Long,
        val durationMs: Long
    )

    @Test
    fun defaultMinDuration_andDefaultPalette_matchRequirements() {
        assertEquals(90_000L, AudioScannerRepository.DEFAULT_MIN_DURATION_MS)
        val defaults = UserSettings()
        assertEquals(90, defaults.minDurationSec)
        assertEquals(AccentPalette.CORAL, defaults.accentPalette)
        assertEquals(TrackSortField.ALPHABETICAL, defaults.sortField)
        assertEquals(SortDirection.ASCENDING, defaults.sortDirection)
    }

    @Test
    fun playbackOrderMode_cyclesCorrectly() {
        val start = PlaybackOrderMode.NORMAL
        val second = start.next()
        val third = second.next()
        val backToStart = third.next()

        assertEquals(PlaybackOrderMode.SHUFFLE, second)
        assertEquals(PlaybackOrderMode.REPEAT_ONE, third)
        assertEquals(PlaybackOrderMode.NORMAL, backToStart)
    }

    @Test
    fun sortItems_handlesAlphabeticalDateCreatedAndDurationAscendingDescending() {
        val t1 = DummyTrack(id = "1", title = "Zeta", createdAtMs = 200_000L, durationMs = 240_000L)
        val t2 = DummyTrack(id = "2", title = "Árbol", createdAtMs = 500_000L, durationMs = 120_000L)
        val t3 = DummyTrack(id = "3", title = "Beta", createdAtMs = 350_000L, durationMs = 180_000L)
        val list = listOf(t1, t2, t3)

        assertEquals(
            listOf("Árbol", "Beta", "Zeta"),
            AudioScannerRepository.sortItems(
                items = list,
                field = TrackSortField.ALPHABETICAL,
                direction = SortDirection.ASCENDING,
                titleSelector = { it.title },
                createdAtSelector = { it.createdAtMs },
                durationSelector = { it.durationMs },
                idSelector = { it.id }
            ).map { it.title }
        )
        assertEquals(
            listOf("Zeta", "Beta", "Árbol"),
            AudioScannerRepository.sortItems(
                items = list,
                field = TrackSortField.ALPHABETICAL,
                direction = SortDirection.DESCENDING,
                titleSelector = { it.title },
                createdAtSelector = { it.createdAtMs },
                durationSelector = { it.durationMs },
                idSelector = { it.id }
            ).map { it.title }
        )
        assertEquals(
            listOf(200_000L, 350_000L, 500_000L),
            AudioScannerRepository.sortItems(
                items = list,
                field = TrackSortField.DATE_CREATED,
                direction = SortDirection.ASCENDING,
                titleSelector = { it.title },
                createdAtSelector = { it.createdAtMs },
                durationSelector = { it.durationMs },
                idSelector = { it.id }
            ).map { it.createdAtMs }
        )
        assertEquals(
            listOf(500_000L, 350_000L, 200_000L),
            AudioScannerRepository.sortItems(
                items = list,
                field = TrackSortField.DATE_CREATED,
                direction = SortDirection.DESCENDING,
                titleSelector = { it.title },
                createdAtSelector = { it.createdAtMs },
                durationSelector = { it.durationMs },
                idSelector = { it.id }
            ).map { it.createdAtMs }
        )
        assertEquals(
            listOf(120_000L, 180_000L, 240_000L),
            AudioScannerRepository.sortItems(
                items = list,
                field = TrackSortField.DURATION,
                direction = SortDirection.ASCENDING,
                titleSelector = { it.title },
                createdAtSelector = { it.createdAtMs },
                durationSelector = { it.durationMs },
                idSelector = { it.id }
            ).map { it.durationMs }
        )
        assertEquals(
            listOf(240_000L, 180_000L, 120_000L),
            AudioScannerRepository.sortItems(
                items = list,
                field = TrackSortField.DURATION,
                direction = SortDirection.DESCENDING,
                titleSelector = { it.title },
                createdAtSelector = { it.createdAtMs },
                durationSelector = { it.durationMs },
                idSelector = { it.id }
            ).map { it.durationMs }
        )
    }

    @Test
    fun supportedAudioFormats_acceptsOnlyMp3AacM4aFlacWavOgg() {
        assertTrue(AudioScannerRepository.isSupportedAudioFormat("song.mp3", null))
        assertTrue(AudioScannerRepository.isSupportedAudioFormat("song.AAC", null))
        assertTrue(AudioScannerRepository.isSupportedAudioFormat("song.m4a", null))
        assertTrue(AudioScannerRepository.isSupportedAudioFormat("song.flac", null))
        assertTrue(AudioScannerRepository.isSupportedAudioFormat("song.wav", null))
        assertTrue(AudioScannerRepository.isSupportedAudioFormat("song.ogg", null))

        assertFalse(AudioScannerRepository.isSupportedAudioFormat("voice.opus", "audio/opus"))
        assertFalse(AudioScannerRepository.isSupportedAudioFormat("voice.amr", "audio/amr"))
        assertFalse(AudioScannerRepository.isSupportedAudioFormat("track.wma", "audio/x-ms-wma"))
        assertFalse(AudioScannerRepository.isSupportedAudioFormat("video.mp4", "video/mp4"))
        assertFalse(AudioScannerRepository.isSupportedAudioFormat("note.3gp", "audio/3gpp"))
    }

    @Test
    fun durationFormatting_formatsMinutesAndHours() {
        assertEquals("01:31", formatDurationMs(91_000L))
        assertEquals("03:45", formatDurationMs(225_000L))
        assertEquals("1:02:05", formatDurationMs(3_725_000L))
    }

    @Test
    fun equalizerBandFormatting_displaysHzKhzAndDb() {
        val bass = EqualizerBandInfo(index = 0, centerFreqHz = 60, levelMb = 400)
        val high = EqualizerBandInfo(index = 4, centerFreqHz = 14000, levelMb = -250)

        assertEquals("60 Hz", bass.formattedFrequency)
        assertEquals("+4.0 dB", bass.formattedDb)
        assertEquals("14 kHz", high.formattedFrequency)
        assertEquals("-2.5 dB", high.formattedDb)
    }
}
