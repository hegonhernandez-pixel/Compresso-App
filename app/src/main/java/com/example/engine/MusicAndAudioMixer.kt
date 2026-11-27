package com.example.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import com.example.domain.model.AudioSettings
import com.example.domain.model.MusicStyle
import com.example.domain.model.StoryProject
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TAG = "MusicAndAudioMixer"

class ProceduralAndAiMusicEngine(private val context: Context) : MusicEngine {

    private val lyriaModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "lyria-3-clip-preview",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
            }
        )
    }

    override suspend fun generateTrackWav(
        style: MusicStyle,
        durationMs: Long,
        outputFile: File,
        customPrompt: String?,
        useAiWhenAvailable: Boolean
    ): Result<File> = withContext(Dispatchers.Default) {
        if (style == MusicStyle.NONE) {
            val silence = WavAudioUtils.silencePcm(durationMs.coerceAtLeast(1000L))
            WavAudioUtils.writeWavFile(outputFile, silence, WavAudioUtils.TARGET_SAMPLE_RATE, 1)
            return@withContext Result.success(outputFile)
        }

        if (style == MusicStyle.AI_CUSTOM && useAiWhenAvailable) {
            try {
                val prompt = customPrompt?.takeIf { it.isNotBlank() }
                    ?: "Warm uplifting acoustic instrumental background loop for a vertical story video"
                val response = withTimeout(45_000L) {
                    lyriaModel.generateContent(prompt)
                }
                val audioPart = response.candidates.firstOrNull()
                    ?.content?.parts
                    ?.filterIsInstance<InlineDataPart>()
                    ?.firstOrNull { it.mimeType.startsWith("audio/") }
                if (audioPart != null) {
                    val tmp = File(context.cacheDir, "lyria_${System.currentTimeMillis()}.bin")
                    tmp.writeBytes(audioPart.inlineData)
                    val pcm = WavAudioUtils.decodeAudioFileTo44kMonoPcm(tmp)
                    tmp.delete()
                    if (pcm.isNotEmpty()) {
                        val looped = WavAudioUtils.loopOrTrimPcm(pcm, durationMs)
                        WavAudioUtils.writeWavFile(outputFile, looped, WavAudioUtils.TARGET_SAMPLE_RATE, 1)
                        return@withContext Result.success(outputFile)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Lyria AI music generation unavailable; returning failure", e)
                return@withContext Result.failure(e)
            }
        }

        val pcm = synthesizeProceduralTrackPcm(style, durationMs.coerceAtLeast(3000L))
        WavAudioUtils.writeWavFile(outputFile, pcm, WavAudioUtils.TARGET_SAMPLE_RATE, 1)
        Result.success(outputFile)
    }

    private fun synthesizeProceduralTrackPcm(style: MusicStyle, durationMs: Long): ByteArray {
        val sr = WavAudioUtils.TARGET_SAMPLE_RATE
        val totalSamples = ((durationMs * sr) / 1000L).toInt().coerceAtLeast(sr)
        val samples = ShortArray(totalSamples)

        when (style) {
            MusicStyle.BIRTHDAY -> {
                // Warm celebratory music-box melody & gentle major chords (C - G - F - C)
                val melody = doubleArrayOf(
                    261.63, 261.63, 293.66, 261.63, 349.23, 329.63,
                    261.63, 261.63, 293.66, 261.63, 392.00, 349.23,
                    261.63, 523.25, 440.00, 349.23, 329.63, 293.66
                )
                val stepSec = 0.42
                for (i in 0 until totalSamples) {
                    val t = i.toDouble() / sr
                    val noteIdx = ((t / stepSec).toInt()) % melody.size
                    val noteT = t % stepSec
                    val freq = melody[noteIdx]
                    val env = exp(-noteT * 5.2) * (1.0 - exp(-noteT * 80.0))
                    val pad = 0.22 * sin(2.0 * PI * 130.81 * t) + 0.16 * sin(2.0 * PI * 196.00 * t)
                    val bell = 0.55 * sin(2.0 * PI * freq * t) + 0.22 * sin(2.0 * PI * freq * 2.0 * t)
                    val value = (bell * env + pad * 0.4) * 0.42
                    samples[i] = (value * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort()
                }
            }
            MusicStyle.CELEBRATION, MusicStyle.AI_CUSTOM -> {
                // Upbeat festive marimba & warm synth chord groove
                val arp = doubleArrayOf(329.63, 392.00, 493.88, 587.33, 493.88, 392.00, 349.23, 440.00)
                val stepSec = 0.24
                for (i in 0 until totalSamples) {
                    val t = i.toDouble() / sr
                    val beatT = t % (stepSec * 2.0)
                    val noteIdx = ((t / stepSec).toInt()) % arp.size
                    val noteT = t % stepSec
                    val f = arp[noteIdx]
                    val marimba = sin(2.0 * PI * f * t) * exp(-noteT * 9.0)
                    val bass = sin(2.0 * PI * 98.0 * t) * exp(-beatT * 4.0) * 0.45
                    val pad = (sin(2.0 * PI * 196.0 * t) + sin(2.0 * PI * 246.94 * t)) * 0.14
                    val value = (marimba * 0.55 + bass + pad) * 0.46
                    samples[i] = (value * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort()
                }
            }
            MusicStyle.NEWS -> {
                // Sober, discreet newsroom pulse & low atmospheric bed
                val pulseStep = 0.50
                for (i in 0 until totalSamples) {
                    val t = i.toDouble() / sr
                    val pT = t % pulseStep
                    val tick = sin(2.0 * PI * 440.0 * t) * exp(-pT * 18.0) * 0.22
                    val lowPulse = sin(2.0 * PI * 110.0 * t) * (0.65 + 0.35 * sin(2.0 * PI * 1.0 * t)) * 0.32
                    val fifth = sin(2.0 * PI * 164.81 * t) * 0.14
                    val value = (tick + lowPulse + fifth) * 0.34
                    samples[i] = (value * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort()
                }
            }
            MusicStyle.NONE -> Unit
        }

        val bytes = ByteArray(totalSamples * 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)
        return bytes
    }
}

object WavAudioUtils {
    const val TARGET_SAMPLE_RATE = 44100

    fun silencePcm(durationMs: Long): ByteArray {
        val sampleCount = ((durationMs.coerceAtLeast(0L) * TARGET_SAMPLE_RATE) / 1000L).toInt()
        return ByteArray(sampleCount * 2)
    }

    fun writeWavFile(file: File, pcmBytes: ByteArray, sampleRate: Int, channels: Int) {
        file.parentFile?.mkdirs()
        val byteRate = sampleRate * channels * 2
        val totalAudioLen = pcmBytes.size
        val totalDataLen = totalAudioLen + 36
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort((channels * 2).toShort())
            putShort(16) // bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(totalAudioLen)
        }.array()

        FileOutputStream(file).use { out ->
            out.write(header)
            out.write(pcmBytes)
        }
    }

    fun readWavPcm44kMono(file: File): ByteArray {
        if (!file.exists() || file.length() <= 44) return ByteArray(0)
        val all = file.readBytes()
        if (all.size <= 44 || String(all, 0, 4) != "RIFF") {
            return decodeAudioFileTo44kMonoPcm(file)
        }
        val channels = ((all[22].toInt() and 0xFF) or ((all[23].toInt() and 0xFF) shl 8)).coerceAtLeast(1)
        val sampleRate = ((all[24].toInt() and 0xFF) or
            ((all[25].toInt() and 0xFF) shl 8) or
            ((all[26].toInt() and 0xFF) shl 16) or
            ((all[27].toInt() and 0xFF) shl 24)).coerceAtLeast(8000)

        var dataOffset = 12
        var dataSize = all.size - 44
        while (dataOffset + 8 < all.size) {
            val chunkId = String(all, dataOffset, 4)
            val chunkSize = (all[dataOffset + 4].toInt() and 0xFF) or
                ((all[dataOffset + 5].toInt() and 0xFF) shl 8) or
                ((all[dataOffset + 6].toInt() and 0xFF) shl 16) or
                ((all[dataOffset + 7].toInt() and 0xFF) shl 24)
            if (chunkId == "data") {
                dataOffset += 8
                dataSize = chunkSize.coerceAtMost(all.size - dataOffset)
                break
            }
            dataOffset += 8 + chunkSize.coerceAtLeast(0)
        }
        if (dataOffset >= all.size) return ByteArray(0)
        val rawPcm = all.copyOfRange(dataOffset, (dataOffset + dataSize).coerceAtMost(all.size))
        return resamplePcmTo44kMono(rawPcm, sampleRate, channels)
    }

    fun decodeAudioFileTo44kMonoPcm(file: File): ByteArray {
        if (!file.exists()) return ByteArray(0)
        // Fast path if already WAV
        val head = file.inputStream().use { it.readNBytes(4) }
        if (head.size == 4 && String(head) == "RIFF") {
            return readWavPcm44kMono(file)
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    format = f
                    break
                }
            }
            if (audioTrack < 0 || format == null) return ByteArray(0)
            extractor.selectTrack(audioTrack)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return ByteArray(0)
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val outStream = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val read = extractor.readSampleData(buf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            outBuf.get(chunk)
                            outStream.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            resamplePcmTo44kMono(outStream.toByteArray(), sampleRate, channels)
        } catch (e: Exception) {
            Log.e(TAG, "decodeAudioFileTo44kMonoPcm failed for ${file.name}", e)
            ByteArray(0)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    fun resamplePcmTo44kMono(pcm: ByteArray, srcRate: Int, srcChannels: Int): ByteArray {
        val validSamples = (pcm.size / 2) / srcChannels.coerceAtLeast(1)
        if (validSamples <= 0) return ByteArray(0)

        val monoSrc = ShortArray(validSamples)
        val bb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until validSamples) {
            var sum = 0
            for (c in 0 until srcChannels) {
                sum += bb.short.toInt()
            }
            monoSrc[i] = (sum / srcChannels).coerceIn(-32767, 32767).toShort()
        }

        if (srcRate == TARGET_SAMPLE_RATE) {
            val out = ByteArray(monoSrc.size * 2)
            ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(monoSrc)
            return out
        }

        val ratio = srcRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        val dstCount = ((validSamples / ratio).toInt()).coerceAtLeast(1)
        val dst = ShortArray(dstCount)
        for (i in 0 until dstCount) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, validSamples - 1)
            val idx1 = (idx0 + 1).coerceIn(0, validSamples - 1)
            val frac = srcPos - idx0
            val interp = monoSrc[idx0] * (1.0 - frac) + monoSrc[idx1] * frac
            dst[i] = interp.roundToInt().coerceIn(-32767, 32767).toShort()
        }
        val out = ByteArray(dst.size * 2)
        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(dst)
        return out
    }

    fun fitPcmToDuration(pcm: ByteArray, targetDurationMs: Long): ByteArray {
        val targetSamples = ((targetDurationMs.coerceAtLeast(200L) * TARGET_SAMPLE_RATE) / 1000L).toInt()
        val srcSamples = pcm.size / 2
        if (srcSamples <= 0) return ByteArray(targetSamples * 2)
        val out = ByteArray(targetSamples * 2)
        val copyLen = minOf(out.size, pcm.size)
        System.arraycopy(pcm, 0, out, 0, copyLen)
        return out
    }

    fun loopOrTrimPcm(pcm: ByteArray, targetDurationMs: Long): ByteArray {
        val targetBytes = (((targetDurationMs.coerceAtLeast(200L) * TARGET_SAMPLE_RATE) / 1000L).toInt()) * 2
        if (pcm.isEmpty()) return ByteArray(targetBytes)
        val out = ByteArray(targetBytes)
        var offset = 0
        while (offset < targetBytes) {
            val len = minOf(pcm.size, targetBytes - offset)
            System.arraycopy(pcm, 0, out, offset, len)
            offset += len
        }
        return out
    }

    fun insertPhrasePausePadding(pcm: ByteArray, phrasePauseSec: Float): ByteArray {
        // Lightly preserves natural phrasing without distorting pitch
        if (phrasePauseSec <= 0.1f) return pcm
        val extraTailMs = (phrasePauseSec * 250f).toLong().coerceIn(0L, 400L)
        return pcm + silencePcm(extraTailMs)
    }

    /**
     * Mixes voice track and music track with smooth envelope-following auto-ducking.
     */
    fun mixVoiceAndMusic(
        voicePcm: ByteArray,
        musicPcm: ByteArray?,
        settings: AudioSettings
    ): ByteArray {
        val sampleCount = voicePcm.size / 2
        if (sampleCount <= 0) return ByteArray(0)

        val voiceShorts = ShortArray(sampleCount)
        ByteBuffer.wrap(voicePcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(voiceShorts)

        val musicShorts = if (musicPcm != null && musicPcm.size >= 2 && settings.musicStyle != MusicStyle.NONE) {
            val looped = loopOrTrimPcm(musicPcm, (sampleCount * 1000L) / TARGET_SAMPLE_RATE + 100L)
            ShortArray(sampleCount).also { arr ->
                ByteBuffer.wrap(looped, 0, sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(arr)
            }
        } else null

        val vGain = settings.voiceVolume.coerceIn(0f, 1.5f)
        val mBaseGain = settings.musicVolume.coerceIn(0f, 1.0f)

        val out = ShortArray(sampleCount)
        var speechEnvelope = 0f

        for (i in 0 until sampleCount) {
            val v = voiceShorts[i]
            val vAbs = abs(v.toInt()) / 32767f
            // Fast attack, smooth release envelope detector for narrator speech
            speechEnvelope = if (vAbs > speechEnvelope) {
                speechEnvelope * 0.96f + vAbs * 0.04f
            } else {
                speechEnvelope * 0.9992f + vAbs * 0.0008f
            }

            val duckFactor = if (settings.autoDucking && speechEnvelope > 0.025f) {
                0.22f
            } else {
                1.0f
            }

            val musicSample = if (musicShorts != null) {
                musicShorts[i] * mBaseGain * duckFactor
            } else 0f

            val mixed = (v * vGain) + musicSample
            out[i] = mixed.roundToInt().coerceIn(-32767, 32767).toShort()
        }

        val outBytes = ByteArray(sampleCount * 2)
        ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(out)
        return outBytes
    }
}
