package com.example.model

enum class EqualizerMode {
    APP,
    SYSTEM
}

enum class TrackSortField(val label: String) {
    TITLE("Alfabético"),
    FILE_NAME("Por nombre"),
    DATE_ADDED("Fecha agregado")
}

enum class SortDirection(val label: String) {
    ASCENDING("Ascendente"),
    DESCENDING("Descendente")
}

enum class AccentPalette(
    val label: String,
    val lightPrimaryHex: Long,
    val lightContainerHex: Long,
    val lightOnContainerHex: Long,
    val darkPrimaryHex: Long,
    val darkContainerHex: Long,
    val darkOnContainerHex: Long
) {
    CORAL(
        label = "Coral",
        lightPrimaryHex = 0xFFE04F2F,
        lightContainerHex = 0xFFFCE2DC,
        lightOnContainerHex = 0xFF7B210E,
        darkPrimaryHex = 0xFFFF6B4A,
        darkContainerHex = 0xFF4A2017,
        darkOnContainerHex = 0xFFFFDAD2
    ),
    COBALT(
        label = "Cobalto",
        lightPrimaryHex = 0xFF2563EB,
        lightContainerHex = 0xFFDBEAFE,
        lightOnContainerHex = 0xFF1E3A8A,
        darkPrimaryHex = 0xFF60A5FA,
        darkContainerHex = 0xFF172554,
        darkOnContainerHex = 0xFFDBEAFE
    ),
    EMERALD(
        label = "Esmeralda",
        lightPrimaryHex = 0xFF1F7A5C,
        lightContainerHex = 0xFFD1FAE5,
        lightOnContainerHex = 0xFF064E3B,
        darkPrimaryHex = 0xFF4ADE80,
        darkContainerHex = 0xFF064E3B,
        darkOnContainerHex = 0xFFD1FAE5
    ),
    AMBER(
        label = "Ámbar",
        lightPrimaryHex = 0xFFD97706,
        lightContainerHex = 0xFFFEF3C7,
        lightOnContainerHex = 0xFF78350F,
        darkPrimaryHex = 0xFFFBBF24,
        darkContainerHex = 0xFF451A03,
        darkOnContainerHex = 0xFFFEF3C7
    ),
    VIOLET(
        label = "Violeta",
        lightPrimaryHex = 0xFF7C3AED,
        lightContainerHex = 0xFFEDE9FE,
        lightOnContainerHex = 0xFF4C1D95,
        darkPrimaryHex = 0xFFA78BFA,
        darkContainerHex = 0xFF2E1065,
        darkOnContainerHex = 0xFFEDE9FE
    ),
    ROSE(
        label = "Carmesí",
        lightPrimaryHex = 0xFFDB2777,
        lightContainerHex = 0xFFFCE7F3,
        lightOnContainerHex = 0xFF831843,
        darkPrimaryHex = 0xFFF472B6,
        darkContainerHex = 0xFF500724,
        darkOnContainerHex = 0xFFFCE7F3
    )
}

enum class EqualizerPreset(val label: String, val bandOffsetsMb: List<Int>) {
    FLAT("Plano", listOf(0, 0, 0, 0, 0)),
    POP("Pop", listOf(-100, 200, 400, 200, -100)),
    ROCK("Rock", listOf(400, 200, -100, 300, 500)),
    JAZZ("Jazz", listOf(300, 100, -200, 200, 400)),
    CLASSICAL("Clásica", listOf(400, 200, -100, 300, 400)),
    ACOUSTIC("Acústica", listOf(300, 100, 200, 300, 200)),
    BASS_BOOST("Graves", listOf(600, 400, 0, 0, 0)),
    CUSTOM("Personalizado", listOf(0, 0, 0, 0, 0))
}

data class EqualizerBandInfo(
    val index: Int,
    val centerFreqHz: Int,
    val levelMb: Int
) {
    val formattedFrequency: String
        get() = if (centerFreqHz >= 1000) {
            val khz = centerFreqHz / 1000f
            if (khz % 1f == 0f) "${khz.toInt()} kHz" else String.format("%.1f kHz", khz)
        } else {
            "$centerFreqHz Hz"
        }

    val formattedDb: String
        get() {
            val db = levelMb / 100f
            val sign = if (db > 0f) "+" else ""
            return String.format("%s%.1f dB", sign, db)
        }
}

data class UserSettings(
    val isDarkTheme: Boolean = false,
    val accentPalette: AccentPalette = AccentPalette.CORAL,
    val equalizerMode: EqualizerMode = EqualizerMode.APP,
    val selectedPreset: EqualizerPreset = EqualizerPreset.FLAT,
    val customBandLevelsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val crossfadeEnabled: Boolean = false,
    val crossfadeDurationSec: Int = 4,
    val minDurationSec: Int = 90,
    val sortField: TrackSortField = TrackSortField.TITLE,
    val sortDirection: SortDirection = SortDirection.ASCENDING
)

data class EqualizerHardwareInfo(
    val isAvailable: Boolean = false,
    val minLevelMb: Int = -1500,
    val maxLevelMb: Int = 1500,
    val bands: List<EqualizerBandInfo> = defaultFiveBands()
) {
    companion object {
        fun defaultFiveBands(levels: List<Int> = listOf(0, 0, 0, 0, 0)): List<EqualizerBandInfo> {
            val defaultFreqs = listOf(60, 230, 910, 3600, 14000)
            return defaultFreqs.mapIndexed { idx, freq ->
                EqualizerBandInfo(
                    index = idx,
                    centerFreqHz = freq,
                    levelMb = levels.getOrElse(idx) { 0 }
                )
            }
        }
    }
}
