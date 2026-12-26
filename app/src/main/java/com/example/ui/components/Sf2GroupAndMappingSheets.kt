package com.example.ui.components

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.GeneralMidiNames
import com.example.data.Sf2PresetMappingEntity
import com.example.data.SoundFontEntity
import com.example.ui.ActiveSf2UiInfo
import com.example.ui.theme.StudioAmber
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

fun formatBankProgram(bank: Int, program: Int): String =
    "B%03d:P%03d".format(bank.coerceIn(0, 16383), program.coerceIn(0, 127))

@Composable
fun BankProgramBadge(
    bank: Int,
    program: Int,
    accent: Color = StudioCyan,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = formatBankProgram(bank, program),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            ),
            color = accent,
            maxLines = 1
        )
    }
}

@Composable
fun CreateOrRenameGroupDialog(
    initialName: String,
    isRename: Boolean,
    showCopyToggle: Boolean,
    onConfirm: (name: String, copyCurrentStack: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var copyCurrent by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioDeck,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextSecondary,
        title = {
            Text(
                text = if (isRename) "Rename SF2 Group" else "New SF2 Group",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Group name", color = StudioTextSecondary) },
                    placeholder = { Text("e.g. Dangdut Live, Orchestra…", color = StudioTextMuted) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sf2_group_name_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = StudioAmber,
                        unfocusedBorderColor = StudioBorder,
                        focusedContainerColor = StudioObsidian,
                        unfocusedContainerColor = StudioObsidian,
                        focusedTextColor = StudioTextPrimary,
                        unfocusedTextColor = StudioTextPrimary
                    )
                )
                if (showCopyToggle && !isRename) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Copy active SF2 stack into group",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = copyCurrent,
                            onCheckedChange = { copyCurrent = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = StudioObsidian,
                                checkedTrackColor = StudioAmber
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Studio3dButton(
                label = if (isRename) "Save" else "Create",
                active = name.isNotBlank(),
                filledWhenActive = true,
                accent = StudioAmber,
                showLed = false,
                height = 48.dp,
                tag = "sf2_group_dialog_confirm",
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) {
                        onConfirm(trimmed, copyCurrent)
                    }
                }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StudioTextSecondary)
            }
        }
    )
}

@Composable
fun Sf2GroupMembersDialog(
    groupName: String,
    allSoundFonts: List<SoundFontEntity>,
    initialSelectedUris: List<String>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val orderedSelection = remember(initialSelectedUris) {
        mutableStateListOf<String>().apply { addAll(initialSelectedUris) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioDeck,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextSecondary,
        title = {
            Column {
                Text(
                    text = "Manage '$groupName'",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "Select one or more SF2s (${orderedSelection.size} selected)",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioCyan
                )
            }
        },
        text = {
            if (allSoundFonts.isEmpty()) {
                Text(
                    text = "No saved SF2 files yet. Import .sf2 files first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextMuted
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(allSoundFonts, key = { it.uri }) { font ->
                        val rankIdx = orderedSelection.indexOf(font.uri)
                        val checked = rankIdx >= 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .studio3dPanel(
                                    cornerRadius = 10.dp,
                                    topColor = if (checked) Color(0xFF1A2A33) else Color(0xFF1B212E),
                                    bottomColor = if (checked) Color(0xFF101920) else Color(0xFF10141C),
                                    borderAccent = if (checked) StudioCyan else StudioBorder,
                                    elevation = 3.dp
                                )
                                .clickable {
                                    if (checked) orderedSelection.remove(font.uri)
                                    else orderedSelection.add(font.uri)
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .testTag("sf2_group_member_option"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { want ->
                                    if (want && font.uri !in orderedSelection) orderedSelection.add(font.uri)
                                    else if (!want) orderedSelection.remove(font.uri)
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = StudioCyan,
                                    checkmarkColor = StudioObsidian,
                                    uncheckedColor = StudioTextMuted
                                )
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = font.bankName.ifBlank { font.displayName.substringBeforeLast('.') },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (checked) StudioTextPrimary else StudioTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${font.presetCount} presets • ${formatBytes(font.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextMuted
                                )
                            }
                            if (checked) {
                                Text(
                                    text = "#${rankIdx + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (rankIdx == 0) StudioEmerald else StudioViolet,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Studio3dButton(
                label = "Apply Group",
                active = true,
                filledWhenActive = true,
                accent = StudioCyan,
                showLed = false,
                height = 48.dp,
                tag = "sf2_group_members_save",
                onClick = { onSave(orderedSelection.toList()) }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StudioTextSecondary)
            }
        }
    )
}

private enum class SourcePickerMode(val label: String) {
    GM("GM 0–127"),
    DRUM("Drum B128"),
    SF2("SF2 Presets")
}

private data class PresetPickerEntry(
    val bank: Int,
    val program: Int,
    val name: String,
    val zoneCount: Int = 0
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sf2PresetMappingSheet(
    sf2Info: ActiveSf2UiInfo,
    mappings: List<Sf2PresetMappingEntity>,
    onSaveMapping: (sourceBank: Int, sourceProgram: Int, targetBank: Int, targetProgram: Int) -> Unit,
    onDeleteMapping: (sourceBank: Int, sourceProgram: Int) -> Unit,
    onClearAll: () -> Unit,
    onAuditionOn: (channel: Int, pitch: Int, program: Int, bank: Int) -> Unit,
    onAuditionOff: (channel: Int, pitch: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var sourceMode by remember { mutableStateOf(SourcePickerMode.GM) }
    var sourceBank by remember { mutableIntStateOf(0) }
    var sourceProgram by remember { mutableIntStateOf(0) }
    var sourceSearch by remember { mutableStateOf("") }

    val initialTarget = sf2Info.presets.firstOrNull()
    var targetBank by remember(sf2Info.uri) { mutableIntStateOf(initialTarget?.bank ?: 0) }
    var targetProgram by remember(sf2Info.uri) { mutableIntStateOf(initialTarget?.program ?: 0) }
    var targetSearch by remember { mutableStateOf("") }

    val sf2PresetEntries = remember(sf2Info.presets) {
        sf2Info.presets
            .sortedWith(compareBy({ it.bank }, { it.program }))
            .map { PresetPickerEntry(it.bank, it.program, it.name.ifBlank { "Preset ${it.program}" }, it.zoneCount) }
    }

    val sf2PresetNameLookup = remember(sf2PresetEntries) {
        sf2PresetEntries.associate { (it.bank to it.program) to it.name }
    }

    val gmEntries = remember {
        (0..127).map { p -> PresetPickerEntry(0, p, GeneralMidiNames.programName(p, false)) }
    }

    val drumEntries = remember {
        listOf(
            PresetPickerEntry(128, 0, "Standard Drum Kit"),
            PresetPickerEntry(128, 8, "Room Kit"),
            PresetPickerEntry(128, 16, "Power Kit"),
            PresetPickerEntry(128, 24, "Electronic Kit"),
            PresetPickerEntry(128, 25, "TR-808 Kit"),
            PresetPickerEntry(128, 32, "Jazz Kit"),
            PresetPickerEntry(128, 40, "Brush Kit"),
            PresetPickerEntry(128, 48, "Orchestra Kit")
        )
    }

    val sourceCandidates = remember(sourceMode, sourceSearch, gmEntries, drumEntries, sf2PresetEntries) {
        val base = when (sourceMode) {
            SourcePickerMode.GM -> gmEntries
            SourcePickerMode.DRUM -> drumEntries
            SourcePickerMode.SF2 -> sf2PresetEntries
        }
        if (sourceSearch.isBlank()) base
        else base.filter {
            it.name.contains(sourceSearch, ignoreCase = true) ||
                formatBankProgram(it.bank, it.program).contains(sourceSearch, ignoreCase = true) ||
                "${it.bank}:${it.program}".contains(sourceSearch)
        }
    }

    val targetCandidates = remember(targetSearch, sf2PresetEntries) {
        if (targetSearch.isBlank()) sf2PresetEntries
        else sf2PresetEntries.filter {
            it.name.contains(targetSearch, ignoreCase = true) ||
                formatBankProgram(it.bank, it.program).contains(targetSearch, ignoreCase = true) ||
                "${it.bank}:${it.program}".contains(targetSearch)
        }
    }

    fun resolveLabel(bank: Int, program: Int): String =
        sf2PresetNameLookup[bank to program]
            ?: if (bank == 128) "Drum Kit $program" else GeneralMidiNames.programName(program, false)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StudioDeck,
        contentColor = StudioTextPrimary
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .testTag("sf2_mapping_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = StudioViolet, modifier = Modifier.size(20.dp))
                            Text(
                                text = "Preset Mapping",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = StudioTextPrimary
                            )
                        }
                        Text(
                            text = "${sf2Info.bankName.ifBlank { sf2Info.displayName }} • ${mappings.size} active rules",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioCyan
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = StudioTextSecondary)
                    }
                }
            }

            // Existing Mapping Rules
            if (mappings.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ACTIVE MAPPINGS (${mappings.size})",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = StudioAmber
                        )
                        TextButton(onClick = onClearAll, modifier = Modifier.testTag("sf2_mapping_clear_all")) {
                            Text("Clear All", color = StudioCrimson, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                items(mappings, key = { "${it.sf2Uri}_${it.sourceBank}_${it.sourceProgram}" }) { rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .studio3dPanel(cornerRadius = 10.dp, borderAccent = StudioViolet, elevation = 3.dp)
                            .padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 8.dp)
                            .testTag("sf2_mapping_rule_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                BankProgramBadge(rule.sourceBank, rule.sourceProgram, StudioAmber)
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "mapped to",
                                    tint = StudioTextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                                BankProgramBadge(rule.targetBank, rule.targetProgram, StudioEmerald)
                            }
                            Text(
                                text = "${resolveLabel(rule.sourceBank, rule.sourceProgram)} → ${resolveLabel(rule.targetBank, rule.targetProgram)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onDeleteMapping(rule.sourceBank, rule.sourceProgram) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete mapping", tint = StudioCrimson, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Rule Builder Preview & Save Button
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .studio3dPanel(cornerRadius = 14.dp, borderAccent = StudioCyan, elevation = 5.dp)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "NEW / UPDATE RULE",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = StudioCyan
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("SOURCE (MIDI)", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
                            Spacer(Modifier.height(2.dp))
                            BankProgramBadge(sourceBank, sourceProgram, StudioAmber)
                            Text(
                                text = resolveLabel(sourceBank, sourceProgram),
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("TARGET (SF2)", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
                            Spacer(Modifier.height(2.dp))
                            BankProgramBadge(targetBank, targetProgram, StudioEmerald)
                            Text(
                                text = resolveLabel(targetBank, targetProgram),
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Studio3dButton(
                        label = "Save Mapping Rule",
                        active = true,
                        filledWhenActive = true,
                        accent = StudioAmber,
                        icon = Icons.Filled.Add,
                        showLed = false,
                        height = 48.dp,
                        tag = "sf2_mapping_save_button",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSaveMapping(sourceBank, sourceProgram, targetBank, targetProgram) }
                    )
                }
            }

            // Source Preset Picker
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "1. PICK SOURCE PRESET (MIDI REQUEST)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = StudioAmber
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SourcePickerMode.entries.forEach { mode ->
                            Studio3dButton(
                                label = mode.label,
                                active = sourceMode == mode,
                                accent = StudioAmber,
                                showLed = true,
                                height = 42.dp,
                                onClick = { sourceMode = mode }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = sourceSearch,
                        onValueChange = { sourceSearch = it },
                        placeholder = { Text("Search source name or B000:P000…", color = StudioTextMuted) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = StudioTextMuted) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = StudioAmber,
                            unfocusedBorderColor = StudioBorder,
                            focusedContainerColor = StudioObsidian,
                            unfocusedContainerColor = StudioObsidian,
                            focusedTextColor = StudioTextPrimary,
                            unfocusedTextColor = StudioTextPrimary
                        )
                    )
                }
            }

            items(sourceCandidates.take(40), key = { "src_${it.bank}_${it.program}_${it.name}" }) { entry ->
                val selected = entry.bank == sourceBank && entry.program == sourceProgram
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) StudioAmber.copy(alpha = 0.2f) else StudioStrip)
                        .border(1.dp, if (selected) StudioAmber else StudioBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            sourceBank = entry.bank
                            sourceProgram = entry.program
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BankProgramBadge(entry.bank, entry.program, if (selected) StudioAmber else StudioTextSecondary)
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) StudioAmber else StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Target Preset Picker (from this SF2)
            item {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "2. PICK TARGET PRESET (IN THIS SF2)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = StudioEmerald
                    )
                    OutlinedTextField(
                        value = targetSearch,
                        onValueChange = { targetSearch = it },
                        placeholder = { Text("Search target preset or B000:P000…", color = StudioTextMuted) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = StudioTextMuted) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = StudioEmerald,
                            unfocusedBorderColor = StudioBorder,
                            focusedContainerColor = StudioObsidian,
                            unfocusedContainerColor = StudioObsidian,
                            focusedTextColor = StudioTextPrimary,
                            unfocusedTextColor = StudioTextPrimary
                        )
                    )
                }
            }

            items(targetCandidates.take(60), key = { "tgt_${it.bank}_${it.program}_${it.name}" }) { entry ->
                val selected = entry.bank == targetBank && entry.program == targetProgram
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) StudioEmerald.copy(alpha = 0.2f) else StudioStrip)
                        .border(1.dp, if (selected) StudioEmerald else StudioBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            targetBank = entry.bank
                            targetProgram = entry.program
                        }
                        .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BankProgramBadge(entry.bank, entry.program, if (selected) StudioEmerald else StudioCyan)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.name,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) StudioEmerald else StudioTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (entry.zoneCount > 0) {
                            Text(
                                text = "${entry.zoneCount} zones",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextMuted
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            val ch = if (entry.bank == 128) 9 else 0
                            val pitch = if (ch == 9) 36 else 60
                            scope.launch {
                                onAuditionOn(ch, pitch, entry.program, entry.bank)
                                if (ch != 9) onAuditionOn(ch, 64, entry.program, entry.bank)
                                delay(380)
                                onAuditionOff(ch, pitch)
                                if (ch != 9) onAuditionOff(ch, 64)
                            }
                        }
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Audition target", tint = StudioAmber, modifier = Modifier.size(18.dp))
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
