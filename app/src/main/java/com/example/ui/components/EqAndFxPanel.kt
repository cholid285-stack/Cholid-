package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.audio.ChannelFxSettings
import com.example.audio.ChorusSettings
import com.example.audio.EqBands
import com.example.audio.EqSettings
import com.example.audio.MixerChannelState
import com.example.audio.ReverbSettings
import com.example.ui.theme.MidiChannelColors
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioAmberDim
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioStrip
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioViolet
import kotlin.math.roundToInt

/**
 * Horizontal target selector letting users switch EQ & FX between Master Output (-1)
 * and any individual MIDI channel (0..15). Shows a lit dot on targets with active DSP.
 */
@Composable
fun EqTargetSelectorStrip(
    selectedTarget: Int,
    masterHasActiveFx: Boolean,
    channels: List<MixerChannelState>,
    channelFxList: List<ChannelFxSettings>,
    onSelectTarget: (Int) -> Unit,
    onResetTarget: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Master Output 3D Button ("Output Akhir")
            val isMasterSel = selectedTarget < 0
            Studio3dButton(
                label = "OUT",
                active = isMasterSel || masterHasActiveFx,
                accent = if (isMasterSel) StudioAmber else StudioEmerald,
                showLed = true,
                height = 48.dp,
                tag = "eq_target_out",
                onClick = { onSelectTarget(-1) }
            )

            // Per-channel 3D buttons (C1 .. C16)
            for (ch in 0 until 16) {
                val sel = selectedTarget == ch
                val chColor = MidiChannelColors[ch % MidiChannelColors.size]
                val hasFx = channelFxList.getOrNull(ch)?.hasActiveProcessing == true
                Studio3dButton(
                    label = "C${ch + 1}",
                    active = sel || hasFx,
                    accent = if (sel) chColor else StudioCyan,
                    showLed = true,
                    height = 48.dp,
                    tag = "eq_target_ch_$ch",
                    onClick = { onSelectTarget(ch) }
                )
            }
        }

        // Active target summary bar + quick reset
        val isMaster = selectedTarget < 0
        val targetColor = if (isMaster) StudioAmber else MidiChannelColors[selectedTarget % MidiChannelColors.size]
        val activeLabel = if (isMaster) {
            "OUTPUT AKHIR (MASTER BUS)"
        } else {
            val chState = channels.getOrNull(selectedTarget)
            val presetSuffix = chState?.presetName?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
            "CHANNEL ${selectedTarget + 1}$presetSuffix"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioObsidian)
                .border(1.dp, targetColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = activeLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = targetColor,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onResetTarget)
                    .padding(horizontal = 10.dp)
                    .testTag("eq_target_reset"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = StudioTextSecondary
                )
            }
        }
    }
}

/**
 * Reusable 7-band Graphic Equalizer + Stereo Reverb + Stereo Chorus studio rack.
 * Shown both inside the Mixer screen ("EQ & FX" mode) and in a quick sheet from Player.
 */
@Composable
fun EqAndFxRackContent(
    eqSettings: EqSettings,
    reverbSettings: ReverbSettings,
    chorusSettings: ChorusSettings,
    onToggleEq: (Boolean) -> Unit,
    onSelectPreset: (String) -> Unit,
    onUpdateBand: (Int, Float) -> Unit,
    onUpdateReverb: (ReverbSettings) -> Unit,
    onUpdateChorus: (ChorusSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // --- 7-BAND EQUALIZER CARD ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .studio3dPanel(cornerRadius = 16.dp, borderAccent = StudioCyan.copy(alpha = 0.45f), elevation = 6.dp)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
                    Column {
                        Text("7-Band Studio EQ", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                        Text(
                            text = if (eqSettings.enabled) "Preset: ${eqSettings.presetId.uppercase()}" else "Bypassed",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (eqSettings.enabled) StudioCyan else StudioTextMuted
                        )
                    }
                }
                Switch(
                    checked = eqSettings.enabled,
                    onCheckedChange = onToggleEq,
                    modifier = Modifier.testTag("eq_enable_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = StudioObsidian,
                        checkedTrackColor = StudioCyan
                    )
                )
            }

            // Preset chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EqBands.PRESETS.forEach { preset ->
                    val selected = eqSettings.presetId == preset.id && eqSettings.enabled
                    Studio3dButton(
                        label = preset.label,
                        active = selected,
                        accent = StudioCyan,
                        showLed = true,
                        height = 42.dp,
                        tag = "eq_preset_${preset.id}",
                        onClick = { onSelectPreset(preset.id) }
                    )
                }
            }

            // Live EQ response curve
            EqResponseCurve(
                gainsDb = eqSettings.gainsDb,
                enabled = eqSettings.enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
            )

            // 7 Vertical Faders
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                EqBands.LABELS.forEachIndexed { idx, label ->
                    val gain = eqSettings.gainsDb.getOrElse(idx) { 0f }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "%+.0f".format(gain),
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                !eqSettings.enabled -> StudioTextMuted
                                gain > 0.4f -> StudioCyan
                                gain < -0.4f -> StudioAmber
                                else -> StudioTextSecondary
                            }
                        )
                        Box(
                            modifier = Modifier
                                .height(140.dp)
                                .width(44.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Slider(
                                value = gain,
                                onValueChange = { onUpdateBand(idx, it) },
                                valueRange = -12f..12f,
                                enabled = eqSettings.enabled,
                                modifier = Modifier
                                    .layout { measurable, constraints ->
                                        val placeable = measurable.measure(
                                            constraints.copy(
                                                minWidth = constraints.minHeight,
                                                maxWidth = constraints.maxHeight,
                                                minHeight = constraints.minWidth,
                                                maxHeight = constraints.maxWidth
                                            )
                                        )
                                        layout(placeable.height, placeable.width) {
                                            placeable.place(
                                                x = -(placeable.width - placeable.height) / 2,
                                                y = (placeable.width - placeable.height) / 2
                                            )
                                        }
                                    }
                                    .width(134.dp)
                                    .graphicsLayer { rotationZ = -90f }
                                    .testTag("eq_band_$idx"),
                                colors = SliderDefaults.colors(
                                    thumbColor = if (eqSettings.enabled) StudioCyan else StudioTextMuted,
                                    activeTrackColor = StudioCyan,
                                    inactiveTrackColor = StudioObsidian
                                )
                            )
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary
                        )
                    }
                }
            }
        }

        // --- STEREO REVERB RACK ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .studio3dPanel(cornerRadius = 16.dp, borderAccent = StudioViolet.copy(alpha = 0.45f), elevation = 6.dp)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Waves, contentDescription = null, tint = StudioViolet, modifier = Modifier.size(20.dp))
                    Column {
                        Text("Stereo Hall Reverb", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                        Text(
                            text = if (reverbSettings.enabled) "Mix ${(reverbSettings.mix * 100).roundToInt()}% • Room ${(reverbSettings.roomSize * 100).roundToInt()}%" else "Bypassed",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (reverbSettings.enabled) StudioViolet else StudioTextMuted
                        )
                    }
                }
                Switch(
                    checked = reverbSettings.enabled,
                    onCheckedChange = { onUpdateReverb(reverbSettings.copy(enabled = it)) },
                    modifier = Modifier.testTag("reverb_enable_switch"),
                    colors = SwitchDefaults.colors(checkedThumbColor = StudioObsidian, checkedTrackColor = StudioViolet)
                )
            }
            FxSliderRow("Room Size", reverbSettings.roomSize, reverbSettings.enabled, StudioViolet) {
                onUpdateReverb(reverbSettings.copy(roomSize = it))
            }
            FxSliderRow("Damping", reverbSettings.damping, reverbSettings.enabled, StudioViolet) {
                onUpdateReverb(reverbSettings.copy(damping = it))
            }
            FxSliderRow("Wet Mix", reverbSettings.mix, reverbSettings.enabled, StudioViolet) {
                onUpdateReverb(reverbSettings.copy(mix = it))
            }
        }

        // --- STEREO CHORUS RACK ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .studio3dPanel(cornerRadius = 16.dp, borderAccent = StudioAmber.copy(alpha = 0.45f), elevation = 6.dp)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Waves, contentDescription = null, tint = StudioAmber, modifier = Modifier.size(20.dp))
                    Column {
                        Text("Stereo Chorus", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                        val chorusSummary = if (chorusSettings.enabled) {
                            "${"%.1f".format(chorusSettings.rateHz)} Hz • Mix ${(chorusSettings.mix * 100).roundToInt()}%"
                        } else {
                            "Bypassed"
                        }
                        Text(
                            text = chorusSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (chorusSettings.enabled) StudioAmber else StudioTextMuted
                        )
                    }
                }
                Switch(
                    checked = chorusSettings.enabled,
                    onCheckedChange = { onUpdateChorus(chorusSettings.copy(enabled = it)) },
                    modifier = Modifier.testTag("chorus_enable_switch"),
                    colors = SwitchDefaults.colors(checkedThumbColor = StudioObsidian, checkedTrackColor = StudioAmber)
                )
            }
            FxSliderRow(
                label = "Rate",
                value = (chorusSettings.rateHz - 0.1f) / 3.9f,
                enabled = chorusSettings.enabled,
                accent = StudioAmber,
                valueLabel = "%.1f Hz".format(chorusSettings.rateHz)
            ) {
                onUpdateChorus(chorusSettings.copy(rateHz = 0.1f + it * 3.9f))
            }
            FxSliderRow("Depth", chorusSettings.depth, chorusSettings.enabled, StudioAmber) {
                onUpdateChorus(chorusSettings.copy(depth = it))
            }
            FxSliderRow("Wet Mix", chorusSettings.mix, chorusSettings.enabled, StudioAmber) {
                onUpdateChorus(chorusSettings.copy(mix = it))
            }
        }
    }
}

@Composable
private fun EqResponseCurve(
    gainsDb: List<Float>,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioObsidian)
            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(82.dp).padding(horizontal = 12.dp, vertical = 10.dp)) {
            val w = size.width
            val h = size.height
            val midY = h / 2f

            // Reference dB lines
            drawLine(Color(0xFF1F2736), Offset(0f, 0f), Offset(w, 0f), 1.dp.toPx())
            drawLine(Color(0xFF2B354A), Offset(0f, midY), Offset(w, midY), 1.2.dp.toPx())
            drawLine(Color(0xFF1F2736), Offset(0f, h), Offset(w, h), 1.dp.toPx())

            if (gainsDb.isEmpty()) return@Canvas
            val pts = gainsDb.mapIndexed { i, g ->
                val x = (i.toFloat() / (gainsDb.size - 1).coerceAtLeast(1)) * w
                val y = midY - ((g.coerceIn(-12f, 12f) / 12f) * (h * 0.44f))
                Offset(x, y)
            }

            val linePath = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 0 until pts.lastIndex) {
                    val c = pts[i]
                    val n = pts[i + 1]
                    val cx = (c.x + n.x) / 2f
                    cubicTo(cx, c.y, cx, n.y, n.x, n.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(w, midY)
                lineTo(0f, midY)
                close()
            }

            val strokeColor = if (enabled) StudioCyan else StudioTextMuted
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(strokeColor.copy(alpha = 0.25f), Color.Transparent)
                )
            )
            drawPath(
                path = linePath,
                color = strokeColor,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            pts.forEach { p ->
                drawCircle(color = StudioObsidian, radius = 4.dp.toPx(), center = p)
                drawCircle(color = strokeColor, radius = 2.6.dp.toPx(), center = p)
            }
        }
    }
}

@Composable
private fun FxSliderRow(
    label: String,
    value: Float,
    enabled: Boolean,
    accent: Color,
    valueLabel: String = "${(value * 100).roundToInt()}%",
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (enabled) StudioTextSecondary else StudioTextMuted,
            modifier = Modifier.width(72.dp)
        )
        Studio3dHorizontalFader(
            value = value.coerceIn(0f, 1f),
            onValueChange = onChange,
            valueRange = 0f..1f,
            accent = if (enabled) accent else StudioTextMuted,
            enabled = enabled,
            height = 40.dp,
            trackThickness = 6.dp,
            thumbWidth = 18.dp,
            thumbHeight = 20.dp,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) StudioTextPrimary else StudioTextMuted,
            modifier = Modifier.width(44.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqFxBottomSheet(
    eqSettings: EqSettings,
    reverbSettings: ReverbSettings,
    chorusSettings: ChorusSettings,
    onToggleEq: (Boolean) -> Unit,
    onSelectPreset: (String) -> Unit,
    onUpdateBand: (Int, Float) -> Unit,
    onUpdateReverb: (ReverbSettings) -> Unit,
    onUpdateChorus: (ChorusSettings) -> Unit,
    onDismiss: () -> Unit,
    channels: List<MixerChannelState> = emptyList(),
    channelFxList: List<ChannelFxSettings> = emptyList(),
    selectedEqTarget: Int = -1,
    onSelectEqTarget: (Int) -> Unit = {},
    onResetTargetFx: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isMaster = selectedEqTarget < 0
    val activeFx = if (!isMaster) channelFxList.getOrNull(selectedEqTarget) else null
    val activeEq = activeFx?.eq ?: eqSettings
    val activeRev = activeFx?.reverb ?: reverbSettings
    val activeCho = activeFx?.chorus ?: chorusSettings
    val masterHasFx = eqSettings.enabled ||
        (reverbSettings.enabled && reverbSettings.mix > 0.005f) ||
        (chorusSettings.enabled && chorusSettings.mix > 0.005f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioDeck,
        contentColor = StudioTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Equalizer & Effects", style = MaterialTheme.typography.titleLarge, color = StudioTextPrimary)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = StudioTextSecondary)
                }
            }
            if (channelFxList.isNotEmpty()) {
                EqTargetSelectorStrip(
                    selectedTarget = selectedEqTarget,
                    masterHasActiveFx = masterHasFx,
                    channels = channels,
                    channelFxList = channelFxList,
                    onSelectTarget = onSelectEqTarget,
                    onResetTarget = onResetTargetFx
                )
            }
            EqAndFxRackContent(
                eqSettings = activeEq,
                reverbSettings = activeRev,
                chorusSettings = activeCho,
                onToggleEq = onToggleEq,
                onSelectPreset = onSelectPreset,
                onUpdateBand = onUpdateBand,
                onUpdateReverb = onUpdateReverb,
                onUpdateChorus = onUpdateChorus
            )
        }
    }
}
