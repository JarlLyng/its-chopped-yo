package com.iamjarl.itschoppedyo

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.iamjarl.itschoppedyo.core.Audio
import com.iamjarl.itschoppedyo.core.Edit
import com.iamjarl.itschoppedyo.core.Processing
import com.iamjarl.itschoppedyo.core.Wav
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.log10

/**
 * Pro: record from the input the phone uses (the built-in microphone, or another input the system
 * picks) into a 24-bit WAV file, then open it on the file screen like any other file. The samples
 * are streamed to a file while recording, so memory holds only the finished recording. At most
 * [Edit.maxRecordingSeconds]. The recording stays on this phone. The same rules as Recorder in
 * RecordView.swift on iOS.
 */
class Recorder(private val context: Context, private val scope: CoroutineScope) {
    var recording by mutableStateOf(false)
        private set
    var elapsedSeconds by mutableStateOf(0.0)
        private set
    /** The loudest recent level, 0 to 1, for the meter. Display only. */
    var level by mutableStateOf(0f)
        private set
    var error by mutableStateOf<String?>(null)
    /** The input the system records from, by the name it gives it, once recording has started. */
    var inputName by mutableStateOf<String?>(null)
        private set

    @Volatile private var stopRequested = false

    /** Records until [stop] or the time limit, then hands the WAV file to [onDone]. Needs RECORD_AUDIO. */
    @SuppressLint("MissingPermission")
    fun start(onDone: (File) -> Unit) {
        if (recording) return
        error = null
        stopRequested = false
        val rate = 48000
        // Stereo where the input gives it, otherwise mono.
        val (channelMask, channels) = listOf(AudioFormat.CHANNEL_IN_STEREO to 2, AudioFormat.CHANNEL_IN_MONO to 1).firstOrNull { (mask, _) ->
            AudioRecord.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_FLOAT) > 0
        } ?: run { error = "Could not start the microphone."; return }
        val minBuf = AudioRecord.getMinBufferSize(rate, channelMask, AudioFormat.ENCODING_PCM_FLOAT)
        val record = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, channelMask, AudioFormat.ENCODING_PCM_FLOAT, maxOf(minBuf, rate * channels))
        } catch (e: Exception) {
            null
        }
        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            record?.release()
            error = "Could not start the microphone."
            return
        }
        val now = Calendar.getInstance()
        val name = Edit.recordingName(
            now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH),
            now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE),
        )
        val dir = File(context.cacheDir, "rec").apply { deleteRecursively(); mkdirs() }
        val raw = File(dir, "raw.f32")
        recording = true
        elapsedSeconds = 0.0
        scope.launch {
            val frames = withContext(Dispatchers.IO) {
                val limit = Edit.maxRecordingSeconds.toLong() * rate
                var written = 0L
                val buf = FloatArray(1024 * channels)
                DataOutputStream(raw.outputStream().buffered()).use { out ->
                    record.startRecording()
                    // Android knows the input once samples flow, so this is read inside the loop.
                    var routed: String? = null
                    try {
                        while (isActive && !stopRequested && written < limit) {
                            val n = record.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                            if (n <= 0) break
                            val usable = minOf(n / channels, (limit - written).toInt()) * channels
                            var peak = 0f
                            for (i in 0 until usable) {
                                out.writeFloat(buf[i])
                                peak = maxOf(peak, abs(buf[i]))
                            }
                            written += usable / channels
                            val total = written
                            val p = peak
                            if (routed == null) routed = record.routedDevice?.productName?.toString()
                            val name = routed
                            withContext(Dispatchers.Main) {
                                if (name != null) inputName = name
                                elapsedSeconds = total.toDouble() / rate
                                // dBFS to 0..1 over the bottom 60 dB. Display only, never audio.
                                level = if (p <= 0f) 0f else ((20 * log10(p) + 60) / 60).coerceIn(0f, 1f)
                            }
                        }
                    } finally {
                        record.stop()
                        record.release()
                    }
                }
                written
            }
            val file = withContext(Dispatchers.IO) {
                try {
                    // Read the stream back into channels and write it with the core's own WAV writer.
                    val chans = List(channels) { DoubleArray(frames.toInt()) }
                    DataInputStream(raw.inputStream().buffered()).use { inp ->
                        for (i in 0 until frames.toInt()) for (c in 0 until channels) chans[c][i] = inp.readFloat().toDouble()
                    }
                    raw.delete()
                    val audio = Audio(rate, chans)
                    val pcm = Processing.pack(Processing.quantize(audio, 24, false), 24, false)
                    File(dir, "$name.wav").apply { writeBytes(Wav.write(rate, channels, 24, pcm)) }
                } catch (e: Exception) {
                    null
                }
            }
            recording = false
            level = 0f
            if (file != null && frames > 0) onDone(file) else error = "The recording could not be saved."
        }
    }

    fun stop() { stopRequested = true }
}
