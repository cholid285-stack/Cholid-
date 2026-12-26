package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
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
import com.example.ui.ActiveSf2UiInfo
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Modal sheet letting the user enable/disable entire SF2 Banks or individual Presets.
 * Disabled entries are skipped cleanly during MIDI routing so lower-priority SF2s or GM synth take over.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sf2BankEnableSheet(
    sf2Info: ActiveSf2UiInfo,
    disabledEntries: List<Sf2DisabledPresetEntity>,
    onSetBankEnabled: (bank: Int, enabled: Boolean) -> Unit,
    onSetPresetEnabled: (bank: Int, program: Int, enabled: Boolean) -> Unit,
    onEnableAll: () -> Unit,
    onAuditionOn: (channel: Int, pitch: Int, program: Int, bank: Int) -> Unit,
    onAuditionOff: (channel: Int, pitch: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    // -1 = All Banks
    var selectedBank by remember { mutableIntStateOf(-1) }

    val disabledBanks = remember(disabledEntries) {
        disabledEntries.filter { it.program == -1 }.map { it.bank }.toSet()
    }
    val disabledPresets = remember(disabledEntries) {
        disabledEntries.filter { it.program >= 0 }.map { it.bank to it.program }.toSet()
    }

    val groupedByBank = remember(sf2Info.presets) {
        sf2Info.presets
            .sortedWith(compareBy({ it.bank }, { it.program }))
            .groupBy { it.bank }
            .toSortedMap()
    }

    val filteredPresets = remember(sf2Info.presets, selectedBank, search) {
        sf2Info.presets
            .filter { p ->
                val matchBank = selectedBank < 0 || p.bank == selectedBank
                val matchSearch = search.isBlank() ||
                    p.name.contains(search, ignoreCase = true) ||
                    formatBankProgram(p.bank, p.program).contains(search, ignoreCase = true) ||
                    "${p.bank}:${p.program}".contains(search)
                matchBank && matchSearch
            }
            .sortedWith(compareBy({ it.bank }, { it.program }))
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
                .padding(bottom = 24.dp)
                .testTag("sf2_bank_enable_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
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
                    Icon(Icons.Filled.LibraryMusic, contentDescription = null, tint = StudioEmerald, modifier = Modifier.size(20.dp))
                    Column {
                        Text(
                            text = "Bank & Preset Selector",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = StudioTextPrimary
                        )
                        Text(
                            text = "${sf2Info.bankName.ifBlank { sf2Info.displayName }} • ${groupedByBank.size} banks",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (disabledBanks.isNotEmpty() || disabledPresets.isNotEmpty()) {
                    TextButton(
                        onClick = onEnableAll,
                        modifier = Modifier.testTag("sf2_enable_all_button")
                    ) {
                        Text("Enable All", color = StudioAmber, style = MaterialTheme.typography.labelSmall)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = StudioTextSecondary)
                }
            }

            // Whole-bank quick toggle strip
            Text(
                text = "BANKS (MATIKAN / AKTIFKAN PER BANK)",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = StudioAmber
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((groupedByBank.size.coerceAtMost(3) * 58).dp.coerceAtLeast(56.dp)),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(groupedByBank.entries.toList(), key = { "bank_${it.key}" }) { (bank, list) ->
                    val bankEnabled = bank !in disabledBanks
                    val activeCount = if (bankEnabled) list.count { (bank to it.program) !in disabledPresets } else 0
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .studio3dPanel(
                                cornerRadius = 10.dp,
                                topColor = if (bankEnabled) Color(0xFF172722) else Color(0xFF181A20),
                                bottomColor = Color(0xFF0E1218),
                                borderAccent = if (bankEnabled) StudioEmerald.copy(alpha = 0.65f) else StudioBorder,
                                elevation = 3.dp
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "B%03d".format(bank),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (bankEnabled) StudioEmerald else StudioTextMuted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (bankEnabled) StudioEmerald.copy(alpha = 0.16f) else StudioObsidian)
                                .border(1.dp, if (bankEnabled) StudioEmerald.copy(alpha = 0.5f) else StudioBorder, RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (bank == 128) "Drum / Percussion Bank" else "Bank $bank",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (bankEnabled) StudioTextPrimary else StudioTextMuted
                            )
                            Text(
                                text = "$activeCount / ${list.size} presets active",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (bankEnabled) StudioTextSecondary else StudioTextMuted
                            )
                        }
                        Switch(
                            checked = bankEnabled,
                            onCheckedChange = { onSetBankEnabled(bank, it) },
                            modifier = Modifier.testTag("sf2_bank_toggle_$bank"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = StudioObsidian,
                                checkedTrackColor = StudioEmerald
                            )
                        )
                    }
                }
            }

            // Filter by Bank chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Studio3dButton(
                    label = "All (${sf2Info.presets.size})",
                    active = selectedBank < 0,
                    accent = StudioCyan,
                    showLed = true,
                    height = 38.dp,
                    cornerRadius = 9.dp,
                    onClick = { selectedBank = -1 }
                )
                groupedByBank.keys.forEach { bank ->
                    Studio3dButton(
                        label = "B%03d".format(bank),
                        active = selectedBank == bank,
                        accent = if (bank in disabledBanks) StudioTextMuted else StudioAmber,
                        showLed = true,
                        height = 38.dp,
                        cornerRadius = 9.dp,
                        onClick = { selectedBank = bank }
                    )
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search preset name or B000:P000…", color = StudioTextMuted) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = StudioTextMuted) },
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

            // Individual Preset ON/OFF toggles
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filteredPresets, key = { "p_${it.bank}_${it.program}_${it.name}" }) { preset ->
                    val bankDisabled = preset.bank in disabledBanks
                    val presetEnabled = !bankDisabled && ((preset.bank to preset.program) !in disabledPresets)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .studio3dPanel(
                                cornerRadius = 10.dp,
                                topColor = if (presetEnabled) Color(0xFF1A2230) else Color(0xFF14171D),
                                bottomColor = Color(0xFF0E1117),
                                borderAccent = if (presetEnabled) StudioCyan.copy(alpha = 0.45f) else StudioBorder,
                                elevation = 2.dp
                            )
                            .padding(start = 8.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BankProgramBadge(
                            preset.bank,
                            preset.program,
                            accent = if (presetEnabled) StudioCyan else StudioTextMuted
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.name.ifBlank { "Preset ${preset.program}" },
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (presetEnabled) StudioTextPrimary else StudioTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    bankDisabled -> "Bank B%03d off".format(preset.bank)
                                    !presetEnabled -> "Disabled (fallback)"
                                    else -> "${preset.zoneCount} zones"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (presetEnabled) StudioTextSecondary else StudioTextMuted
                            )
                        }
                        IconButton(
                            onClick = {
                                val ch = if (preset.bank == 128) 9 else 0
                                val pitch = if (ch == 9) 36 else 60
                                scope.launch {
                                    onAuditionOn(ch, pitch, preset.program, preset.bank)
                                    if (ch != 9) onAuditionOn(ch, 64, preset.program, preset.bank)
                                    delay(360)
                                    onAuditionOff(ch, pitch)
                                    if (ch != 9) onAuditionOff(ch, 64)
                                }
                            }
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Audition", tint = StudioAmber, modifier = Modifier.size(18.dp))
                        }
                        Switch(
                            checked = presetEnabled,
                            enabled = !bankDisabled,
                            onCheckedChange = { onSetPresetEnabled(preset.bank, preset.program, it) },
                            modifier = Modifier.testTag("sf2_preset_toggle_${preset.bank}_${preset.program}"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = StudioObsidian,
                                checkedTrackColor = StudioCyan
                            )
                        )
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}
