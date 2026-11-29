package com.iamjarl.itschoppedyo

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.iamjarl.itschoppedyo.core.AudioFile
import com.iamjarl.itschoppedyo.core.Edit
import com.iamjarl.itschoppedyo.core.Processing
import com.iamjarl.itschoppedyo.core.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One file in a batch: where it is, and its path inside what was added ("kicks/808.wav"). */
class BatchItem(val uri: Uri, val relative: String)

/**
 * Pro: batch. Files or a whole folder in, one preset for all, one folder out with the same
 * subfolders (hub PLAN.md, "Batch"). Files are read, converted and written one at a time, so a big
 * folder does not have to fit in memory. Files that cannot be read are skipped and listed at the end
 * with the reason. The same rules as BatchModel in BatchView.swift on iOS.
 */
class BatchModel(private val context: Context, private val scope: CoroutineScope, private val readError: (String, Throwable) -> String) {
    var items by mutableStateOf<List<BatchItem>>(emptyList())
        private set
    /** Files that were skipped before the run because their names are not WAV or AIFF. */
    var notAudio by mutableStateOf<List<String>>(emptyList())
        private set
    /** The added folder's name, which names the output folder; null when files came one by one. */
    var sourceName by mutableStateOf<String?>(null)
        private set

    var running by mutableStateOf(false)
        private set
    var done by mutableStateOf(0)
        private set
    var current by mutableStateOf<String?>(null)
        private set
    var written by mutableStateOf(0)
        private set
    var skipped by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set
    /** The folder the last run wrote, when it has finished. */
    var resultFolder by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)

    @Volatile private var stopRequested = false

    val total: Int get() = items.size
    val finished: Boolean get() = resultFolder != null && !running

    fun addFiles(uris: List<Uri>) {
        clearResult()
        scope.launch {
            val named = withContext(Dispatchers.IO) { uris.map { it to displayName(it) } }
            items = items + named.filter { Edit.isAudioName(it.second) }.map { BatchItem(it.first, it.second) }
            notAudio = notAudio + named.filterNot { Edit.isAudioName(it.second) }.map { it.second }
        }
    }

    /** Adds every file in a folder and its subfolders, keeping their paths. Hidden files are left out. */
    fun addFolder(tree: Uri) {
        clearResult()
        scope.launch {
            val (found, other, name) = withContext(Dispatchers.IO) {
                val found = mutableListOf<BatchItem>()
                val other = mutableListOf<String>()
                val rootId = DocumentsContract.getTreeDocumentId(tree)
                fun walk(docId: String, prefix: String) {
                    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
                    context.contentResolver.query(
                        children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE), null, null, null,
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val id = c.getString(0)
                            val n = c.getString(1) ?: continue
                            if (n.startsWith(".")) continue
                            val rel = if (prefix.isEmpty()) n else "$prefix/$n"
                            if (c.getString(2) == Document.MIME_TYPE_DIR) {
                                walk(id, rel)
                            } else if (Edit.isAudioName(n)) {
                                found.add(BatchItem(DocumentsContract.buildDocumentUriUsingTree(tree, id), rel))
                            } else {
                                other.add(rel)
                            }
                        }
                    }
                }
                try {
                    walk(rootId, "")
                } catch (e: Exception) {
                    // Reported below as "could not open".
                }
                Triple(found.sortedBy { it.relative.lowercase() }, other, displayName(DocumentsContract.buildDocumentUriUsingTree(tree, rootId)))
            }
            if (items.isEmpty() && notAudio.isEmpty()) sourceName = name
            if (found.isEmpty() && other.isEmpty()) error = "Found no files in $name."
            items = items + found
            notAudio = notAudio + other
        }
    }

    fun clear() {
        stopRequested = true
        items = emptyList()
        notAudio = emptyList()
        sourceName = null
        clearResult()
    }

    fun stop() { stopRequested = true }

    private fun clearResult() {
        done = 0
        written = 0
        skipped = emptyList()
        resultFolder = null
        current = null
        error = null
    }

    /** Converts every file with [settings] into a new folder inside the folder the user picked. */
    fun run(settings: Settings, destination: Uri) {
        if (running || items.isEmpty()) return
        clearResult()
        running = true
        stopRequested = false
        val work = items
        val ext = AudioFile.fileExtension(settings.format)
        scope.launch {
            val resolver = context.contentResolver
            val folder = withContext(Dispatchers.IO) {
                try {
                    val parent = DocumentsContract.buildDocumentUriUsingTree(destination, DocumentsContract.getTreeDocumentId(destination))
                    DocumentsContract.createDocument(resolver, parent, Document.MIME_TYPE_DIR, Edit.batchFolderName(sourceName))
                } catch (e: Exception) {
                    null
                }
            }
            if (folder == null) {
                error = "Could not make the folder ${Edit.batchFolderName(sourceName)}."
                running = false
                return@launch
            }
            // Subfolders made so far, by their path.
            val dirs = mutableMapOf("" to folder)
            fun dirFor(path: String): Uri? {
                dirs[path]?.let { return it }
                val parentPath = path.substringBeforeLast('/', "")
                val parent = dirFor(parentPath) ?: return null
                val made = DocumentsContract.createDocument(resolver, parent, Document.MIME_TYPE_DIR, path.substringAfterLast('/')) ?: return null
                dirs[path] = made
                return made
            }
            for (item in work) {
                if (stopRequested) break
                current = item.relative
                val reason = withContext(Dispatchers.IO) {
                    val name = item.relative.substringAfterLast('/')
                    val audio = try {
                        AudioFile.read(resolver.openInputStream(item.uri)?.use { it.readBytes() } ?: throw IllegalStateException())
                    } catch (e: Exception) {
                        return@withContext readError(name, e)
                    }
                    try {
                        val bytes = Processing.encode(Processing.process(audio, settings), settings)
                        val out = Edit.batchOutputPath(item.relative, settings.format)
                        val dir = dirFor(out.substringBeforeLast('/', "")) ?: return@withContext "Could not make a folder for $name."
                        val doc = DocumentsContract.createDocument(resolver, dir, AppModel.mimeFor(ext), out.substringAfterLast('/'))
                            ?: return@withContext "Could not write $name."
                        resolver.openOutputStream(doc, "wt")?.use { it.write(bytes) } ?: return@withContext "Could not write $name."
                        null
                    } catch (e: Exception) {
                        "Could not convert $name."
                    }
                }
                if (reason != null) skipped = skipped + (item.relative to reason) else written++
                done++
            }
            skipped = skipped + notAudio.map { it to "Not a WAV or AIFF file." }
            current = null
            resultFolder = withContext(Dispatchers.IO) { displayName(folder) }
            running = false
        }
    }

    private fun displayName(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
}
