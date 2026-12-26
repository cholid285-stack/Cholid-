package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Sf2DisabledPresetEntity
import com.example.data.Sf2GroupEntity
import com.example.data.Sf2GroupMemberEntity
import com.example.data.Sf2PresetMappingEntity
import com.example.data.SoundFontEntity
import com.example.ui.ActiveSf2UiInfo
import com.example.ui.components.BankProgramBadge
import com.example.ui.components.CreateOrRenameGroupDialog
import com.example.ui.components.Sf2BankEnableSheet
import com.example.ui.components.Sf2GroupMembersDialog
import com.example.ui.components.Sf2PresetMappingSheet
import com.example.ui.components.Studio3dButton
import com.example.ui.components.Studio3dHorizontalFader
import com.example.ui.components.StudioOledDisplay
import com.example.ui.components.formatBankProgram
import com.example.ui.components.formatBytes
import com.example.ui.components.studio3dPanel
import com.example.ui.components.studioRackChassis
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
import com.example.ui.theme.StudioVioletDim
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundFontScreen(
    soundFonts: List<SoundFontEntity>,
    activeStack: List<ActiveSf2UiInfo>,
    loadingSf2Uri: String?,
    onImportFiles: () -> Unit,
    onAddFolder: () -> Unit,
    onToggleSf2Active: (SoundFontEntity) -> Unit,
    onMoveSf2Up: (String) -> Unit,
    onMoveSf2Down: (String) -> Unit,
    onUpdateSf2Volume: (String, Float) -> Unit,
    onDeactivateAll: () -> Unit,
    onRemoveSf2: (SoundFontEntity) -> Unit,
    onAuditionPresetNoteOn: (Int, Int, Int, Int) -> Unit,
    onAuditionPresetNoteOff: (Int, Int) -> Unit,
    loadingSf2Status: String? = null,
    groups: List<Sf2GroupEntity> = emptyList(),
    groupMembers: List<Sf2GroupMemberEntity> = emptyList(),
    activeGroupId: Long = 0L,
    presetMappings: List<Sf2PresetMappingEntity> = emptyList(),
    onSelectGroup: (Long) -> Unit = {},
    onCreateGroup: (String, Boolean) -> Unit = { _, _ -> },
    onRenameGroup: (Long, String) -> Unit = { _, _ -> },
    onDeleteGroup: (Long) -> Unit = {},
    onSetGroupMembers: (Long, List<String>) -> Unit = { _, _ -> },
    onSavePresetMapping: (String, Int, Int, Int, Int) -> Unit = { _, _, _, _, _ -> },
    onDeletePresetMapping: (String, Int, Int) -> Unit = { _, _, _ -> },
    onClearAllMappings: (String) -> Unit = {},
    disabledPresets: List<Sf2DisabledPresetEntity> = emptyList(),
    onSetBankEnabled: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    onSetPresetEnabled: (String, Int, Int, Boolean) -> Unit = { _, _, _, _ -> },
    onEnableAllForSf2: (String) -> Unit = {},
    autoLevelEnabled: Boolean = true,
    weakBoostDb: Float = 6.0f,
    warmthEnabled: Boolean = true,
    onUpdateSf2Dynamics: (autoLevel: Boolean, weakBoostDb: Float, warmth: Boolean) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var inspectedSf2 by remember { mutableStateOf<ActiveSf2UiInfo?>(null) }
    var mappedSf2 by remember { mutableStateOf<ActiveSf2UiInfo?>(null) }
    var bankToggleSf2 by remember { mutableStateOf<ActiveSf2UiInfo?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var renameGroupTarget by remember { mutableStateOf<Sf2GroupEntity?>(null) }
    var manageMembersGroup by remember { mutableStateOf<Sf2GroupEntity?>(null) }

    val activeUriSet = remember(activeStack) { activeStack.map { it.uri }.toSet() }
    val mappingsBySf2 = remember(presetMappings) { presetMappings.groupBy { it.sf2Uri } }
    val disabledBySf2 = remember(disabledPresets) { disabledPresets.groupBy { it.sf2Uri } }
    val memberCountByGroup = remember(groupMembers) {
        groupMembers.groupingBy { it.groupId }.eachCount()
    }
    val activeGroup = remember(groups, activeGroupId) {
        groups.firstOrNull { it.id == activeGroupId } ?: groups.firstOrNull()
    }
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Physical Rack Header Readout + Load Buttons
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .studioRackChassis(
                        cornerRadius = 14.dp,
                        borderAccent = StudioCyan.copy(alpha = 0.55f),
                        elevation = 7.dp,
                        showScrews = true
                    )
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioOledDisplay(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 8.dp,
                    accentGlow = if (activeStack.isNotEmpty()) StudioEmerald else StudioAmber
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeStack.isNotEmpty()) {
                                    "SF2 RACK • ${activeStack.size} ACTIVE"
                                } else {
                                    "SF2 RACK • BUILT-IN SYNTH"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (activeStack.isNotEmpty()) StudioEmerald else StudioAmber
                            )
                            Text(
                                text = "${soundFonts.size} saved • ${activeStack.sumOf { it.presetCount }} active presets",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondary
                            )
                        }
                        Text(
                            text = if (autoLevelEnabled) "AGC +%.0fdB".format(weakBoostDb) else "AGC OFF",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (autoLevelEnabled) StudioCyan else StudioTextMuted
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Studio3dButton(
                        label = "Load .SF2",
                        active = true,
                        filledWhenActive = true,
                        accent = StudioAmber,
                        icon = Icons.Filled.Add,
                        showLed = false,
                        height = 46.dp,
                        tag = "sf2_import_button",
                        modifier = Modifier.weight(1f),
                        onClick = onImportFiles
                    )
                    Studio3dButton(
                        label = "Scan Folder",
                        active = true,
                        accent = StudioCyan,
                        icon = Icons.Filled.CreateNewFolder,
                        showLed = false,
                        height = 46.dp,
                        tag = "sf2_add_folder_button",
                        modifier = Modifier.weight(1f),
                        onClick = onAddFolder
                    )
                }
            }
        }

        // SF2 Auto-Level & Body/Warmth Quick Rack Module
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .studioRackChassis(
                        cornerRadius = 13.dp,
                        topColor = Color(0xFF212633),
                        midColor = Color(0xFF171C27),
                        bottomColor = Color(0xFF0E121A),
                        borderAccent = StudioAmber.copy(alpha = 0.52f),
                        elevation = 5.dp,
                        showScrews = true
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("sf2_dynamics_card"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Studio3dButton(
                        label = if (autoLevelEnabled) "Auto-Level ON" else "Auto-Level OFF",
                        active = autoLevelEnabled,
                        accent = StudioEmerald,
                        showLed = true,
                        height = 38.dp,
                        cornerRadius = 8.dp,
                        tag = "sf2_autolevel_toggle",
                        modifier = Modifier.weight(1f),
                        onClick = { onUpdateSf2Dynamics(!autoLevelEnabled, weakBoostDb, warmthEnabled) }
                    )
                    Studio3dButton(
                        label = if (warmthEnabled) "Warmth ON" else "Warmth OFF",
                        active = warmthEnabled,
                        accent = StudioAmber,
                        showLed = true,
                        height = 38.dp,
                        cornerRadius = 8.dp,
                        tag = "sf2_warmth_toggle",
                        modifier = Modifier.weight(1f),
                        onClick = { onUpdateSf2Dynamics(autoLevelEnabled, weakBoostDb, !warmthEnabled) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "BOOST",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = StudioAmber
                    )
                    Studio3dHorizontalFader(
                        value = weakBoostDb,
                        onValueChange = { onUpdateSf2Dynamics(autoLevelEnabled, it, warmthEnabled) },
                        valueRange = 0f..12f,
                        accent = StudioAmber,
                        enabled = autoLevelEnabled,
                        height = 38.dp,
                        trackThickness = 5.dp,
                        thumbWidth = 18.dp,
                        thumbHeight = 19.dp,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sf2_weak_boost_slider")
                    )
                    Text(
                        text = "+%.0f dB".format(weakBoostDb),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (autoLevelEnabled) StudioAmber else StudioTextMuted
                    )
                }
            }
        }

        // Loading progress banner for large 500MB+ SF2 mapping / caching
        if (!loadingSf2Status.isNullOrBlank()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .studio3dPanel(cornerRadius = 12.dp, borderAccent = StudioAmber, elevation = 4.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("sf2_loading_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = StudioAmber,
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = loadingSf2Status,
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // SF2 GROUPS SECTION (multi-SF2 profiles)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .studioRackChassis(
                        cornerRadius = 14.dp,
                        topColor = Color(0xFF212438),
                        midColor = Color(0xFF171A29),
                        bottomColor = Color(0xFF0E101B),
                        borderAccent = StudioViolet.copy(alpha = 0.6f),
                        elevation = 5.dp,
                        showScrews = true
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("sf2_groups_section"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.FolderSpecial, contentDescription = null, tint = StudioViolet, modifier = Modifier.size(16.dp))
                        Text(
                            text = "SF2 GROUPS (${groups.size})",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = StudioViolet
                        )
                    }
                    Studio3dButton(
                        label = "+ Group",
                        active = true,
                        accent = StudioAmber,
                        showLed = false,
                        height = 36.dp,
                        cornerRadius = 9.dp,
                        tag = "sf2_create_group_button",
                        onClick = { showCreateGroupDialog = true }
                    )
                }

                // Group switcher chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    groups.forEach { group ->
                        val isSelected = group.id == (activeGroup?.id ?: -1L)
                        val count = if (isSelected) activeStack.size else (memberCountByGroup[group.id] ?: 0)
                        Studio3dButton(
                            label = "${group.name} ($count)",
                            active = isSelected,
                            accent = StudioViolet,
                            showLed = true,
                            height = 38.dp,
                            cornerRadius = 9.dp,
                            tag = "sf2_group_chip_${group.id}",
                            onClick = { onSelectGroup(group.id) }
                        )
                    }
                }

                // Active group action controls
                if (activeGroup != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Studio3dButton(
                            label = "Manage SF2s",
                            active = false,
                            accent = StudioCyan,
                            icon = Icons.Filled.Layers,
                            showLed = false,
                            height = 36.dp,
                            cornerRadius = 9.dp,
                            tag = "sf2_group_manage_button",
                            modifier = Modifier.weight(1f),
                            onClick = { manageMembersGroup = activeGroup }
                        )
                        Studio3dButton(
                            label = "Rename",
                            active = false,
                            accent = StudioTextSecondary,
                            icon = Icons.Filled.Edit,
                            showLed = false,
                            height = 36.dp,
                            cornerRadius = 9.dp,
                            tag = "sf2_group_rename_button",
                            onClick = { renameGroupTarget = activeGroup }
                        )
                        if (groups.size > 1) {
                            IconButton(
                                onClick = { onDeleteGroup(activeGroup.id) },
                                modifier = Modifier.testTag("sf2_group_delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete group",
                                    tint = StudioCrimson,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // ACTIVE PRIORITY STACK SECTION
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .studioRackChassis(
                        cornerRadius = 16.dp,
                        topColor = if (activeStack.isNotEmpty()) Color(0xFF192B36) else Color(0xFF1F2533),
                        midColor = Color(0xFF121822),
                        bottomColor = Color(0xFF0A0E15),
                        borderAccent = if (activeStack.isNotEmpty()) StudioCyan.copy(alpha = 0.72f) else StudioBorder,
                        elevation = 7.dp,
                        showScrews = true
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Layers,
                            contentDescription = null,
                            tint = if (activeStack.isNotEmpty()) StudioCyan else StudioAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = if (activeStack.isNotEmpty()) "ACTIVE PRIORITY STACK (${activeStack.size})" else "BUILT-IN STUDIO SYNTH",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (activeStack.isNotEmpty()) StudioCyan else StudioAmber
                            )
                            Text(
                                text = if (activeStack.isNotEmpty()) {
                                    "Top SF2 plays first. Missing presets fall through below."
                                } else {
                                    "Toggle one or more .sf2 files below to stack them."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                        }
                    }
                    if (activeStack.isNotEmpty()) {
                        Studio3dButton(
                            label = "Clear",
                            active = false,
                            accent = StudioCrimson,
                            showLed = false,
                            height = 38.dp,
                            tag = "sf2_clear_stack_button",
                            onClick = onDeactivateAll
                        )
                    }
                }

                activeStack.forEachIndexed { idx, info ->
                    val isPrimary = idx == 0
                    val entity = soundFonts.firstOrNull { it.uri == info.uri }
                    val accent = if (isPrimary) StudioEmerald else StudioViolet
                    val ruleCount = mappingsBySf2[info.uri]?.size ?: 0
                    val offCount = disabledBySf2[info.uri]?.size ?: 0
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .studio3dPanel(
                                cornerRadius = 12.dp,
                                topColor = Color(0xFF171C27),
                                bottomColor = Color(0xFF0C0F16),
                                borderAccent = if (isPrimary) StudioEmerald else StudioViolet.copy(alpha = 0.7f),
                                elevation = 5.dp
                            )
                            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 6.dp)
                            .testTag("sf2_stack_item_$idx"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Rank Badge (#1 PRIMARY / #2 FALLBACK...)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isPrimary) StudioEmerald.copy(alpha = 0.2f) else StudioVioletDim)
                                    .border(1.dp, accent, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "#${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = accent
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = info.bankName.ifBlank { info.displayName },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isPrimary) StudioEmerald else StudioTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = (if (isPrimary) "PRIMARY • " else "FALLBACK • ") +
                                            "${info.presetCount} presets • ${formatBytes(info.totalSizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (info.isMemoryMapped || info.totalSizeBytes >= 64L * 1024L * 1024L) {
                                        Text(
                                            text = "STREAM",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = StudioCyan,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(StudioCyanDim)
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }

                            if (entity != null) {
                                IconButton(
                                    onClick = { onToggleSf2Active(entity) },
                                    modifier = Modifier.testTag("sf2_stack_remove_$idx")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Disable SF2",
                                        tint = StudioTextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // 3D Action row: Reorder Up/Down | Banks ON/OFF | Map | Presets
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onMoveSf2Up(info.uri) },
                                enabled = idx > 0,
                                modifier = Modifier.testTag("sf2_move_up_$idx")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ArrowUpward,
                                    contentDescription = "Move up priority",
                                    tint = if (idx > 0) StudioAmber else StudioTextMuted.copy(alpha = 0.35f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onMoveSf2Down(info.uri) },
                                enabled = idx < activeStack.lastIndex,
                                modifier = Modifier.testTag("sf2_move_down_$idx")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDownward,
                                    contentDescription = "Move down priority",
                                    tint = if (idx < activeStack.lastIndex) StudioCyan else StudioTextMuted.copy(alpha = 0.35f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Studio3dButton(
                                label = if (offCount > 0) "Banks ($offCount)" else "Banks",
                                active = offCount > 0,
                                accent = StudioEmerald,
                                showLed = offCount > 0,
                                height = 40.dp,
                                cornerRadius = 8.dp,
                                tag = "sf2_banks_toggle_$idx",
                                modifier = Modifier.weight(1.1f),
                                onClick = { bankToggleSf2 = info }
                            )
                            Studio3dButton(
                                label = if (ruleCount > 0) "Map ($ruleCount)" else "Map",
                                active = ruleCount > 0,
                                accent = StudioViolet,
                                showLed = ruleCount > 0,
                                height = 40.dp,
                                cornerRadius = 8.dp,
                                tag = "sf2_map_presets_$idx",
                                modifier = Modifier.weight(0.9f),
                                onClick = { mappedSf2 = info }
                            )
                            Studio3dButton(
                                label = "List",
                                active = false,
                                accent = StudioCyan,
                                showLed = false,
                                height = 40.dp,
                                cornerRadius = 8.dp,
                                tag = "sf2_inspect_$idx",
                                modifier = Modifier.weight(0.75f),
                                onClick = { inspectedSf2 = info }
                            )
                        }

                        // Per-SF2 3D Volume Balance Fader (0% .. 200%, tap % to reset 100%)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "SoundFont volume",
                                tint = accent.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp)
                            )
                            Studio3dHorizontalFader(
                                value = info.volume.coerceIn(0f, 2f),
                                onValueChange = { onUpdateSf2Volume(info.uri, it) },
                                valueRange = 0f..2f,
                                accent = accent,
                                height = 40.dp,
                                trackThickness = 6.dp,
                                thumbWidth = 18.dp,
                                thumbHeight = 20.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sf2_volume_slider_$idx")
                            )
                            val pct = (info.volume * 100f).toInt()
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onUpdateSf2Volume(info.uri, 1.0f) }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                                    .testTag("sf2_volume_label_$idx"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$pct%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (pct == 100) StudioTextSecondary else accent
                                )
                            }
                        }
                    }
                }
            }
        }

        // LIBRARY HEADER
        item {
            Text(
                text = "ALL SAVED SOUNDFONTS (${soundFonts.size})",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = StudioTextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (soundFonts.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.LibraryMusic, contentDescription = null, tint = StudioTextMuted, modifier = Modifier.size(38.dp))
                    Text("No custom SF2 banks saved", style = MaterialTheme.typography.titleMedium, color = StudioTextSecondary)
                    Text(
                        text = "Load multiple .sf2 files or scan a folder. You can enable several at once, organize groups, and remap presets.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted
                    )
                }
            }
        } else {
            items(soundFonts, key = { it.uri }) { font ->
                val isActive = font.uri in activeUriSet
                val isLoading = loadingSf2Uri == font.uri
                val rank = activeStack.indexOfFirst { it.uri == font.uri }
                val mapCount = mappingsBySf2[font.uri]?.size ?: 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .studio3dPanel(
                            cornerRadius = 13.dp,
                            topColor = if (isActive) Color(0xFF1F2B28) else Color(0xFF1D2330),
                            bottomColor = Color(0xFF10141C),
                            borderAccent = if (isActive) StudioEmerald.copy(alpha = 0.75f) else StudioBorder,
                            elevation = 4.dp
                        )
                        .clickable(enabled = !isLoading) { onToggleSf2Active(font) }
                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                        .testTag("sf2_item_card"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = StudioAmber,
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Switch(
                            checked = isActive,
                            onCheckedChange = { onToggleSf2Active(font) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = StudioObsidian,
                                checkedTrackColor = StudioEmerald
                            )
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (rank >= 0) {
                                Text(
                                    text = "#${rank + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (rank == 0) StudioEmerald else StudioViolet
                                )
                            }
                            Text(
                                text = font.bankName.ifBlank { font.displayName.substringBeforeLast('.') },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isActive) StudioTextPrimary else StudioTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "${font.displayName} • ${formatBytes(font.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (font.presetCount > 0 || font.sizeBytes >= 64L * 1024L * 1024L || mapCount > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (font.presetCount > 0) {
                                    Text(
                                        text = "${font.presetCount} presets • ${font.sampleCount} samples",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioCyan
                                    )
                                }
                                if (mapCount > 0) {
                                    Text(
                                        text = "$mapCount map",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = StudioViolet,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(StudioVioletDim)
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                                if (font.sizeBytes >= 64L * 1024L * 1024L) {
                                    Text(
                                        text = "STREAM",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = StudioAmber,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(StudioAmberDim)
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = { onRemoveSf2(font) }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove SoundFont", tint = StudioTextMuted)
                    }
                }
            }
        }
    }

    // Create Group Dialog
    if (showCreateGroupDialog) {
        CreateOrRenameGroupDialog(
            initialName = "",
            isRename = false,
            showCopyToggle = activeStack.isNotEmpty(),
            onConfirm = { name, copyCurrent ->
                onCreateGroup(name, copyCurrent)
                showCreateGroupDialog = false
            },
            onDismiss = { showCreateGroupDialog = false }
        )
    }

    // Rename Group Dialog
    val groupToRename = renameGroupTarget
    if (groupToRename != null) {
        CreateOrRenameGroupDialog(
            initialName = groupToRename.name,
            isRename = true,
            showCopyToggle = false,
            onConfirm = { newName, _ ->
                onRenameGroup(groupToRename.id, newName)
                renameGroupTarget = null
            },
            onDismiss = { renameGroupTarget = null }
        )
    }

    // Manage Multiple SF2 Members in Active Group Dialog
    val groupToManage = manageMembersGroup
    if (groupToManage != null) {
        val currentMemberUris = remember(groupToManage.id, groupMembers, activeStack, activeGroupId) {
            if (groupToManage.id == activeGroupId) activeStack.map { it.uri }
            else groupMembers
                .filter { it.groupId == groupToManage.id }
                .sortedBy { it.priorityOrder }
                .map { it.sf2Uri }
        }
        Sf2GroupMembersDialog(
            groupName = groupToManage.name,
            allSoundFonts = soundFonts,
            initialSelectedUris = currentMemberUris,
            onSave = { selected ->
                onSetGroupMembers(groupToManage.id, selected)
                manageMembersGroup = null
            },
            onDismiss = { manageMembersGroup = null }
        )
    }

    // Per-SF2 Preset Mapping Sheet
    val sf2ToMap = mappedSf2
    if (sf2ToMap != null) {
        Sf2PresetMappingSheet(
            sf2Info = sf2ToMap,
            mappings = mappingsBySf2[sf2ToMap.uri].orEmpty(),
            onSaveMapping = { sB, sP, tB, tP -> onSavePresetMapping(sf2ToMap.uri, sB, sP, tB, tP) },
            onDeleteMapping = { sB, sP -> onDeletePresetMapping(sf2ToMap.uri, sB, sP) },
            onClearAll = { onClearAllMappings(sf2ToMap.uri) },
            onAuditionOn = onAuditionPresetNoteOn,
            onAuditionOff = onAuditionPresetNoteOff,
            onDismiss = { mappedSf2 = null }
        )
    }

    // Per-SF2 Bank & Preset Enable/Disable Sheet
    val sf2ForBanks = bankToggleSf2
    if (sf2ForBanks != null) {
        Sf2BankEnableSheet(
            sf2Info = sf2ForBanks,
            disabledEntries = disabledBySf2[sf2ForBanks.uri].orEmpty(),
            onSetBankEnabled = { bank, enabled -> onSetBankEnabled(sf2ForBanks.uri, bank, enabled) },
            onSetPresetEnabled = { bank, prog, enabled -> onSetPresetEnabled(sf2ForBanks.uri, bank, prog, enabled) },
            onEnableAll = { onEnableAllForSf2(sf2ForBanks.uri) },
            onAuditionOn = onAuditionPresetNoteOn,
            onAuditionOff = onAuditionPresetNoteOff,
            onDismiss = { bankToggleSf2 = null }
        )
    }

    // Preset Inspector Modal Sheet (now showing Bank/Program badges + mapping targets)
    val sf2ToInspect = inspectedSf2
    if (sf2ToInspect != null) {
        var presetSearch by remember { mutableStateOf("") }
        val rulesForSf2 = remember(sf2ToInspect.uri, mappingsBySf2) {
            mappingsBySf2[sf2ToInspect.uri].orEmpty()
                .associateBy { it.sourceBank to it.sourceProgram }
        }
        val filteredPresets = remember(sf2ToInspect.presets, presetSearch) {
            if (presetSearch.isBlank()) sf2ToInspect.presets
            else sf2ToInspect.presets.filter {
                it.name.contains(presetSearch, ignoreCase = true) ||
                    formatBankProgram(it.bank, it.program).contains(presetSearch, ignoreCase = true) ||
                    "${it.bank}:${it.program}".contains(presetSearch)
            }
        }
        ModalBottomSheet(
            onDismissRequest = { inspectedSf2 = null },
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
                        Text(sf2ToInspect.bankName, style = MaterialTheme.typography.titleLarge, color = StudioTextPrimary)
                        Text(
                            text = "${sf2ToInspect.presets.size} presets • Priority #${sf2ToInspect.priorityOrder + 1}",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary
                        )
                    }
                    Studio3dButton(
                        label = "Map",
                        active = rulesForSf2.isNotEmpty(),
                        accent = StudioViolet,
                        icon = Icons.Filled.SwapHoriz,
                        showLed = false,
                        height = 42.dp,
                        onClick = {
                            inspectedSf2 = null
                            mappedSf2 = sf2ToInspect
                        }
                    )
                    IconButton(onClick = { inspectedSf2 = null }) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = StudioTextSecondary)
                    }
                }
                OutlinedTextField(
                    value = presetSearch,
                    onValueChange = { presetSearch = it },
                    placeholder = { Text("Search preset name or B000:P000…", color = StudioTextMuted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = StudioCyan,
                        unfocusedBorderColor = StudioBorder,
                        focusedContainerColor = StudioObsidian,
                        unfocusedContainerColor = StudioObsidian,
                        focusedTextColor = StudioTextPrimary,
                        unfocusedTextColor = StudioTextPrimary
                    )
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filteredPresets, key = { "${it.bank}_${it.program}_${it.name}" }) { preset ->
                        val mappedRule = rulesForSf2[preset.bank to preset.program]
                        val entriesForSf2 = disabledBySf2[sf2ToInspect.uri].orEmpty()
                        val bankOff = entriesForSf2.any { it.program == -1 && it.bank == preset.bank }
                        val presetOn = !bankOff && entriesForSf2.none { it.bank == preset.bank && it.program == preset.program }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .studio3dPanel(
                                    cornerRadius = 10.dp,
                                    borderAccent = when {
                                        !presetOn -> StudioBorder
                                        mappedRule != null -> StudioViolet
                                        else -> StudioCyan.copy(alpha = 0.45f)
                                    },
                                    elevation = 3.dp
                                )
                                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BankProgramBadge(preset.bank, preset.program, if (presetOn) StudioCyan else StudioTextMuted)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.name.ifBlank { "Preset ${preset.program}" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (presetOn) StudioTextPrimary else StudioTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = when {
                                            bankOff -> "Bank off"
                                            !presetOn -> "Disabled"
                                            else -> "${preset.zoneCount} zones"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioTextMuted
                                    )
                                    if (mappedRule != null) {
                                        Text(
                                            text = "→ ${formatBankProgram(mappedRule.targetBank, mappedRule.targetProgram)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = StudioViolet
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = {
                                    val ch = if (preset.bank == 128) 9 else 0
                                    val pitch = if (ch == 9) 36 else 60
                                    scope.launch {
                                        onAuditionPresetNoteOn(ch, pitch, preset.program, preset.bank)
                                        if (ch != 9) onAuditionPresetNoteOn(ch, 64, preset.program, preset.bank)
                                        delay(420)
                                        onAuditionPresetNoteOff(ch, pitch)
                                        if (ch != 9) onAuditionPresetNoteOff(ch, 64)
                                    }
                                }
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Audition preset", tint = StudioAmber)
                            }
                            Switch(
                                checked = presetOn,
                                enabled = !bankOff,
                                onCheckedChange = { onSetPresetEnabled(sf2ToInspect.uri, preset.bank, preset.program, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = StudioObsidian,
                                    checkedTrackColor = StudioEmerald
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
