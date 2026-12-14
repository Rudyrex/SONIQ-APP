package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.EqualizerBandInfo
import com.example.model.EqualizerHardwareInfo
import com.example.model.EqualizerMode
import com.example.model.EqualizerPreset
import com.example.model.UserSettings
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(
    settings: UserSettings,
    hardwareInfo: EqualizerHardwareInfo,
    onBack: () -> Unit,
    onSelectPreset: (EqualizerPreset) -> Unit,
    onUpdateBand: (Int, Int) -> Unit,
    onReset: () -> Unit,
    onEnableAppEqualizer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeLevels = if (settings.selectedPreset == EqualizerPreset.CUSTOM) {
        settings.customBandLevelsMb
    } else {
        settings.selectedPreset.bandOffsetsMb
    }

    val displayBands = hardwareInfo.bands.mapIndexed { idx, band ->
        val level = activeLevels.getOrElse(idx) { band.levelMb }
            .coerceIn(hardwareInfo.minLevelMb, hardwareInfo.maxLevelMb)
        band.copy(levelMb = level)
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("equalizer_back")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.equalizer_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onReset,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("equalizer_reset")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Plano")
                }
            }

            if (settings.equalizerMode == EqualizerMode.SYSTEM) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ecualizador del sistema activo",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Activa el ecualizador de la app para escuchar estos ajustes.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        TextButton(
                            onClick = onEnableAppEqualizer,
                            modifier = Modifier.testTag("enable_app_eq_banner_button")
                        ) {
                            Text("Usar de la app")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Frequency response curve visualizer
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            ) {
                EqualizerCurveCanvas(
                    bands = displayBands,
                    minMb = hardwareInfo.minLevelMb,
                    maxMb = hardwareInfo.maxLevelMb,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Preajustes",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                EqualizerPreset.entries.forEach { preset ->
                    val selected = settings.selectedPreset == preset
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectPreset(preset) },
                        label = { Text(preset.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("eq_preset_${preset.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Vertical band faders
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 20.dp)
                ) {
                    displayBands.forEach { band ->
                        EqualizerBandFader(
                            band = band,
                            minMb = hardwareInfo.minLevelMb,
                            maxMb = hardwareInfo.maxLevelMb,
                            onValueChange = { newMb -> onUpdateBand(band.index, newMb) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("eq_band_slider_${band.index}")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    }
}

@Composable
private fun EqualizerCurveCanvas(
    bands: List<EqualizerBandInfo>,
    minMb: Int,
    maxMb: Int,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val dotCenterColor = MaterialTheme.colorScheme.surface

    Canvas(modifier = modifier) {
        val centerY = size.height / 2f
        drawLine(
            color = gridColor,
            start = Offset(0f, centerY),
            end = Offset(size.width, centerY),
            strokeWidth = 1.5.dp.toPx()
        )
        if (bands.isEmpty()) return@Canvas

        val range = (maxMb - minMb).coerceAtLeast(1).toFloat()
        val points = bands.mapIndexed { index, band ->
            val x = if (bands.size == 1) size.width / 2f else {
                index.toFloat() / (bands.size - 1).toFloat() * size.width
            }
            val norm = ((band.levelMb - minMb).toFloat() / range).coerceIn(0f, 1f)
            val y = size.height - norm * size.height
            Offset(x, y)
        }

        val strokePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 0 until points.lastIndex) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val midX = (p0.x + p1.x) / 2f
                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
            }
        }

        val fillPath = Path().apply {
            addPath(strokePath)
            lineTo(points.last().x, size.height)
            lineTo(points.first().x, size.height)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = 0.28f),
                    lineColor.copy(alpha = 0.0f)
                )
            )
        )

        drawPath(
            path = strokePath,
            color = lineColor,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )

        points.forEach { pt ->
            drawCircle(color = lineColor, radius = 5.dp.toPx(), center = pt)
            drawCircle(color = dotCenterColor, radius = 2.2.dp.toPx(), center = pt)
        }
    }
}

@Composable
private fun EqualizerBandFader(
    band: EqualizerBandInfo,
    minMb: Int,
    maxMb: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val range = (maxMb - minMb).coerceAtLeast(1).toFloat()
    val fraction = ((band.levelMb - minMb).toFloat() / range).coerceIn(0f, 1f)
    val trackBgColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val activeColor = MaterialTheme.colorScheme.primary
    val thumbStrokeColor = MaterialTheme.colorScheme.surface

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Text(
            text = band.formattedDb,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .width(48.dp)
                .height(210.dp)
                .pointerInput(minMb, maxMb) {
                    detectTapGestures { offset ->
                        val f = (1f - offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val newMb = (minMb + f * range).roundToInt()
                        onValueChange(newMb)
                    }
                }
                .pointerInput(minMb, maxMb) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val f = (1f - change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val newMb = (minMb + f * range).roundToInt()
                        onValueChange(newMb)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxHeight().width(36.dp)) {
                val trackWidth = 6.dp.toPx()
                val centerX = size.width / 2f
                val topPad = 10.dp.toPx()
                val usableHeight = (size.height - topPad * 2f).coerceAtLeast(1f)
                val thumbY = topPad + (1f - fraction) * usableHeight
                val zeroFraction = ((0 - minMb).toFloat() / range).coerceIn(0f, 1f)
                val zeroY = topPad + (1f - zeroFraction) * usableHeight

                drawRoundRect(
                    color = trackBgColor,
                    topLeft = Offset(centerX - trackWidth / 2f, topPad),
                    size = Size(trackWidth, usableHeight),
                    cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
                )

                val activeTop = minOf(thumbY, zeroY)
                val activeHeight = kotlin.math.abs(thumbY - zeroY).coerceAtLeast(2.dp.toPx())
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(centerX - trackWidth / 2f, activeTop),
                    size = Size(trackWidth, activeHeight),
                    cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
                )

                drawCircle(
                    color = activeColor,
                    radius = 10.dp.toPx(),
                    center = Offset(centerX, thumbY)
                )
                drawCircle(
                    color = thumbStrokeColor,
                    radius = 4.dp.toPx(),
                    center = Offset(centerX, thumbY)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = band.formattedFrequency,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
