package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.audio.AudioExportOptions
import com.example.audio.ExportFormat
import com.example.audio.ExportQuality
import com.example.audio.ExportUiState
import com.example.audio.MidiSong
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioAmberDim
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioEmeraldDim
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioStrip
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportAudioSheet(
    song: MidiSong?,
    activeSf2Name: String,
    exportState: ExportUiState,
    onStartExport: (AudioExportOptions) -> Unit,
    onCancelExport: () -> Unit,
    onShare: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var format by remember { mutableStateOf(ExportFormat.MP3) }
    var quality by remember { mutableStateOf(ExportQuality.HIGH_256) }
    var includeMixer by remember { mutableStateOf(true) }
    var includeEqFx by remember { mutableStateOf(true) }
    var includeTempoTranspose by remember { mutableStateOf(true) }
    var normalizePeak by remember { mutableStateOf(true) }

    val availableQualities = remember(format) {
        if (format == ExportFormat.WAV_LOSSLESS) {
            listOf(ExportQuality.LOSSLESS_44, ExportQuality.LOSSLESS_48)
        } else {
            listOf(
                ExportQuality.COMPACT_128,
                ExportQuality.STANDARD_192,
                ExportQuality.HIGH_256,
                ExportQuality.ULTRA_320
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (exportState !is ExportUiState.Exporting) onDismiss()
        },
        sheetState = sheetState,
        containerColor = StudioDeck,
        contentColor = StudioTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioAmberDim),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.AudioFile, contentDescription = null, tint = StudioAmber, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("Export Audio", style = MaterialTheme.typography.titleLarge, color = StudioTextPrimary)
                        Text(
                            text = song?.title ?: "No track loaded",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary
                        )
                    }
                }
                IconButton(onClick = { if (exportState !is ExportUiState.Exporting) onDismiss() }) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = StudioTextSecondary)
                }
            }

            when (exportState) {
                is ExportUiState.Exporting -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioStrip)
                            .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(exportState.phase, style = MaterialTheme.typography.titleSmall, color = StudioAmber)
                        LinearProgressIndicator(
                            progress = { exportState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = StudioAmber,
                            trackColor = StudioObsidian
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${(exportState.progress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioTextPrimary
                            )
                            OutlinedButton(
                                onClick = onCancelExport,
                                modifier = Modifier.testTag("export_cancel_button")
                            ) {
                                Text("Cancel", color = StudioCrimson)
                            }
                        }
                    }
                }

                is ExportUiState.Success -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioEmeraldDim)
                            .border(1.dp, StudioEmerald.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StudioEmerald)
                            Text("Exported to Music/MidiCraft", style = MaterialTheme.typography.titleMedium, color = StudioEmerald)
                        }
                        Text(exportState.fileName, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
                        Text(
                            text = "${exportState.formatLabel} • ${exportState.qualityLabel} • ${formatBytes(exportState.sizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary
                        )
                        exportState.note?.let { note ->
                            Text(note, style = MaterialTheme.typography.bodySmall, color = StudioCyan)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val mime = when (exportState.formatLabel) {
                                        "WAV" -> "audio/wav"
                                        "MP3" -> "audio/mpeg"
                                        else -> "audio/mp4"
                                    }
                                    onShare(exportState.outputUri, mime)
                                },
                                modifier = Modifier.weight(1f).testTag("export_share_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share")
                            }
                            Button(
                                onClick = onDismiss,
                                colors = ButtonDefaults.buttonColors(containerColor = StudioAmber, contentColor = StudioObsidian),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Done")
                            }
                        }
                    }
                }

                is ExportUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioStrip)
                            .border(1.dp, StudioCrimson.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = StudioCrimson)
                            Text("Export failed", style = MaterialTheme.typography.titleSmall, color = StudioCrimson)
                        }
                        Text(exportState.message, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                        Button(onClick = { onStartExport(AudioExportOptions(format, quality, includeMixer, includeEqFx, includeTempoTranspose, normalizePeak)) }) {
                            Text("Retry")
                        }
                    }
                }

                ExportUiState.Idle -> {
                    // Format selector
                    Text("FORMAT", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExportFormat.entries.forEach { fmt ->
                            val selected = format == fmt
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) StudioAmberDim else StudioStrip)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) StudioAmber else StudioBorder,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        format = fmt
                                        quality = if (fmt == ExportFormat.WAV_LOSSLESS) ExportQuality.LOSSLESS_44 else ExportQuality.HIGH_256
                                    }
                                    .padding(vertical = 12.dp, horizontal = 12.dp)
                                    .testTag("export_format_${fmt.extension}")
                            ) {
                                Column {
                                    Text(
                                        text = fmt.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) StudioAmber else StudioTextPrimary
                                    )
                                    Text(
                                        text = if (fmt == ExportFormat.WAV_LOSSLESS) "Studio Master PCM" else "Real MP3 • 128–320 kbps",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioTextSecondary
                                    )
                                }
                            }
                        }
                    }

                    // Quality preset selector
                    Text("QUALITY", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        availableQualities.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { q ->
                                    val selected = quality == q
                                    val estBytes = if (song != null) {
                                        ((song.durationSec + 1.5) * (q.bitrateBps / 8.0)).toLong()
                                    } else 0L
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (selected) StudioAmberDim else StudioStrip)
                                            .border(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) StudioAmber else StudioBorder,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { quality = q }
                                            .padding(12.dp)
                                            .testTag("export_quality_${q.id}")
                                    ) {
                                        Column {
                                            Text(
                                                text = q.label,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (selected) StudioAmber else StudioTextPrimary
                                            )
                                            Text(
                                                text = q.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = StudioTextSecondary
                                            )
                                            if (estBytes > 0) {
                                                Text(
                                                    text = "~${formatBytes(estBytes)} • ${q.sampleRateHz / 1000.0}kHz",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StudioCyan,
                                                    modifier = Modifier.padding(top = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    // Render Engine options
                    Text("RENDER OPTIONS ($activeSf2Name)", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(StudioStrip)
                            .border(1.dp, StudioBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        ExportSwitchRow("Include Mixer (Vol / Pan / Mute / Solo)", includeMixer) { includeMixer = it }
                        ExportSwitchRow("Include 7-Band EQ, Reverb & Chorus", includeEqFx) { includeEqFx = it }
                        ExportSwitchRow("Apply Tempo & Transpose", includeTempoTranspose) { includeTempoTranspose = it }
                        ExportSwitchRow("Normalize Peak (-1 dBFS)", normalizePeak) { normalizePeak = it }
                    }

                    Button(
                        onClick = {
                            onStartExport(
                                AudioExportOptions(
                                    format = format,
                                    quality = quality,
                                    includeMixer = includeMixer,
                                    includeEqAndFx = includeEqFx,
                                    includeTransposeAndTempo = includeTempoTranspose,
                                    normalizePeak = normalizePeak
                                )
                            )
                        },
                        enabled = song != null,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioAmber, contentColor = StudioObsidian),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("start_export_button")
                    ) {
                        Text(
                            text = "Export ${if (format == ExportFormat.WAV_LOSSLESS) "WAV" else "MP3"} (${quality.label})",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = StudioTextPrimary,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = StudioObsidian,
                checkedTrackColor = StudioAmber
            )
        )
    }
}
