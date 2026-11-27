package com.example.engine

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

class VoiceRecorderManager(private val context: Context) {

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private var recordJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null

    fun hasRecordPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        outputWavFile: File,
        onFinished: (File, Long) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!hasRecordPermission()) {
            onError("Permiso de micrófono no concedido.")
            return
        }
        stopPlayback()
        if (_isRecording.value) return

        val sampleRate = WavAudioUtils.TARGET_SAMPLE_RATE
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (e: Exception) {
            onError(e.localizedMessage ?: "No se pudo abrir el micrófono.")
            return
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("No se pudo inicializar el micrófono en este dispositivo.")
            return
        }

        _isRecording.value = true
        _elapsedMs.value = 0L

        recordJob = scope.launch(Dispatchers.IO) {
            val pcmBuffer = ByteArrayOutputStream()
            val readBuf = ShortArray(minBuf / 2)
            val startTime = System.currentTimeMillis()
            try {
                recorder.startRecording()
                while (isActive && _isRecording.value) {
                    val read = recorder.read(readBuf, 0, readBuf.size)
                    if (read > 0) {
                        var peak = 0
                        for (i in 0 until read) {
                            val s = readBuf[i]
                            val v = abs(s.toInt())
                            if (v > peak) peak = v
                            pcmBuffer.write(s.toInt() and 0xFF)
                            pcmBuffer.write((s.toInt() shr 8) and 0xFF)
                        }
                        _amplitude.value = (peak / 32767f).coerceIn(0f, 1f)
                        _elapsedMs.value = System.currentTimeMillis() - startTime
                    }
                }
            } finally {
                runCatching { recorder.stop() }
                recorder.release()
                _amplitude.value = 0f
                _isRecording.value = false
            }

            val pcmBytes = pcmBuffer.toByteArray()
            if (pcmBytes.isNotEmpty()) {
                outputWavFile.parentFile?.mkdirs()
                WavAudioUtils.writeWavFile(
                    file = outputWavFile,
                    pcmBytes = pcmBytes,
                    sampleRate = sampleRate,
                    channels = 1
                )
                val durationMs = (pcmBytes.size / 2L) * 1000L / sampleRate
                withContext(Dispatchers.Main) {
                    onFinished(outputWavFile, durationMs)
                }
            } else {
                withContext(Dispatchers.Main) {
                    onError("No se capturó audio.")
                }
            }
        }
    }

    fun stopRecording() {
        _isRecording.value = false
    }

    fun playAudioFile(path: String, onError: (String) -> Unit = {}) {
        stopPlayback()
        val file = File(path)
        if (!file.exists()) {
            onError("El archivo de audio no existe.")
            return
        }
        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    _isPlaying.value = false
                }
                setOnErrorListener { _, _, _ ->
                    _isPlaying.value = false
                    true
                }
                prepare()
                start()
                _isPlaying.value = true
            }
        } catch (e: Exception) {
            _isPlaying.value = false
            onError(e.localizedMessage ?: "No se pudo reproducir el audio.")
        }
    }

    fun stopPlayback() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        _isPlaying.value = false
    }
}
