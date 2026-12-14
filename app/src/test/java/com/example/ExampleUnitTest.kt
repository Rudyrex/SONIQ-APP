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
import org.junit.Test

class ExampleUnitTest {

    private data class DummyTrack(
        val title: String,
        val fileName: String,
        val dateAdded: Long
    )

    @Test
    fun defaultMinDuration_andDefaultPalette_matchRequirements() {
        assertEquals(90_000L, AudioScannerRepository.DEFAULT_MIN_DURATION_MS)
        val defaults = UserSettings()
        assertEquals(90, defaults.minDurationSec)
        assertEquals(AccentPalette.CORAL, defaults.accentPalette)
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
    fun sortItems_handlesTitleFileNameAndDateAdded() {
        val t1 = DummyTrack(title = "Zeta", fileName = "02_track.mp3", dateAdded = 200L)
        val t2 = DummyTrack(title = "Alfa", fileName = "01_track.mp3", dateAdded = 500L)
        val list = listOf(t1, t2)

        assertEquals(
            listOf("Alfa", "Zeta"),
            AudioScannerRepository.sortItems(
                items = list,
                field = TrackSortField.TITLE,
                direction = SortDirection.ASCENDING,
                titleSelector = { it.title },
                fileNameSelector = { it.fileName },
                dateAddedSelector = { it.dateAdded }
            ).map { it.title }
        )
        assertEquals(
            listOf("Zeta", "Alfa"),
            AudioScannerRepository.sortItems(
                items = list,
                field = TrackSortField.TITLE,
                direction = SortDirection.DESCENDING,
                titleSelector = { it.title },
                fileNameSelector = { it.fileName },
                dateAddedSelector = { it.dateAdded }
            ).map { it.title }
        )
        assertEquals(
            listOf("01_track.mp3", "02_track.mp3"),
            AudioScannerRepository.sortItems(
                items = list,
                field = TrackSortField.FILE_NAME,
                direction = SortDirection.ASCENDING,
                titleSelector = { it.title },
                fileNameSelector = { it.fileName },
                dateAddedSelector = { it.dateAdded }
            ).map { it.fileName }
        )
        assertEquals(
            listOf(500L, 200L),
            AudioScannerRepository.sortItems(
                items = list,
                field = TrackSortField.DATE_ADDED,
                direction = SortDirection.DESCENDING,
                titleSelector = { it.title },
                fileNameSelector = { it.fileName },
                dateAddedSelector = { it.dateAdded }
            ).map { it.dateAdded }
        )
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
