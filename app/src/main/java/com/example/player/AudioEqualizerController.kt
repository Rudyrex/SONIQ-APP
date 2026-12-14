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
    private var secondaryEqualizer: Equalizer? = null
    private var currentSessionId: Int = 0
    private var secondarySessionId: Int = 0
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
        recreatePrimaryEqualizer(audioSessionId)
        applySettings(latestSettings)
    }

    fun onSecondaryAudioSessionIdChanged(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (secondarySessionId == audioSessionId && secondaryEqualizer != null) {
            applyToInstance(secondaryEqualizer, latestSettings)
            return
        }
        secondarySessionId = audioSessionId
        runCatching { secondaryEqualizer?.release() }
        secondaryEqualizer = runCatching { Equalizer(0, audioSessionId) }.getOrNull()
        applyToInstance(secondaryEqualizer, latestSettings)
    }

    fun applySettings(settings: UserSettings) {
        latestSettings = settings
        if (settings.equalizerMode == EqualizerMode.SYSTEM) {
            runCatching { equalizer?.enabled = false }
            runCatching { secondaryEqualizer?.enabled = false }
            return
        }

        if (equalizer == null && currentSessionId > 0) {
            recreatePrimaryEqualizer(currentSessionId)
        }
        if (secondaryEqualizer == null && secondarySessionId > 0) {
            secondaryEqualizer = runCatching { Equalizer(0, secondarySessionId) }.getOrNull()
        }

        applyToInstance(secondaryEqualizer, settings)
        val eq = equalizer ?: return
        val updatedBands = applyToInstance(eq, settings) ?: return
        runCatching {
            val range = eq.bandLevelRange
            _hardwareInfo.value = EqualizerHardwareInfo(
                isAvailable = true,
                minLevelMb = range[0].toInt(),
                maxLevelMb = range[1].toInt(),
                bands = updatedBands
            )
        }
    }

    private fun applyToInstance(eq: Equalizer?, settings: UserSettings): List<EqualizerBandInfo>? {
        if (eq == null) return null
        return try {
            eq.enabled = settings.equalizerMode == EqualizerMode.APP
            val bandCount = eq.numberOfBands.toInt().coerceAtLeast(0)
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val targetLevels = if (settings.selectedPreset == EqualizerPreset.CUSTOM) {
                settings.customBandLevelsMb
            } else {
                settings.selectedPreset.bandOffsetsMb
            }
            val updated = mutableListOf<EqualizerBandInfo>()
            for (i in 0 until bandCount) {
                val desiredMb = targetLevels.getOrElse(i) { 0 }.coerceIn(minMb, maxMb)
                eq.setBandLevel(i.toShort(), desiredMb.toShort())
                updated.add(
                    EqualizerBandInfo(
                        index = i,
                        centerFreqHz = eq.getCenterFreq(i.toShort()) / 1000,
                        levelMb = desiredMb
                    )
                )
            }
            updated
        } catch (_: Exception) {
            null
        }
    }

    private fun recreatePrimaryEqualizer(sessionId: Int) {
        runCatching { equalizer?.release() }
        equalizer = null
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
        runCatching { secondaryEqualizer?.release() }
        equalizer = null
        secondaryEqualizer = null
    }
}
