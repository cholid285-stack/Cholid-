package com.example.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.audio.Sf2Parser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class FolderScanResult(
    val folder: IndexedFolderEntity,
    val midiFiles: List<MidiFileEntity>,
    val soundFonts: List<SoundFontEntity>
)

object SafLibraryScanner {
    private val MIDI_EXTS = setOf("mid", "midi", "kar")
    private val SF2_EXTS = setOf("sf2")

    fun takePersistableReadPermission(context: Context, uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            // Some temporary document providers deny persistable grants; ignore gracefully.
        }
    }

    suspend fun scanFolderTree(context: Context, treeUri: Uri): FolderScanResult = withContext(Dispatchers.IO) {
        takePersistableReadPermission(context, treeUri)
        val resolver = context.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val folderName = queryDocumentDisplayName(resolver, DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId))
            ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?: "Studio Folder"

        val midiList = mutableListOf<MidiFileEntity>()
        val sf2List = mutableListOf<SoundFontEntity>()
        val treeUriStr = treeUri.toString()

        val queue = ArrayDeque<Pair<String, String>>()
        queue.add(rootDocId to "")
        var safetyCounter = 0

        while (queue.isNotEmpty() && safetyCounter < 4000) {
            val (docId, relPath) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            try {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                    while (cursor.moveToNext() && safetyCounter < 4000) {
                        safetyCounter++
                        val childId = if (idCol >= 0) cursor.getString(idCol) else continue
                        val name = if (nameCol >= 0) cursor.getString(nameCol) ?: "Unknown" else "Unknown"
                        val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""
                        val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val nextPath = if (relPath.isEmpty()) name else "$relPath/$name"
                            queue.add(childId to nextPath)
                        } else {
                            val ext = name.substringAfterLast('.', "").lowercase()
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            when {
                                ext in MIDI_EXTS -> {
                                    midiList.add(
                                        MidiFileEntity(
                                            uri = docUri.toString(),
                                            displayName = name,
                                            relativePath = relPath,
                                            folderUri = treeUriStr,
                                            sizeBytes = size
                                        )
                                    )
                                }
                                ext in SF2_EXTS -> {
                                    var bankName = name.substringBeforeLast('.')
                                    var presetCount = 0
                                    var sampleCount = 0
                                    try {
                                        val meta = Sf2Parser.parseMetadataFromUri(context, docUri, size)
                                        bankName = meta.first.ifBlank { bankName }
                                        presetCount = meta.second
                                        sampleCount = meta.third
                                    } catch (_: Throwable) {
                                        // Keep basic file entry; full parse reports errors when activated.
                                    }
                                    sf2List.add(
                                        SoundFontEntity(
                                            uri = docUri.toString(),
                                            displayName = name,
                                            folderUri = treeUriStr,
                                            sizeBytes = size,
                                            bankName = bankName,
                                            presetCount = presetCount,
                                            sampleCount = sampleCount
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
                // Skip unreadable subfolder gracefully
            }
        }

        val folder = IndexedFolderEntity(
            treeUri = treeUriStr,
            displayName = folderName,
            midiCount = midiList.size,
            sf2Count = sf2List.size,
            lastScannedAt = System.currentTimeMillis()
        )
        FolderScanResult(folder, midiList, sf2List)
    }

    suspend fun inspectSingleFile(context: Context, uri: Uri): Pair<MidiFileEntity?, SoundFontEntity?> =
        withContext(Dispatchers.IO) {
            takePersistableReadPermission(context, uri)
            val resolver = context.contentResolver
            val (name, size) = queryOpenableNameAndSize(resolver, uri)
            val ext = name.substringAfterLast('.', "").lowercase()
            when {
                ext in MIDI_EXTS -> {
                    MidiFileEntity(
                        uri = uri.toString(),
                        displayName = name,
                        sizeBytes = size
                    ) to null
                }
                ext in SF2_EXTS -> {
                    var bankName = name.substringBeforeLast('.')
                    var presetCount = 0
                    var sampleCount = 0
                    try {
                        val meta = Sf2Parser.parseMetadataFromUri(context, uri, size)
                        bankName = meta.first.ifBlank { bankName }
                        presetCount = meta.second
                        sampleCount = meta.third
                    } catch (_: Throwable) {}
                    null to SoundFontEntity(
                        uri = uri.toString(),
                        displayName = name,
                        sizeBytes = size,
                        bankName = bankName,
                        presetCount = presetCount,
                        sampleCount = sampleCount
                    )
                }
                else -> null to null
            }
        }

    fun readBytesFromAnyUri(context: Context, uriStr: String): ByteArray {
        val uri = Uri.parse(uriStr)
        return if (uri.scheme == "file") {
            File(uri.path ?: "").readBytes()
        } else {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Cannot open file URI")
        }
    }

    fun queryOpenableNameAndSize(resolver: ContentResolver, uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = 0L
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        } catch (_: Throwable) {}
        return name to size
    }

    private fun queryDocumentDisplayName(resolver: ContentResolver, docUri: Uri): String? {
        return try {
            resolver.query(docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Throwable) {
            null
        }
    }
}
