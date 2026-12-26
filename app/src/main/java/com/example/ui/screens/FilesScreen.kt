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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.IndexedFolderEntity
import com.example.data.MidiFileEntity
import com.example.ui.components.Studio3dButton
import com.example.ui.components.formatBytes
import com.example.ui.components.formatTimeSec
import com.example.ui.components.studio3dPanel
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioAmberDim
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioStrip
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

private const val FOLDER_FILTER_DEMO = "__DEMO__"
private const val FOLDER_FILTER_IMPORTED = "__IMPORTED__"

private enum class FileFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    USER("My Folders"),
    DEMOS("Demos")
}

private data class MidiFolderSection(
    val key: String,
    val title: String,
    val isDemo: Boolean,
    val tracks: List<MidiFileEntity>
)

@Composable
fun FilesScreen(
    folders: List<IndexedFolderEntity>,
    midiFiles: List<MidiFileEntity>,
    currentSongUri: String?,
    isPlaying: Boolean,
    isScanning: Boolean,
    onAddFolder: () -> Unit,
    onImportFiles: () -> Unit,
    onPlaySong: (MidiFileEntity) -> Unit,
    onToggleFavorite: (MidiFileEntity) -> Unit,
    onRemoveMidi: (MidiFileEntity) -> Unit,
    onRescanFolder: (IndexedFolderEntity) -> Unit,
    onRemoveFolder: (IndexedFolderEntity) -> Unit,
    selectedFolderUri: String? = null,
    onSelectFolder: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(FileFilter.ALL) }

    val folderNameMap = remember(folders) {
        folders.associate { it.treeUri to it.displayName }
    }
    val hasImportedLoose = remember(midiFiles) {
        midiFiles.any { !it.isBundledDemo && it.folderUri == null }
    }
    val hasDemos = remember(midiFiles) {
        midiFiles.any { it.isBundledDemo }
    }

    val filtered = remember(midiFiles, query, filter, selectedFolderUri) {
        midiFiles.filter { item ->
            val matchFilter = when (filter) {
                FileFilter.ALL -> true
                FileFilter.FAVORITES -> item.isFavorite
                FileFilter.USER -> !item.isBundledDemo
                FileFilter.DEMOS -> item.isBundledDemo
            }
            val matchFolder = when (selectedFolderUri) {
                null -> true
                FOLDER_FILTER_DEMO -> item.isBundledDemo
                FOLDER_FILTER_IMPORTED -> !item.isBundledDemo && item.folderUri == null
                else -> item.folderUri == selectedFolderUri
            }
            val matchQuery = query.isBlank() ||
                item.displayName.contains(query, ignoreCase = true) ||
                item.relativePath.contains(query, ignoreCase = true)
            matchFilter && matchFolder && matchQuery
        }
    }

    val groupedSections = remember(filtered, folderNameMap) {
        val buckets = LinkedHashMap<String, MidiFolderSection>()
        for (item in filtered) {
            val (key, title, isDemo) = when {
                item.isBundledDemo -> Triple(FOLDER_FILTER_DEMO, "Built-in Studio Demos", true)
                item.folderUri != null -> Triple(
                    item.folderUri,
                    folderNameMap[item.folderUri]
                        ?: item.relativePath.substringBefore('/').ifBlank { "Folder" },
                    false
                )
                else -> Triple(FOLDER_FILTER_IMPORTED, "Imported MIDI Files", false)
            }
            val existing = buckets[key]
            if (existing == null) {
                buckets[key] = MidiFolderSection(key, title, isDemo, listOf(item))
            } else {
                buckets[key] = existing.copy(tracks = existing.tracks + item)
            }
        }
        buckets.values.toList()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header Action Buttons: Load Full Folder + Import Files
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Studio3dButton(
                label = "Add Folder",
                active = true,
                filledWhenActive = true,
                accent = StudioAmber,
                icon = Icons.Filled.CreateNewFolder,
                showLed = false,
                height = 48.dp,
                tag = "files_add_folder_button",
                modifier = Modifier.weight(1f),
                onClick = onAddFolder
            )
            Studio3dButton(
                label = "MIDI / SF2",
                active = true,
                accent = StudioCyan,
                icon = Icons.Filled.Add,
                showLed = false,
                height = 48.dp,
                tag = "files_import_button",
                modifier = Modifier.weight(1f),
                onClick = onImportFiles
            )
        }

        if (isScanning) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Scanning folder tree for MIDI & SF2 files…", style = MaterialTheme.typography.labelSmall, color = StudioAmber)
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = StudioAmber,
                    trackColor = StudioDeck
                )
            }
        }

        // Saved Persisted Folders Carousel (tap a folder to filter MIDI list!)
        if (folders.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "SAVED FOLDERS (${folders.size}) • TAP TO FILTER",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextSecondary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(folders, key = { it.treeUri }) { folder ->
                        val isSelected = selectedFolderUri == folder.treeUri
                        Row(
                            modifier = Modifier
                                .studio3dPanel(
                                    cornerRadius = 12.dp,
                                    borderAccent = if (isSelected) StudioAmber else StudioAmber.copy(alpha = 0.35f),
                                    elevation = if (isSelected) 6.dp else 4.dp
                                )
                                .clickable {
                                    onSelectFolder(if (isSelected) null else folder.treeUri)
                                }
                                .padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
                                .testTag("files_saved_folder_${folder.displayName}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Filled.Folder,
                                contentDescription = null,
                                tint = if (isSelected) StudioAmber else StudioCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = folder.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) StudioAmber else StudioTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${folder.midiCount} MIDI • ${folder.sf2Count} SF2",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioCyan
                                )
                            }
                            IconButton(onClick = { onRescanFolder(folder) }) {
                                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.cd_rescan_folder), tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = {
                                if (selectedFolderUri == folder.treeUri) onSelectFolder(null)
                                onRemoveFolder(folder)
                            }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.cd_remove_item), tint = StudioTextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Folder Switcher Tabs (separate folders cleanly, synced with Player playlist!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("files_folder_switcher_row"),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Studio3dButton(
                label = "All Folders",
                active = selectedFolderUri == null,
                accent = StudioAmber,
                showLed = true,
                height = 40.dp,
                cornerRadius = 9.dp,
                tag = "files_folder_chip_all",
                onClick = { onSelectFolder(null) }
            )
            folders.forEach { folder ->
                Studio3dButton(
                    label = "${folder.displayName} (${folder.midiCount})",
                    active = selectedFolderUri == folder.treeUri,
                    accent = StudioAmber,
                    showLed = true,
                    height = 40.dp,
                    cornerRadius = 9.dp,
                    tag = "files_folder_chip_${folder.displayName}",
                    onClick = { onSelectFolder(folder.treeUri) }
                )
            }
            if (hasImportedLoose) {
                Studio3dButton(
                    label = "Imported",
                    active = selectedFolderUri == FOLDER_FILTER_IMPORTED,
                    accent = StudioCyan,
                    showLed = true,
                    height = 40.dp,
                    cornerRadius = 9.dp,
                    tag = "files_folder_chip_imported",
                    onClick = { onSelectFolder(FOLDER_FILTER_IMPORTED) }
                )
            }
            if (hasDemos) {
                Studio3dButton(
                    label = "Demos",
                    active = selectedFolderUri == FOLDER_FILTER_DEMO,
                    accent = StudioCyan,
                    showLed = true,
                    height = 40.dp,
                    cornerRadius = 9.dp,
                    tag = "files_folder_chip_demos",
                    onClick = { onSelectFolder(FOLDER_FILTER_DEMO) }
                )
            }
        }

        // Search input
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search MIDI tracks or folder…", style = MaterialTheme.typography.bodyMedium, color = StudioTextMuted) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = StudioTextMuted) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("files_search_input"),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = StudioAmber,
                unfocusedBorderColor = StudioBorder,
                focusedContainerColor = StudioDeck,
                unfocusedContainerColor = StudioDeck,
                focusedTextColor = StudioTextPrimary,
                unfocusedTextColor = StudioTextPrimary
            )
        )

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FileFilter.entries.forEach { f ->
                Studio3dButton(
                    label = f.label,
                    active = filter == f,
                    accent = StudioCyan,
                    showLed = true,
                    height = 40.dp,
                    cornerRadius = 9.dp,
                    tag = "files_filter_${f.name.lowercase()}",
                    onClick = { filter = f }
                )
            }
        }

        // MIDI Library List — separated per folder with labeled section headers!
        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = StudioTextMuted, modifier = Modifier.size(38.dp))
                    Text("No MIDI files found", style = MaterialTheme.typography.titleMedium, color = StudioTextSecondary)
                    Text(
                        text = "Tap Add Folder to load an entire folder once — it stays saved automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                groupedSections.forEach { section ->
                    item(key = "hdr_${section.key}") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .studio3dPanel(
                                    cornerRadius = 10.dp,
                                    topColor = androidx.compose.ui.graphics.Color(0xFF202838),
                                    bottomColor = androidx.compose.ui.graphics.Color(0xFF131822),
                                    borderAccent = if (section.isDemo) StudioCyan.copy(alpha = 0.55f) else StudioAmber.copy(alpha = 0.55f),
                                    elevation = 3.dp
                                )
                                .clickable {
                                    onSelectFolder(if (selectedFolderUri == section.key) null else section.key)
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                                .testTag("files_folder_header_${section.title}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Folder,
                                contentDescription = null,
                                tint = if (section.isDemo) StudioCyan else StudioAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (section.isDemo) StudioCyan else StudioAmber,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${section.tracks.size} MIDI",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = StudioTextSecondary
                            )
                        }
                    }

                    items(section.tracks, key = { it.uri }) { entity ->
                        val isCurrent = entity.uri == currentSongUri
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .studio3dPanel(
                                    cornerRadius = 12.dp,
                                    topColor = if (isCurrent) androidx.compose.ui.graphics.Color(0xFF2B2416) else androidx.compose.ui.graphics.Color(0xFF1D2330),
                                    bottomColor = androidx.compose.ui.graphics.Color(0xFF10141C),
                                    borderAccent = if (isCurrent) StudioAmber else StudioBorder,
                                    elevation = 4.dp
                                )
                                .clickable { onPlaySong(entity) }
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                                .testTag("midi_file_item"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isCurrent) StudioAmber else StudioObsidian),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isCurrent && isPlaying) Icons.Filled.GraphicEq else Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = if (isCurrent) StudioObsidian else StudioCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entity.displayName.substringBeforeLast('.').replace('_', ' '),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isCurrent) StudioAmber else StudioTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = buildList {
                                    if (entity.durationSec > 0) add(formatTimeSec(entity.durationSec))
                                    if (entity.bpm > 0) add("${entity.bpm.toInt()} BPM")
                                    if (entity.sizeBytes > 0) add(formatBytes(entity.sizeBytes))
                                    if (entity.relativePath.isNotBlank()) add(entity.relativePath)
                                }.joinToString(" • ")
                                Text(
                                    text = meta.ifBlank { "MIDI File" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onToggleFavorite(entity) }) {
                                Icon(
                                    imageVector = if (entity.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = stringResource(R.string.cd_favorite),
                                    tint = if (entity.isFavorite) StudioAmber else StudioTextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (!entity.isBundledDemo) {
                                IconButton(onClick = { onRemoveMidi(entity) }) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_remove_item),
                                        tint = StudioTextMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

