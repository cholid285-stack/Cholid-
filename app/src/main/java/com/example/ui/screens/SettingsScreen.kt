package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.PersistedStudioSettings
import com.example.ui.components.Studio3dButton
import com.example.ui.components.Studio3dHorizontalFader
import com.example.ui.components.studioRackChassis
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioStrip
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: PersistedStudioSettings,
    folderCount: Int,
    midiCount: Int,
    sf2Count: Int,
    activeSf2Label: String,
    hasActiveSong: Boolean,
    onUpdateSampleRate: (Int) -> Unit,
    onUpdateBufferFrames: (Int) -> Unit,
    onUpdatePolyphony: (Int) -> Unit,
    onUpdateMasterGain: (Float) -> Unit,
    onToggleLimiter: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleAutoLoop: (Boolean) -> Unit,
    onToggleAutoPlayNext: (Boolean) -> Unit,
    onRescanAll: () -> Unit,
    onOpenExportSheet: () -> Unit,
    onToggleShowPlayerVolume: (Boolean) -> Unit = {},
    onUpdateSf2Dynamics: (autoLevel: Boolean, weakBoostDb: Float, warmth: Boolean) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Audio Engine Card
        SettingsSectionCard(title = "AUDIO ENGINE", icon = Icons.Filled.Memory, accent = StudioAmber) {
            Text("Sample Rate", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
            OptionChipRow(
                options = listOf(44_100 to "44.1 kHz", 48_000 to "48 kHz"),
                selected = settings.sampleRateHz,
                accent = StudioAmber,
                onSelect = onUpdateSampleRate
            )

            Spacer(Modifier.height(6.dp))
            Text("Buffer Size (Latency vs Stability)", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
            OptionChipRow(
                options = listOf(256 to "256", 512 to "512", 1024 to "1024", 2048 to "2048"),
                selected = settings.bufferFrames,
                accent = StudioAmber,
                onSelect = onUpdateBufferFrames
            )

            Spacer(Modifier.height(6.dp))
            Text("Max Polyphony (Voices)", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
            OptionChipRow(
                options = listOf(32 to "32 Voices", 64 to "64 Voices", 96 to "96 Voices"),
                selected = settings.maxPolyphony,
                accent = StudioCyan,
                onSelect = onUpdatePolyphony
            )

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Master Output Gain", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                Text("${(settings.masterGain * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = StudioAmber)
            }
            com.example.ui.components.Studio3dHorizontalFader(
                value = settings.masterGain,
                onValueChange = onUpdateMasterGain,
                valueRange = 0f..1.5f,
                accent = StudioAmber,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_master_gain_slider")
            )

            SettingsSwitchRow("Soft Master Limiter (Anti-Clip)", settings.limiterEnabled, onToggleLimiter)
        }

        // SF2 Audio Enhancer Card (Body/Warmth + Auto-Level weak/loud SF2s)
        SettingsSectionCard(title = "SF2 AUDIO ENHANCER", icon = Icons.Filled.AudioFile, accent = StudioAmber) {
            SettingsSwitchRow(
                label = "Auto-Level SF2 (Boost Weak / Tame Loud)",
                checked = settings.sf2AutoLevelEnabled,
                onCheckedChange = {
                    onUpdateSf2Dynamics(it, settings.sf2WeakBoostDb, settings.sf2WarmthEnabled)
                },
                tag = "settings_sf2_autolevel_switch"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Weak SF2 Boost", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                Text("+%.1f dB".format(settings.sf2WeakBoostDb), style = MaterialTheme.typography.labelMedium, color = StudioAmber)
            }
            Studio3dHorizontalFader(
                value = settings.sf2WeakBoostDb,
                onValueChange = {
                    onUpdateSf2Dynamics(settings.sf2AutoLevelEnabled, it, settings.sf2WarmthEnabled)
                },
                valueRange = 0f..12f,
                accent = StudioAmber,
                enabled = settings.sf2AutoLevelEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_sf2_boost_slider")
            )
            SettingsSwitchRow(
                label = "Analog Body & Warmth (Thicker Tone)",
                checked = settings.sf2WarmthEnabled,
                onCheckedChange = {
                    onUpdateSf2Dynamics(settings.sf2AutoLevelEnabled, settings.sf2WeakBoostDb, it)
                },
                tag = "settings_sf2_warmth_switch"
            )
        }

        // Playback Preferences Card
        SettingsSectionCard(title = "PLAYBACK", icon = Icons.Filled.Tune, accent = StudioCyan) {
            SettingsSwitchRow(
                label = "Show Phone Volume Slider on Player",
                checked = settings.showPlayerVolumeSlider,
                onCheckedChange = onToggleShowPlayerVolume,
                tag = "settings_show_player_volume_switch"
            )
            SettingsSwitchRow("Auto-Play Next Track", settings.autoPlayNext, onToggleAutoPlayNext)
            SettingsSwitchRow("Loop Current Song", settings.autoLoopSong, onToggleAutoLoop)
            SettingsSwitchRow("Keep Screen On During Playback", settings.keepScreenOn, onToggleKeepScreenOn)
        }

        // Quick Export Audio Card
        SettingsSectionCard(title = "AUDIO EXPORT", icon = Icons.Filled.AudioFile, accent = StudioAmber) {
            Text(
                text = "Render the current MIDI track with your active SoundFont ($activeSf2Label), Mixer, EQ, Reverb & Chorus to high-quality audio (128–320 kbps MP3/AAC/M4A or Lossless WAV).",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary
            )
            com.example.ui.components.Studio3dButton(
                label = "Open Export Audio",
                active = hasActiveSong,
                filledWhenActive = true,
                accent = StudioAmber,
                showLed = false,
                height = 48.dp,
                tag = "settings_export_button",
                modifier = Modifier.fillMaxWidth(),
                onClick = { if (hasActiveSong) onOpenExportSheet() }
            )
        }

        // Persistent Library Status Card
        SettingsSectionCard(title = "PERSISTENT LIBRARY", icon = Icons.Filled.Folder, accent = StudioCyan) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LibraryStat("Folders", folderCount.toString(), StudioAmber)
                LibraryStat("MIDI Files", midiCount.toString(), StudioCyan)
                LibraryStat("SF2 Banks", sf2Count.toString(), StudioTextPrimary)
            }
            Text(
                text = "Folder permissions, SF2 groups, preset mappings, EQ/FX settings, and Reff markers are saved automatically across app restarts.",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextMuted
            )
            com.example.ui.components.Studio3dButton(
                label = "Rescan All Folders",
                active = true,
                accent = StudioCyan,
                icon = Icons.Filled.Refresh,
                showLed = false,
                height = 48.dp,
                tag = "settings_rescan_all_button",
                modifier = Modifier.fillMaxWidth(),
                onClick = onRescanAll
            )
        }

        // Footer About
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "MidiCraft Studio Workstation • Low-Light Edition",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextMuted
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .studioRackChassis(cornerRadius = 16.dp, borderAccent = accent.copy(alpha = 0.55f), elevation = 7.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(title, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = accent)
        }
        content()
    }
}

@Composable
private fun <T> OptionChipRow(
    options: List<Pair<T, String>>,
    selected: T,
    accent: Color,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            Studio3dButton(
                label = label,
                active = selected == value,
                accent = accent,
                showLed = true,
                height = 44.dp,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(value) }
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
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
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
            colors = SwitchDefaults.colors(
                checkedThumbColor = StudioObsidian,
                checkedTrackColor = StudioCyan
            )
        )
    }
}

@Composable
private fun LibraryStat(label: String, value: String, color: Color) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioCyanDim.copy(alpha = 0.22f))
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
    }
}
