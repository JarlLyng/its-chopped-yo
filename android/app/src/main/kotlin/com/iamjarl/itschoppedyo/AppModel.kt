package com.iamjarl.itschoppedyo

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.AssetManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.iamjarl.itschoppedyo.core.Audio
import com.iamjarl.itschoppedyo.core.AudioFile
import com.iamjarl.itschoppedyo.core.ChoppedException
import com.iamjarl.itschoppedyo.core.Describe
import com.iamjarl.itschoppedyo.core.Edit
import com.iamjarl.itschoppedyo.core.OutputFormat
import com.iamjarl.itschoppedyo.core.Preset
import com.iamjarl.itschoppedyo.core.Presets
import com.iamjarl.itschoppedyo.core.Processing
import com.iamjarl.itschoppedyo.core.SpecCaseRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Where the back stack can go. */
enum class Screen { START, FILE, EDIT, SLICES, CHAIN, BATCH, RECORD, PRESETS, CUSTOM_PRESET, SAVED, SETTINGS, SELF_TEST }

/**
 * Everything Pro adds. The free app is one file, a built-in preset, then save or share
 * (the owner's decision, hub `ItsChoppedYo/screen-flow.md`); every one of these opens the Pro sheet.
 * The same list and words as ProFeature in the iOS app.
 */
enum class ProFeature(val title: String, val key: String, val detail: String) {
    TRIM("Trim", "TRIM", "Cut the start and the end, snapped to a zero crossing."),
    FADE("Fade in and out", "FADE", "Linear or equal power, in milliseconds."),
    NORMALIZE("Normalize", "NORM", "Set the peak to a fixed level."),
    SLICES("Slices", "SLICE", "Cut a file into 2 to 64 equal parts, saved as numbered files."),
    RECORD("Record", "REC", "From the microphone, into a 24-bit WAV."),
    BATCH("Batch a folder", "BATCH", "A whole folder or many files in, one folder out, the same preset for all."),
    CHAIN("Sample chains", "CHAIN", "Several files joined in equal slots, for samplers that slice evenly."),
    CUSTOM_PRESET("Your own presets", "PRESETS", "Your own sample rate, bit depth, channels and WAV or AIFF, saved on this phone."),
}

/** A file the user opened. [waveform] is the input's, for the trim display. */
class LoadedFile(val name: String, val audio: Audio, val waveform: List<Pair<Float, Float>>)

/** The processed result for the current file and preset. [slices] holds the numbered files when slicing is on. */
class Output(
    val audio: Audio, val file: File, val bytes: ByteArray, val waveform: List<Pair<Float, Float>>,
    val slices: List<SliceFile> = emptyList(),
)

/** One slice of the result, written as its own file (spec section 9). [start] and [end] are frames of the result. */
class SliceFile(val file: File, val bytes: ByteArray, val start: Int, val end: Int)

/** The app's state. Work runs on a background dispatcher; results come back to the main thread. */
class AppModel(private val context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** The built-in presets, from presets.json. */
    val presets: List<Preset> = try {
        Presets.parse(context.assets.open("presets.json").use { it.readBytes().toString(Charsets.UTF_8) })
    } catch (e: Exception) {
        emptyList()
    }

    /** The user's own presets (Pro), kept on the phone. */
    var userPresets by mutableStateOf(
        prefs.getString("userPresets", null)?.let { try { Presets.parse(it) } catch (e: Exception) { null } } ?: emptyList()
    )
        private set

    /** Built-in first, then the user's own. */
    val allPresets: List<Preset> get() = presets + userPresets

    val stack = mutableStateListOf(Screen.START)
    val screen: Screen get() = stack.last()

    var presetId by mutableStateOf(
        prefs.getString("presetID", null)?.takeIf { id -> allPresets.any { it.id == id } } ?: presets.firstOrNull()?.id ?: ""
    )
        private set
    var dither by mutableStateOf(prefs.getBoolean("dither", true))
        private set

    var file by mutableStateOf<LoadedFile?>(null)
    var output by mutableStateOf<Output?>(null)
    var working by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var note by mutableStateOf<String?>(null)
    var saved by mutableStateOf<String?>(null)
    var pro by mutableStateOf<ProFeature?>(null)
    /** The Pro sheet opened from Settings, with no tool tapped. */
    var proFromSettings by mutableStateOf(false)
    var playing by mutableStateOf(false)
    /** Trim, fades and normalize on the current file. Cleared for every new file. */
    var edit by mutableStateOf(Edit())
        private set
    /** How many equal slices to cut the result into, or null for one file. Cleared for every new file. */
    var sliceCount by mutableStateOf<Int?>(null)
        private set
    /** The slice that is playing, or null when the whole result plays. */
    var playingSlice by mutableStateOf<Int?>(null)
        private set
    /** How many files the last save wrote: 1, or the number of slices. */
    var savedCount by mutableStateOf(1)
        private set
    /** The line under SAVED, and what Share hands out there, set when something is saved. */
    var savedSummary by mutableStateOf<String?>(null)
        private set
    var savedShareFiles by mutableStateOf<List<File>>(emptyList())
        private set

    /** Where the system's file picker sends what the user picks. */
    enum class ImportTarget { FILE, CHAIN, BATCH_FILES }
    var importTarget = ImportTarget.FILE

    /** Pro: the recorder. */
    val recorder = Recorder(context, scope)

    /** Opens a finished recording on the file screen, like any other file. */
    fun openRecording(file: File) {
        scope.launch { load(android.net.Uri.fromFile(file)) }
    }

    /** Pro: batch, its files and its run. */
    val batch = BatchModel(context, scope) { name, e -> readError(name, e) }

    // The chain (spec section 10): files in order, slots, and the joined result.
    var chainFiles by mutableStateOf<List<LoadedFile>>(emptyList())
        private set
    /** How many slots, or null for one per file. */
    var chainSlots by mutableStateOf<Int?>(null)
        private set
    var chainOutput by mutableStateOf<Output?>(null)
        private set
    var chainWorking by mutableStateOf(false)
        private set
    var chainError by mutableStateOf<String?>(null)
    /** Whether the player is playing the chain, not the file screen's result. */
    var playingChain by mutableStateOf(false)
        private set
    private var chainGeneration = 0

    /** The Pro purchase (Store.kt). Every release build asks Google Play, Play internal testing's too. */
    val store = Store(context, scope)

    private val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    /**
     * Pro tools open when this Google account owns Pro, and in debug builds, which are run from
     * Android Studio or on an emulator that usually has no Google account to buy with.
     */
    val proUnlocked: Boolean get() = debuggable || store.ownsPro

    private var generation = 0
    private var player: MediaPlayer? = null

    val preset: Preset? get() = allPresets.firstOrNull { it.id == presetId }

    /** Saves a preset the user made and selects it. The same format twice is one preset. */
    fun addUserPreset(p: Preset) {
        if (allPresets.none { it.id == p.id }) {
            userPresets = userPresets + p
            prefs.edit().putString("userPresets", Presets.encode(userPresets)).apply()
        }
        choosePreset(p.id)
    }

    /** Deletes one of the user's presets. If it was selected, the first built-in one is. */
    fun removeUserPreset(id: String) {
        userPresets = userPresets.filterNot { it.id == id }
        prefs.edit().putString("userPresets", Presets.encode(userPresets)).apply()
        if (presetId == id) presets.firstOrNull()?.let { choosePreset(it.id) }
    }

    // ---- Navigation

    fun push(s: Screen) { stack.add(s) }
    fun back(): Boolean {
        if (stack.size <= 1) return false
        if (screen == Screen.FILE) stop()
        stack.removeAt(stack.lastIndex)
        return true
    }

    fun choosePreset(id: String) {
        presetId = id
        prefs.edit().putString("presetID", id).apply()
        reprocess()
        rebuildChain()
    }

    fun setDitherOn(on: Boolean) {
        dither = on
        prefs.edit().putBoolean("dither", on).apply()
        reprocess()
        rebuildChain()
    }

    // ---- Input

    /** Opens the first of the picked files. More than one at a time is Pro (batch). */
    fun open(uris: List<Uri>) {
        val first = uris.firstOrNull() ?: return
        scope.launch {
            load(first)
            if (uris.size > 1 && file != null) {
                note = "Opened ${displayName(first)}. More than one file at a time is part of Pro."
            }
        }
    }

    suspend fun load(uri: Uri) {
        stop()
        error = null
        note = null
        saved = null
        output = null
        val name = withContext(Dispatchers.IO) { displayName(uri) }
        val result = withContext(Dispatchers.IO) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("could not open")
                Result.success(AudioFile.read(bytes))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
        result.onSuccess { audio ->
            edit = Edit()
            sliceCount = null
            file = LoadedFile(name.substringBeforeLast('.'), audio, withContext(Dispatchers.Default) { waveform(audio, 160) })
            stack.clear()
            stack.addAll(listOf(Screen.START, Screen.FILE))
            reprocess()
        }.onFailure { e ->
            file = null
            error = readError(name, e)
        }
    }

    private fun displayName(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: "file"

    private fun readError(name: String, e: Throwable): String = when ((e as? ChoppedException)?.reason) {
        ChoppedException.Reason.NOT_WAVE, ChoppedException.Reason.NOT_AIFF, ChoppedException.Reason.NO_DATA,
        ChoppedException.Reason.BAD_FORMAT, ChoppedException.Reason.DATA_BEFORE_FMT ->
            "$name is not a WAV or AIFF file this app can read."
        ChoppedException.Reason.UNSUPPORTED_FORMAT, ChoppedException.Reason.UNSUPPORTED_SAMPLE_RATE ->
            "$name uses an encoding this app does not read yet."
        else -> "Could not open $name."
    }

    // ---- Process

    /** A folder of its own for one run, so runs that overlap never delete each other's files. */
    private fun runFolder(name: String, run: Int): File =
        File(File(context.cacheDir, name), run.toString()).apply { deleteRecursively(); mkdirs() }

    /**
     * Removes the folders of older runs once a run has answered. A newer run may still be writing,
     * so its folder is left alone.
     */
    private fun clearOtherRuns(name: String, run: Int) {
        File(context.cacheDir, name).listFiles()?.forEach {
            if ((it.name.toIntOrNull() ?: Int.MIN_VALUE) < run) it.deleteRecursively()
        }
    }

    /** Runs the current preset on the current file. A newer run wins over an older one. */
    fun reprocess() {
        val f = file ?: return
        val p = preset ?: return
        stop()
        saved = null
        val run = ++generation
        val settings = edit.apply(p.settings(dither), f.audio.frameCount, f.audio.sampleRate)
        val count = sliceCount
        working = true
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    val audio = Processing.process(f.audio, settings)
                    val bytes = Processing.encode(audio, settings)
                    val dir = runFolder("out", run)
                    val out = File(dir, "${f.name}.${AudioFile.fileExtension(settings.format)}")
                    out.writeBytes(bytes)
                    val slices = if (count == null) emptyList() else {
                        // Spec section 9: cut after fades and normalize; each slice quantized on its own.
                        val bounds = Processing.sliceBounds(audio.frameCount, count)
                        val sliceDir = File(dir, "slices").apply { mkdirs() }
                        Processing.slices(audio, count).mapIndexed { k, part ->
                            val b = Processing.encode(part, settings)
                            val sf = File(sliceDir, Edit.sliceFileName(f.name, k, settings.format))
                            sf.writeBytes(b)
                            SliceFile(sf, b, bounds[k], bounds[k + 1])
                        }
                    }
                    Result.success(Output(audio, out, bytes, waveform(audio, 160), slices))
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            if (run != generation) return@launch
            clearOtherRuns("out", run)
            working = false
            result.onSuccess { output = it; error = null }
                .onFailure { e ->
                    output = null
                    error = if ((e as? ChoppedException)?.reason == ChoppedException.Reason.FEWER_FRAMES_THAN_SLICES) {
                        "The result is too short for $count slices."
                    } else {
                        "Could not convert this file."
                    }
                }
        }
    }

    // ---- Edit

    fun updateEdit(e: Edit) {
        if (e == edit) return
        edit = e
        reprocess()
    }

    /** Slicing on (2 to 64) or off (null). */
    fun updateSlices(n: Int?) {
        if (n == sliceCount) return
        sliceCount = n
        reprocess()
    }

    /** A Pro key was tapped: its screen in debug builds where it has one, otherwise the Pro sheet. */
    fun openTool(f: ProFeature) {
        when {
            proUnlocked && f in listOf(ProFeature.TRIM, ProFeature.FADE, ProFeature.NORMALIZE) -> push(Screen.EDIT)
            proUnlocked && f == ProFeature.SLICES -> push(Screen.SLICES)
            proUnlocked && f == ProFeature.CHAIN -> push(Screen.CHAIN)
            proUnlocked && f == ProFeature.BATCH -> push(Screen.BATCH)
            proUnlocked && f == ProFeature.CUSTOM_PRESET -> push(Screen.CUSTOM_PRESET)
            proUnlocked && f == ProFeature.RECORD -> push(Screen.RECORD)
            else -> pro = f
        }
    }

    /** Whether a tool is in use on the current file, for its LED. */
    fun isActive(f: ProFeature): Boolean = when (f) {
        ProFeature.TRIM -> edit.isTrimmed
        ProFeature.FADE -> edit.hasFade
        ProFeature.NORMALIZE -> edit.normalizeDb != null
        ProFeature.SLICES -> sliceCount != null
        ProFeature.CHAIN -> chainFiles.isNotEmpty()
        ProFeature.BATCH -> batch.items.isNotEmpty()
        ProFeature.CUSTOM_PRESET -> userPresets.isNotEmpty()
        else -> false
    }

    /** "48 kHz · 16-bit · mono · WAV", what the saved file will be. */
    val afterText: String?
        get() {
            val o = output ?: return null
            val p = preset ?: return null
            return "${Describe.rate(o.audio.sampleRate)} · ${p.bits}-bit · ${Describe.channels(o.audio.channels.size)} · ${if (p.format == OutputFormat.AIFF) "AIFF" else "WAV"}"
        }

    /**
     * The type for the save dialog, taken from Android's own table for the extension. With any other
     * spelling (audio/wav) the system adds " (1)" after ".wav" when the name is taken, and a
     * sampler no longer sees a WAV file (seen on the emulator).
     */
    val exportMime: String get() = mimeFor(AudioFile.fileExtension(preset?.format ?: OutputFormat.WAV))

    // ---- Play

    fun togglePlay() {
        if (playing) { stop(); return }
        val o = output ?: return
        play(o.file, null, false)
    }

    /** Plays one slice, or stops if that slice is already playing. */
    fun playSlice(k: Int) {
        if (playing && !playingChain && playingSlice == k) { stop(); return }
        val o = output ?: return
        if (k !in o.slices.indices) return
        stop()
        play(o.slices[k].file, k, false)
    }

    /** Plays the whole chain, or stops it. */
    fun toggleChainPlay() {
        if (playing) { stop(); return }
        val o = chainOutput ?: return
        play(o.file, null, true)
    }

    /** Plays the file in one slot of the chain, or stops if that slot is already playing. */
    fun playSlot(k: Int) {
        if (playing && playingChain && playingSlice == k) { stop(); return }
        val o = chainOutput ?: return
        if (k !in o.slices.indices) return
        stop()
        play(o.slices[k].file, k, true)
    }

    private fun play(f: File, slice: Int?, chain: Boolean) {
        try {
            player = MediaPlayer().apply {
                setDataSource(f.path)
                setOnCompletionListener { stop() }
                prepare()
                start()
            }
            playing = true
            playingSlice = slice
            playingChain = chain
        } catch (e: Exception) {
            error = "Could not play the file."
        }
    }

    fun stop() {
        player?.release()
        player = null
        playing = false
        playingSlice = null
        playingChain = false
    }

    /** How far playback has come across the whole result, 0 to 1, for the playhead on the display. */
    fun progress(): Float {
        val p = player ?: return 0f
        val at = try {
            if (p.duration > 0) p.currentPosition.toFloat() / p.duration else 0f
        } catch (e: IllegalStateException) {
            0f
        }
        val k = playingSlice ?: return at
        val o = (if (playingChain) chainOutput else output) ?: return at
        if (k !in o.slices.indices || o.audio.frameCount == 0) return at
        val s = o.slices[k]
        return (s.start + at * (s.end - s.start)) / o.audio.frameCount
    }

    // ---- Save

    /** Writes the result into the document the user created with the system's save dialog. */
    fun saveTo(uri: Uri) {
        val o = output ?: return
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(o.bytes) } != null
                } catch (e: Exception) {
                    false
                }
            }
            if (ok) {
                saved = withContext(Dispatchers.IO) { displayName(uri) }
                savedCount = 1
                preset?.let { p ->
                    savedSummary = Describe.outLine(o.audio, p.bits, p.format).removePrefix("OUT ") + " · " + Describe.size(o.bytes.size.toLong())
                }
                savedShareFiles = listOf(o.file)
                if (screen != Screen.SAVED) push(Screen.SAVED)
            } else {
                error = "Could not save the file."
            }
        }
    }

    /**
     * Writes every slice into a new folder, "kick slices", inside the folder the user picked with the
     * system's folder dialog.
     */
    fun saveSlicesTo(tree: Uri) {
        val o = output ?: return
        val f = file ?: return
        if (o.slices.isEmpty()) return
        scope.launch {
            val folder = withContext(Dispatchers.IO) {
                try {
                    val resolver = context.contentResolver
                    val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                    val dir = DocumentsContract.createDocument(resolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, "${f.name} slices")
                        ?: return@withContext null
                    for (sl in o.slices) {
                        val doc = DocumentsContract.createDocument(resolver, dir, mimeFor(sl.file.extension), sl.file.name)
                            ?: return@withContext null
                        resolver.openOutputStream(doc, "wt")?.use { it.write(sl.bytes) } ?: return@withContext null
                    }
                    displayName(dir)
                } catch (e: Exception) {
                    null
                }
            }
            if (folder != null) {
                saved = folder
                savedCount = o.slices.size
                preset?.let { p ->
                    savedSummary = Describe.outLine(o.audio, p.bits, p.format).removePrefix("OUT ") + " · ${o.slices.size} FILES"
                }
                savedShareFiles = o.slices.map { it.file }
                if (screen != Screen.SAVED) push(Screen.SAVED)
            } else {
                error = "Could not save the slices."
            }
        }
    }

    /** Writes the chain into the document the user created with the system's save dialog. */
    fun saveChainTo(uri: Uri) {
        val o = chainOutput ?: return
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(o.bytes) } != null
                } catch (e: Exception) {
                    false
                }
            }
            if (ok) {
                saved = withContext(Dispatchers.IO) { displayName(uri) }
                savedCount = 1
                preset?.let { p ->
                    savedSummary = Describe.outLine(o.audio, p.bits, p.format).removePrefix("OUT ") + " · $chainSlotCount SLOTS"
                }
                savedShareFiles = listOf(o.file)
                if (screen != Screen.SAVED) push(Screen.SAVED)
            } else {
                chainError = "Could not save the chain."
            }
        }
    }

    // ---- Chain

    /** The slots in use: the chosen count, or one per file. */
    val chainSlotCount: Int get() = chainSlots ?: chainFiles.size

    /** Adds the picked files to the end of the chain. Files that cannot be read are skipped and named. */
    fun addToChain(uris: List<Uri>) {
        scope.launch {
            val skipped = mutableListOf<String>()
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val name = displayName(uri)
                    try {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException()
                        LoadedFile(name.substringBeforeLast('.'), AudioFile.read(bytes), emptyList())
                    } catch (e: Exception) {
                        skipped.add(name)
                        null
                    }
                }
            }
            chainFiles = chainFiles + added
            chainError = if (skipped.isEmpty()) null else "Skipped, not a WAV or AIFF file this app can read: ${skipped.joinToString(", ")}."
            chainSlots?.let { if (it < chainFiles.size) chainSlots = null }
            rebuildChain()
        }
    }

    /** Moves a file one place up (-1) or down (+1). */
    fun moveInChain(i: Int, by: Int) {
        val j = i + by
        if (i !in chainFiles.indices || j !in chainFiles.indices) return
        chainFiles = chainFiles.toMutableList().also { val t = it[i]; it[i] = it[j]; it[j] = t }
        rebuildChain()
    }

    fun removeFromChain(i: Int) {
        if (i !in chainFiles.indices) return
        chainFiles = chainFiles.filterIndexed { k, _ -> k != i }
        if (chainFiles.isEmpty()) chainSlots = null
        rebuildChain()
    }

    /** Slots: null for one per file, or a count from [Edit.chainSlotSteps]. */
    fun updateChainSlots(n: Int?) {
        chainSlots = if (n == chainFiles.size) null else n
        rebuildChain()
    }

    /**
     * Joins the chain with the current preset (spec section 10). Trim, fades and normalize belong to
     * the file screen and are not used here. A newer run wins over an older one.
     */
    fun rebuildChain() {
        if (playingChain) stop()
        val run = ++chainGeneration
        val p = preset
        if (p == null || chainFiles.isEmpty()) {
            chainOutput = null
            chainWorking = false
            return
        }
        val settings = p.settings(dither)
        val files = chainFiles
        val slots = chainSlots
        chainWorking = true
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    val items = files.map { Processing.process(it.audio, settings) }
                    val chained = Processing.chain(items, slots)
                    val bytes = Processing.encode(chained, settings)
                    val dir = runFolder("chain", run)
                    val slotDir = File(dir, "slots").apply { mkdirs() }
                    val out = File(dir, Edit.chainFileName(files[0].name, settings.format))
                    out.writeBytes(bytes)
                    // Each slot's file on its own, to play from the display.
                    val size = items.maxOf { it.frameCount }
                    val slotFiles = items.mapIndexed { j, item ->
                        val b = Processing.encode(item, settings)
                        val sf = File(slotDir, "slot_$j.${AudioFile.fileExtension(settings.format)}")
                        sf.writeBytes(b)
                        SliceFile(sf, b, j * size, j * size + item.frameCount)
                    }
                    Result.success(Output(chained, out, bytes, waveform(chained, 160), slotFiles))
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            if (run != chainGeneration) return@launch
            clearOtherRuns("chain", run)
            chainWorking = false
            result.onSuccess {
                chainOutput = it
                if (chainError?.startsWith("A stereo preset") == true) chainError = null
            }.onFailure { e ->
                chainOutput = null
                chainError = if ((e as? ChoppedException)?.reason == ChoppedException.Reason.CHAIN_MISMATCH) {
                    "A stereo preset keeps each file as it is, so mono and stereo files cannot share a chain. Pick a mono preset to mix them all to mono."
                } else {
                    "Could not join these files."
                }
            }
        }
    }

    fun newFile() {
        stop()
        edit = Edit()
        sliceCount = null
        file = null
        output = null
        saved = null
        note = null
        error = null
        stack.clear()
        stack.add(Screen.START)
    }

    // ---- Self-test (call off the main thread)

    val hasSelfTest: Boolean = try {
        context.assets.list("testdata")?.contains("cases.json") == true
    } catch (e: Exception) {
        false
    }

    fun runSelfTest(assets: AssetManager): Triple<String, Boolean, List<String>> {
        val started = System.nanoTime()
        return try {
            fun text(name: String) = assets.open("testdata/$name").use { it.readBytes().toString(Charsets.UTF_8) }
            val r = SpecCaseRunner.runAll(
                text("cases.json"),
                text("expected.json"),
                readInput = { name -> assets.open("testdata/input/$name").use { it.readBytes() } },
            )
            val tenths = ((System.nanoTime() - started) / 100_000_000).toInt()
            val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
            val line = "${r.checked - r.mismatches.size} of ${r.expectedTotal} files match the reference ($abi, Android ${Build.VERSION.RELEASE}, ${tenths / 10}.${tenths % 10} s)"
            val passed = r.checked > 0 && r.checked == r.expectedTotal && r.mismatches.isEmpty() && r.nameProblems.isEmpty()
            Triple(line, passed, r.nameProblems + r.mismatches)
        } catch (e: Exception) {
            Triple("The self-test stopped: $e", false, emptyList())
        }
    }

    companion object {
        fun mimeFor(ext: String): String =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: if (ext == "aif") "audio/x-aiff" else "audio/x-wav"

        /** The min and max of each slice of the file, for drawing. Display only. */
        fun waveform(a: Audio, count: Int): List<Pair<Float, Float>> {
            val n = a.frameCount
            if (n == 0) return emptyList()
            return (0 until count).map { b ->
                val start = (b.toLong() * n / count).toInt()
                val end = maxOf(start + 1, ((b + 1).toLong() * n / count).toInt()).coerceAtMost(n)
                var lo = 0.0
                var hi = 0.0
                for (ch in a.channels) for (i in start until end) {
                    lo = minOf(lo, ch[i]); hi = maxOf(hi, ch[i])
                }
                maxOf(-1.0, lo).toFloat() to minOf(1.0, hi).toFloat()
            }
        }
    }
}
