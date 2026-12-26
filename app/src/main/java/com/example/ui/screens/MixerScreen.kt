package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.ChannelFxSettings
import com.example.audio.ChorusSettings
import com.example.audio.EqSettings
import com.example.audio.GeneralMidiNames
import com.example.audio.MixerChannelState
import com.example.audio.PlaybackTelemetry
import com.example.audio.ReverbSettings
import com.example.ui.ResolvedPresetOption
import com.example.ui.components.EqAndFxRackContent
import com.example.ui.components.EqTargetSelectorStrip
import com.example.ui.components.Studio3dButton
import com.example.ui.components.Studio3dHorizontalFader
import com.example.ui.components.studio3dPanel
import com.example.ui.theme.MidiChannelColors
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioAmberDim
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCrimson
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class PresetFilter(val label: String) {
    ALL("All"),
    SF2("SF2 Stack"),
    GM("GM Bank")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixerScreen(
    channels: List<MixerChannelState>,
    telemetry: PlaybackTelemetry,
    eqSettings: EqSettings,
    reverbSettings: ReverbSettings,
    chorusSettings: ChorusSettings,
    masterGain: Float,
    getPresetOptions: (Int) -> List<ResolvedPresetOption>,
    onSelectChannelPreset: (Int, Int, Int) -> Unit,
    onResetChannelPreset: (Int) -> Unit,
    onAuditionPresetNoteOn: (Int, Int, Int, Int) -> Unit,
    onAuditionPresetNoteOff: (Int, Int) -> Unit,
    onVolumeChange: (Int, Float) -> Unit,
    onPanChange: (Int, Float) -> Unit,
    onToggleMute: (Int) -> Unit,
    onToggleSolo: (Int) -> Unit,
    onResetMixer: () -> Unit,
    onMasterGainChange: (Float) -> Unit,
    onToggleEq: (Boolean) -> Unit,
    onSelectPreset: (String) -> Unit,
    onUpdateBand: (Int, Float) -> Unit,
    onUpdateReverb: (ReverbSettings) -> Unit,
    onUpdateChorus: (ChorusSettings) -> Unit,
    channelFxList: List<ChannelFxSettings> = List(16) { ChannelFxSettings() },
    selectedEqTarget: Int = -1,
    onSelectEqTarget: (Int) -> Unit = {},
    onToggleTargetEq: (Int, Boolean) -> Unit = { _, enabled -> onToggleEq(enabled) },
    onSelectTargetPreset: (Int, String) -> Unit = { _, id -> onSelectPreset(id) },
    onUpdateTargetBand: (Int, Int, Float) -> Unit = { _, idx, db -> onUpdateBand(idx, db) },
    onUpdateTargetReverb: (Int, ReverbSettings) -> Unit = { _, rev -> onUpdateReverb(rev) },
    onUpdateTargetChorus: (Int, ChorusSettings) -> Unit = { _, ch -> onUpdateChorus(ch) },
    onResetTargetFx: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showEqTab by remember { mutableStateOf(false) }
    var activeOnly by remember { mutableStateOf(false) }
    var presetPickerChannel by remember { mutableStateOf<Int?>(null) }

    val displayedChannels = remember(channels, activeOnly) {
        val ordered = channels.sortedBy { it.channel }
        if (!activeOnly) ordered
        else ordered.filter { it.noteCount > 0 }.ifEmpty { ordered }
    }
    val anySolo = remember(channels) { channels.any { it.solo } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header + Mode Toggle (Mixer | EQ & FX)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .studio3dPanel(
                        cornerRadius = 12.dp,
                        topColor = Color(0xFF141923),
                        bottomColor = Color(0xFF0C0F16),
                        borderAccent = Color(0xFF2B364C),
                        elevation = 4.dp
                    )
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                ModeSegmentButton("MIXER", !showEqTab, StudioAmber, "mixer_mode_channels") { showEqTab = false }
                ModeSegmentButton("EQ & FX", showEqTab, StudioCyan, "mixer_mode_eq") { showEqTab = true }
            }

            if (!showEqTab) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Studio3dButton(
                        label = if (activeOnly) "Active (${displayedChannels.size})" else "All 16",
                        active = activeOnly,
                        accent = StudioAmber,
                        showLed = true,
                        height = 40.dp,
                        onClick = { activeOnly = !activeOnly }
                    )
                    IconButton(onClick = onResetMixer, modifier = Modifier.testTag("mixer_reset_button")) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Reset mixer", tint = StudioTextSecondary)
                    }
                }
            }
        }

        if (showEqTab) {
            val isMasterTarget = selectedEqTarget < 0
            val chFx = if (!isMasterTarget) channelFxList.getOrNull(selectedEqTarget) else null
            val activeEq = chFx?.eq ?: eqSettings
            val activeRev = chFx?.reverb ?: reverbSettings
            val activeCho = chFx?.chorus ?: chorusSettings
            val masterHasFx = eqSettings.enabled ||
                (reverbSettings.enabled && reverbSettings.mix > 0.005f) ||
                (chorusSettings.enabled && chorusSettings.mix > 0.005f)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EqTargetSelectorStrip(
                    selectedTarget = selectedEqTarget,
                    masterHasActiveFx = masterHasFx,
                    channels = channels,
                    channelFxList = channelFxList,
                    onSelectTarget = onSelectEqTarget,
                    onResetTarget = { onResetTargetFx(selectedEqTarget) }
                )
                EqAndFxRackContent(
                    eqSettings = activeEq,
                    reverbSettings = activeRev,
                    chorusSettings = activeCho,
                    onToggleEq = { onToggleTargetEq(selectedEqTarget, it) },
                    onSelectPreset = { onSelectTargetPreset(selectedEqTarget, it) },
                    onUpdateBand = { idx, db -> onUpdateTargetBand(selectedEqTarget, idx, db) },
                    onUpdateReverb = { onUpdateTargetReverb(selectedEqTarget, it) },
                    onUpdateChorus = { onUpdateTargetChorus(selectedEqTarget, it) }
                )
            }
        } else {
            // Vertical 1..16 Channel Strip List with full readable Preset Names
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("mixer_vertical_list"),
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(displayedChannels, key = { it.channel }) { chState ->
                    val peak = telemetry.channelPeaks.getOrElse(chState.channel) { 0f }
                    val audible = if (anySolo) chState.solo else !chState.muted
                    val hasChannelFx = channelFxList.getOrNull(chState.channel)?.hasActiveProcessing == true
                    MixerChannelRow(
                        state = chState,
                        peakLevel = if (audible) peak else 0f,
                        hasActiveFx = hasChannelFx,
                        onOpenPresetPicker = { presetPickerChannel = chState.channel },
                        onOpenChannelEq = {
                            onSelectEqTarget(chState.channel)
                            showEqTab = true
                        },
                        onVolumeChange = { onVolumeChange(chState.channel, it) },
                        onPanChange = { onPanChange(chState.channel, it) },
                        onToggleMute = { onToggleMute(chState.channel) },
                        onToggleSolo = { onToggleSolo(chState.channel) }
                    )
                }
            }

            // 3D Master Output Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .studio3dPanel(cornerRadius = 14.dp, borderAccent = StudioAmber.copy(alpha = 0.5f), elevation = 7.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.width(64.dp)) {
                    Text("MASTER", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = StudioAmber)
                    Text(
                        text = "${(masterGain * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = StudioTextPrimary
                    )
                }
                Studio3dHorizontalFader(
                    value = masterGain,
                    onValueChange = onMasterGainChange,
                    valueRange = 0f..1.5f,
                    accent = StudioAmber,
                    height = 44.dp,
                    modifier = Modifier.weight(1f).testTag("mixer_master_slider")
                )
            }
        }
    }

    // Channel Preset Selector Modal Sheet
    val targetChannel = presetPickerChannel
    if (targetChannel != null) {
        val chState = channels.firstOrNull { it.channel == targetChannel }
        if (chState != null) {
            ChannelPresetPickerSheet(
                channelState = chState,
                options = remember(targetChannel) { getPresetOptions(targetChannel) },
                onSelect = { opt ->
                    onSelectChannelPreset(targetChannel, opt.bank, opt.program)
                    presetPickerChannel = null
                },
                onResetDefault = {
                    onResetChannelPreset(targetChannel)
                    presetPickerChannel = null
                },
                onAuditionOn = { bank, prog, pitch -> onAuditionPresetNoteOn(targetChannel, pitch, prog, bank) },
                onAuditionOff = { pitch -> onAuditionPresetNoteOff(targetChannel, pitch) },
                onDismiss = { presetPickerChannel = null }
            )
        }
    }
}

@Composable
private fun ModeSegmentButton(
    label: String,
    selected: Boolean,
    accent: Color,
    tag: String,
    onClick: () -> Unit
) {
    Studio3dButton(
        label = label,
        active = selected,
        accent = accent,
        showLed = true,
        height = 40.dp,
        cornerRadius = 9.dp,
        tag = tag,
        onClick = onClick
    )
}

@Composable
private fun MixerChannelRow(
    state: MixerChannelState,
    peakLevel: Float,
    hasActiveFx: Boolean,
    onOpenPresetPicker: () -> Unit,
    onOpenChannelEq: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onPanChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit
) {
    val chColor = MidiChannelColors[state.channel % MidiChannelColors.size]
    val animPeak by animateFloatAsState(
        targetValue = peakLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 60),
        label = "chVu${state.channel}"
    )
    val readablePreset = remember(state.presetName, state.program, state.isDrum) {
        state.presetName.ifBlank { GeneralMidiNames.programName(state.program, state.isDrum) }
    }
    val panText = when {
        state.pan < -0.08f -> "L${(-state.pan * 100).roundToInt()}"
        state.pan > 0.08f -> "R${(state.pan * 100).roundToInt()}"
        else -> "C"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .studio3dPanel(
                cornerRadius = 13.dp,
                topColor = Color(0xFF1E2534),
                bottomColor = Color(0xFF10141D),
                borderAccent = when {
                    state.solo -> StudioAmber
                    state.muted -> StudioCrimson.copy(alpha = 0.6f)
                    hasActiveFx -> StudioCyan.copy(alpha = 0.75f)
                    else -> Color(0xFF33415A)
                },
                elevation = 5.dp
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("mixer_channel_row_${state.channel}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Live Horizontal Segmented VU Meter bar across top of the strip
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
        ) {
            val segs = 24
            val gap = 2.dp.toPx()
            val segW = (size.width - gap * (segs - 1)) / segs
            val lit = (animPeak * segs).toInt().coerceIn(0, segs)
            for (i in 0 until segs) {
                val x = i * (segW + gap)
                val isLit = i < lit
                val c = when {
                    !isLit -> Color(0xFF1A212E)
                    i >= 20 -> StudioCrimson
                    i >= 15 -> StudioAmber
                    else -> StudioEmerald
                }
                drawRoundRect(
                    color = c,
                    topLeft = Offset(x, 0f),
                    size = Size(segW, size.height),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
            }
        }

        // Row 1: Channel Badge + Full Readable Preset Name (tappable to change preset) + Volume %
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenPresetPicker)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (state.muted) StudioObsidian else chColor.copy(alpha = 0.18f))
                    .border(
                        1.dp,
                        if (state.muted) StudioBorder else chColor.copy(alpha = 0.75f),
                        RoundedCornerShape(8.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "CH ${state.channel + 1}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (state.muted) StudioTextMuted else chColor,
                    maxLines = 1
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (state.programLocked) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "Locked preset",
                            tint = StudioCyan,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = readablePreset,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (state.muted) StudioTextMuted else StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("mixer_preset_name_${state.channel}")
                    )
                }
                val sourceMeta = buildString {
                    append("B${state.bank}:P${state.program}")
                    if (state.presetSource.isNotBlank()) {
                        append(" • ")
                        append(state.presetSource)
                    }
                    if (state.isDrum) append(" • DRUM")
                }
                Text(
                    text = sourceMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.programLocked) StudioCyan else StudioTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = "${(state.volume * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (state.muted) StudioTextMuted else chColor,
                modifier = Modifier.padding(end = 2.dp)
            )
        }

        // Row 2: Volume Fader (left) + Pan Slider (right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.weight(0.64f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "VOL",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextMuted
                )
                Studio3dHorizontalFader(
                    value = state.volume,
                    onValueChange = onVolumeChange,
                    valueRange = 0f..1.25f,
                    accent = if (state.muted) StudioTextMuted else chColor,
                    height = 40.dp,
                    trackThickness = 6.dp,
                    thumbWidth = 18.dp,
                    thumbHeight = 22.dp,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mixer_vol_${state.channel}")
                )
            }
            Row(
                modifier = Modifier.weight(0.36f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = panText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = StudioCyan,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .width(34.dp)
                        .clickable { onPanChange(0f) },
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
                Studio3dHorizontalFader(
                    value = state.pan,
                    onValueChange = onPanChange,
                    valueRange = -1f..1f,
                    accent = StudioCyan,
                    centerDetent = true,
                    height = 40.dp,
                    trackThickness = 6.dp,
                    thumbWidth = 16.dp,
                    thumbHeight = 20.dp,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mixer_pan_${state.channel}")
                )
            }
        }

        // Row 3: Compact, full-48dp-tall abbreviated action buttons: P, EQ, M, S
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StripLetterButton(
                label = "P",
                active = state.programLocked,
                activeBg = StudioCyanDim,
                activeBorder = StudioCyan,
                activeText = StudioCyan,
                inactiveText = StudioTextPrimary,
                tag = "mixer_preset_${state.channel}",
                onClick = onOpenPresetPicker,
                modifier = Modifier.weight(1f)
            )
            StripLetterButton(
                label = "EQ",
                active = hasActiveFx,
                activeBg = StudioViolet.copy(alpha = 0.28f),
                activeBorder = StudioViolet,
                activeText = StudioViolet,
                inactiveText = StudioCyan,
                tag = "mixer_eq_${state.channel}",
                onClick = onOpenChannelEq,
                modifier = Modifier.weight(1f)
            )
            StripLetterButton(
                label = "M",
                active = state.muted,
                activeBg = StudioCrimson,
                activeBorder = StudioCrimson,
                activeText = StudioTextPrimary,
                inactiveText = StudioCrimson,
                tag = "mixer_mute_${state.channel}",
                onClick = onToggleMute,
                modifier = Modifier.weight(1f)
            )
            StripLetterButton(
                label = "S",
                active = state.solo,
                activeBg = StudioAmber,
                activeBorder = StudioAmber,
                activeText = StudioObsidian,
                inactiveText = StudioAmber,
                tag = "mixer_solo_${state.channel}",
                onClick = onToggleSolo,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StripLetterButton(
    label: String,
    active: Boolean,
    activeBg: Color,
    activeBorder: Color,
    activeText: Color,
    inactiveText: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Studio3dButton(
        label = label,
        active = active,
        accent = activeBorder,
        activeTextColor = activeText,
        inactiveTextColor = inactiveText,
        filledWhenActive = (activeBg == activeBorder),
        showLed = true,
        height = 48.dp,
        cornerRadius = 9.dp,
        tag = tag,
        modifier = modifier,
        onClick = onClick
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChannelPresetPickerSheet(
    channelState: MixerChannelState,
    options: List<ResolvedPresetOption>,
    onSelect: (ResolvedPresetOption) -> Unit,
    onResetDefault: () -> Unit,
    onAuditionOn: (Int, Int, Int) -> Unit,
    onAuditionOff: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(PresetFilter.ALL) }
    val scope = rememberCoroutineScope()

    val filtered = remember(options, search, filter) {
        options.filter { opt ->
            val matchFilter = when (filter) {
                PresetFilter.ALL -> true
                PresetFilter.SF2 -> opt.sourceRank > 0
                PresetFilter.GM -> opt.sourceRank == 0
            }
            val matchSearch = search.isBlank() ||
                opt.name.contains(search, ignoreCase = true) ||
                opt.sourceLabel.contains(search, ignoreCase = true) ||
                "${opt.bank}:${opt.program}".contains(search)
            matchFilter && matchSearch
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StudioDeck,
        contentColor = StudioTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CH ${channelState.channel + 1} Preset Selector",
                        style = MaterialTheme.typography.titleLarge,
                        color = StudioTextPrimary
                    )
                    Text(
                        text = "Current: ${channelState.presetName} (${channelState.presetSource})",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioCyan
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = StudioTextSecondary)
                }
            }

            if (channelState.programLocked) {
                OutlinedButton(
                    onClick = onResetDefault,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset to MIDI Track Default")
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search preset, SF2, or bank:prog…", color = StudioTextMuted) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = StudioTextMuted) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("preset_picker_search"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = StudioCyan,
                    unfocusedBorderColor = StudioBorder,
                    focusedContainerColor = StudioObsidian,
                    unfocusedContainerColor = StudioObsidian
                )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PresetFilter.entries.forEach { f ->
                    val sel = filter == f
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) StudioCyanDim else StudioStrip)
                            .border(1.dp, if (sel) StudioCyan else StudioBorder, RoundedCornerShape(8.dp))
                            .clickable { filter = f }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = f.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (sel) StudioCyan else StudioTextSecondary
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(
                    filtered,
                    key = { "${it.sourceRank}_${it.sourceLabel}_${it.bank}_${it.program}_${it.name}" }
                ) { opt ->
                    val isCurrent = opt.bank == channelState.bank &&
                        opt.program == channelState.program &&
                        !opt.isShadowed
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) StudioAmberDim.copy(alpha = 0.55f) else StudioStrip)
                            .border(
                                width = if (isCurrent) 1.5.dp else 1.dp,
                                color = if (isCurrent) StudioAmber else StudioBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelect(opt) }
                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                            .testTag("preset_option_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = opt.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isCurrent) StudioAmber else if (opt.isShadowed) StudioTextMuted else StudioTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "B${opt.bank}:P${opt.program}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextSecondary
                                )
                                Text(
                                    text = opt.sourceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        opt.sourceRank == 1 -> StudioEmerald
                                        opt.sourceRank > 1 -> StudioViolet
                                        else -> StudioCyan
                                    }
                                )
                                if (opt.isShadowed) {
                                    Text(
                                        text = "(fallback)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioTextMuted
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                val pitch = if (channelState.isDrum || opt.bank == 128) 36 else 60
                                scope.launch {
                                    onAuditionOn(opt.bank, opt.program, pitch)
                                    if (pitch == 60) onAuditionOn(opt.bank, opt.program, 64)
                                    delay(380)
                                    onAuditionOff(pitch)
                                    if (pitch == 60) onAuditionOff(64)
                                }
                            }
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Audition preset", tint = StudioAmber)
                        }
                    }
                }
            }
        }
    }
}
