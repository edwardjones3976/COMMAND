package com.command.cloud

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val TAG = "VoiceAudioRecorder"
private const val SAMPLE_RATE = 16000
private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

sealed interface RecordingState {
    data object Idle : RecordingState
    data class Recording(val durationMs: Long, val amplitude: Float) : RecordingState
    data class Completed(val wavBytes: ByteArray, val durationMs: Long) : RecordingState
    data class Error(val message: String) : RecordingState
}

class VoiceAudioRecorder(private val context: Context) {
    private val running = AtomicBoolean(false)
    private val discard = AtomicBoolean(false)
    private val stopRequested = AtomicBoolean(false)
    private val _state = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val state: StateFlow<RecordingState> = _state

    /** Five minutes / 9.6 MiB maximum, nonblocking reads, and release on every exit. */
    suspend fun startRecording() = withContext(Dispatchers.IO) {
        if (!running.compareAndSet(false, true)) return@withContext
        discard.set(false)
        stopRequested.set(false)
        var recorder: AudioRecord? = null
        try {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                _state.value = RecordingState.Error("Microphone permission required")
                return@withContext
            }
            val size = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
            require(size > 0) { "Audio hardware buffer unavailable" }
            recorder = AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT, size * 2)
            check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }
            recorder.startRecording()
            val output = ByteArrayOutputStream()
            val buffer = ShortArray(size)
            val started = android.os.SystemClock.elapsedRealtime()
            _state.value = RecordingState.Recording(0, 0f)
            while (!stopRequested.get() && output.size() < 9_600_000 && android.os.SystemClock.elapsedRealtime() - started < 300_000) {
                currentCoroutineContext().ensureActive()
                val count = recorder.read(buffer, 0, minOf(buffer.size, (9_600_000 - output.size()) / 2), AudioRecord.READ_NON_BLOCKING)
                check(count >= 0) { "Microphone read failed" }
                if (count == 0) { delay(10); continue }
                val bytes = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
                var amplitude = 0
                for (i in 0 until count) { bytes.putShort(buffer[i]); amplitude = maxOf(amplitude, kotlin.math.abs(buffer[i].toInt())) }
                output.write(bytes.array())
                _state.value = RecordingState.Recording(android.os.SystemClock.elapsedRealtime() - started, (amplitude / 32768f).coerceIn(0f, 1f))
            }
            currentCoroutineContext().ensureActive()
            if (!discard.get()) _state.value = RecordingState.Completed(createWavData(output.toByteArray(), SAMPLE_RATE, 1, 16), android.os.SystemClock.elapsedRealtime() - started)
        } catch (cancelled: CancellationException) {
            _state.value = RecordingState.Idle
            throw cancelled
        } catch (_: SecurityException) {
            if (!discard.get()) _state.value = RecordingState.Error("Microphone permission required")
        } catch (failure: Exception) {
            if (!discard.get()) _state.value = RecordingState.Error("Recording could not be completed")
        } finally {
            runCatching { recorder?.stop() }
            recorder?.release()
            running.set(false)
            if (discard.get()) _state.value = RecordingState.Idle
        }
    }

    fun stopRecording() { stopRequested.set(true) }
    fun reset() { discard.set(true); stopRequested.set(true); _state.value = RecordingState.Idle }

    private fun createWavData(pcmData: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val totalAudioLen = pcmData.size
        val totalDataLen = totalAudioLen + 36
        val byteRate = sampleRate * channels * bitsPerSample / 8

        val header = ByteArray(44)
        header[0] = 'R'.code.toByte()
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        header[4] = (totalDataLen and 0xff).toByte()
        header[5] = ((totalDataLen shr 8) and 0xff).toByte()
        header[6] = ((totalDataLen shr 16) and 0xff).toByte()
        header[7] = ((totalDataLen shr 24) and 0xff).toByte()
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte()
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        header[16] = 16
        header[17] = 0
        header[18] = 0
        header[19] = 0
        header[20] = 1
        header[21] = 0
        header[22] = channels.toByte()
        header[23] = 0
        header[24] = (sampleRate and 0xff).toByte()
        header[25] = ((sampleRate shr 8) and 0xff).toByte()
        header[26] = ((sampleRate shr 16) and 0xff).toByte()
        header[27] = ((sampleRate shr 24) and 0xff).toByte()
        header[28] = (byteRate and 0xff).toByte()
        header[29] = ((byteRate shr 8) and 0xff).toByte()
        header[30] = ((byteRate shr 16) and 0xff).toByte()
        header[31] = ((byteRate shr 24) and 0xff).toByte()
        header[32] = (channels * bitsPerSample / 8).toByte()
        header[33] = 0
        header[34] = bitsPerSample.toByte()
        header[35] = 0
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        header[40] = (totalAudioLen and 0xff).toByte()
        header[41] = ((totalAudioLen shr 8) and 0xff).toByte()
        header[42] = ((totalAudioLen shr 16) and 0xff).toByte()
        header[43] = ((totalAudioLen shr 24) and 0xff).toByte()

        val wavOut = ByteArrayOutputStream()
        wavOut.write(header)
        wavOut.write(pcmData)
        return wavOut.toByteArray()
    }
}
