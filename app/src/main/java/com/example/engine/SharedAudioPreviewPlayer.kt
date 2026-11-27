package com.example.engine

import android.content.Context
import android.media.MediaPlayer
import android.util.Log
import com.example.domain.model.MusicStyle
import com.example.domain.model.StoryProject
import com.example.domain.model.VoiceProfile
import com.example.domain.sync.TimelineSyncEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

private const val TAG = "SharedAudioPreview"

/**
 * Generates and plays the exact mixed preview WAV (voice + pauses + auto-ducked music)
 * so the in-editor preview matches what AndroidMediaCodecVideoPipeline exports into MP4.
 */
class SharedAudioPreviewPlayer(
    private val context: Context,
    private val voiceEngine: VoiceSynthesisEngine,
    private val musicEngine: MusicEngine
) {
    private var player: MediaPlayer? = null

    suspend fun buildAndPlayPreview(
        project: StoryProject,
        onPreparedDuration: (Long) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        stop()
        try {
            val synced = TimelineSyncEngine.synchronizeProject(project)
            if (synced.scenes.isEmpty()) {
                onError("No hay escenas para previsualizar.")
                return
            }

            val previewFile = withContext(Dispatchers.Default) {
                val outPcm = ByteArrayOutputStream()
                val audioCfg = synced.audioSettings
                val sr = WavAudioUtils.TARGET_SAMPLE_RATE

                val globalUserPcm = if (audioCfg.voiceProfile == VoiceProfile.USER_RECORDING &&
                    !audioCfg.userRecordingPath.isNullOrBlank()
                ) {
                    WavAudioUtils.decodeAudioFileTo44kMonoPcm(File(audioCfg.userRecordingPath))
                } else null

                val useGlobal = globalUserPcm != null && globalUserPcm.isNotEmpty() &&
                    synced.scenes.all { it.recordedAudioPath.isNullOrBlank() }

                var globalOffset = 0
                val tempFiles = mutableListOf<File>()

                try {
                    synced.scenes.forEachIndexed { idx, scene ->
                        val targetBytes = (((scene.durationMs * sr) / 1000L).toInt()) * 2
                        val scenePcm = when {
                            audioCfg.voiceProfile == VoiceProfile.USER_RECORDING && !scene.recordedAudioPath.isNullOrBlank() -> {
                                val decoded = WavAudioUtils.decodeAudioFileTo44kMonoPcm(File(scene.recordedAudioPath))
                                WavAudioUtils.fitPcmToDuration(decoded, scene.durationMs)
                            }
                            useGlobal && globalUserPcm != null -> {
                                val remaining = (globalUserPcm.size - globalOffset).coerceAtLeast(0)
                                val silenceTail = if (idx == synced.scenes.lastIndex) {
                                    (audioCfg.sceneSilenceSec * 500f).toLong()
                                } else {
                                    (audioCfg.sceneSilenceSec * 1000f).toLong()
                                }
                                val speechBytes = (((scene.durationMs - silenceTail).coerceAtLeast(600L) * sr) / 1000L).toInt() * 2
                                val sliceLen = minOf(remaining, speechBytes)
                                ByteArray(targetBytes).also { buf ->
                                    if (sliceLen > 0) {
                                        System.arraycopy(globalUserPcm, globalOffset, buf, 0, sliceLen)
                                        globalOffset += sliceLen
                                    }
                                }
                            }
                            else -> {
                                val tmpWav = File(context.cacheDir, "prev_v_${idx}_${System.currentTimeMillis()}.wav")
                                tempFiles.add(tmpWav)
                                voiceEngine.synthesizeSpeechToWav(
                                    text = scene.narrationText,
                                    profile = audioCfg.voiceProfile,
                                    speed = audioCfg.voiceSpeed,
                                    phrasePauseSec = audioCfg.phrasePauseSec,
                                    outputFile = tmpWav,
                                    useAiWhenAvailable = false // Fast responsive on-device preview
                                )
                                val decoded = WavAudioUtils.readWavPcm44kMono(tmpWav)
                                WavAudioUtils.fitPcmToDuration(decoded, scene.durationMs)
                            }
                        }
                        outPcm.write(scenePcm)
                    }

                    val voicePcm = outPcm.toByteArray()
                    val musicPcm = when {
                        audioCfg.musicStyle == MusicStyle.NONE -> null
                        audioCfg.musicStyle == MusicStyle.AI_CUSTOM && !audioCfg.customMusicPath.isNullOrBlank() -> {
                            WavAudioUtils.decodeAudioFileTo44kMonoPcm(File(audioCfg.customMusicPath))
                        }
                        else -> {
                            val tmpMusic = File(context.cacheDir, "prev_m_${System.currentTimeMillis()}.wav")
                            tempFiles.add(tmpMusic)
                            musicEngine.generateTrackWav(audioCfg.musicStyle, synced.totalDurationMs, tmpMusic)
                            WavAudioUtils.readWavPcm44kMono(tmpMusic)
                        }
                    }

                    val mixed = WavAudioUtils.mixVoiceAndMusic(voicePcm, musicPcm, audioCfg)
                    val outFile = File(context.cacheDir, "story_preview_mix.wav")
                    WavAudioUtils.writeWavFile(outFile, mixed, sr, 1)
                    outFile
                } finally {
                    tempFiles.forEach { runCatching { it.delete() } }
                }
            }

            withContext(Dispatchers.Main) {
                player = MediaPlayer().apply {
                    setDataSource(previewFile.absolutePath)
                    setOnCompletionListener { onCompleted() }
                    setOnErrorListener { _, _, _ ->
                        onCompleted()
                        true
                    }
                    prepare()
                    onPreparedDuration(synced.totalDurationMs)
                    start()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Preview playback failed", e)
            onError(e.localizedMessage ?: "No se pudo reproducir la vista previa.")
        }
    }

    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
    }
}
