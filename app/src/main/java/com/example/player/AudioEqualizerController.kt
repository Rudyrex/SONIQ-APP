package com.example.player

import android.media.audiofx.Equalizer
import com.example.model.EqualizerBandInfo
import com.example.model.EqualizerHardwareInfo
import com.example.model.EqualizerMode
import com.example.model.EqualizerPreset
import com.example.model.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AudioEqualizerController {

    private var equalizer: Equalizer? = null
    private var currentSessionId: Int = 0
    private var latestSettings: UserSettings = UserSettings()

    private val _hardwareInfo = MutableStateFlow(EqualizerHardwareInfo())
    val hardwareInfo: StateFlow<EqualizerHardwareInfo> = _hardwareInfo.asStateFlow()

    fun onAudioSessionIdChanged(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (currentSessionId == audioSessionId && equalizer != null) {
            applySettings(latestSettings)
            return
        }
        currentSessionId = audioSessionId
        recreateEqualizer(audioSessionId)
        applySettings(latestSettings)
    }

    fun applySettings(settings: UserSettings) {
        latestSettings = settings
        if (settings.equalizerMode == EqualizerMode.SYSTEM) {
            runCatching { equalizer?.enabled = false }
            return
        }

        if (equalizer == null && currentSessionId > 0) {
            recreateEqualizer(currentSessionId)
        }

        val eq = equalizer ?: return
        try {
            eq.enabled = true
            val bandCount = eq.numberOfBands.toInt().coerceAtLeast(0)
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()

            val targetLevels = if (settings.selectedPreset == EqualizerPreset.CUSTOM) {
                settings.customBandLevelsMb
            } else {
                settings.selectedPreset.bandOffsetsMb
            }

            val updatedBands = mutableListOf<EqualizerBandInfo>()
            for (i in 0 until bandCount) {
                val desiredMb = targetLevels.getOrElse(i) { 0 }.coerceIn(minMb, maxMb)
                eq.setBandLevel(i.toShort(), desiredMb.toShort())
                updatedBands.add(
                    EqualizerBandInfo(
                        index = i,
                        centerFreqHz = eq.getCenterFreq(i.toShort()) / 1000,
                        levelMb = desiredMb
                    )
                )
            }

            _hardwareInfo.value = EqualizerHardwareInfo(
                isAvailable = true,
                minLevelMb = minMb,
                maxLevelMb = maxMb,
                bands = updatedBands
            )
        } catch (_: Exception) {
            // Ignore transient session release exceptions
        }
    }

    private fun recreateEqualizer(sessionId: Int) {
        release()
        try {
            val eq = Equalizer(0, sessionId)
            equalizer = eq
            val bandCount = eq.numberOfBands.toInt().coerceAtLeast(0)
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val bands = (0 until bandCount).map { i ->
                EqualizerBandInfo(
                    index = i,
                    centerFreqHz = eq.getCenterFreq(i.toShort()) / 1000,
                    levelMb = eq.getBandLevel(i.toShort()).toInt()
                )
            }
            _hardwareInfo.value = EqualizerHardwareInfo(
                isAvailable = true,
                minLevelMb = minMb,
                maxLevelMb = maxMb,
                bands = bands
            )
        } catch (_: Exception) {
            equalizer = null
            _hardwareInfo.value = EqualizerHardwareInfo(isAvailable = false)
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        equalizer = null
    }
}
