package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import com.example.domain.model.MusicStyle
import com.example.domain.model.ReportRenderLayout
import com.example.domain.model.SceneMediaType
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject
import com.example.domain.model.StoryScene
import com.example.domain.model.SubtitleSettings
import com.example.domain.model.VoiceProfile
import com.example.domain.sync.TimelineSyncEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

private const val TAG = "MediaCodecVideoPipeline"

class AndroidMediaCodecVideoPipeline(
    private val context: Context,
    private val voiceEngine: VoiceSynthesisEngine,
    private val musicEngine: MusicEngine
) : VideoAssemblyPipeline {

    override val engineName: String = "Android MediaCodec 9:16 Pipeline"

    companion object {
        const val WIDTH = 720
        const val HEIGHT = 1280
        const val FPS = 24
        const val VIDEO_BITRATE = 2_600_000
        const val AUDIO_SAMPLE_RATE = WavAudioUtils.TARGET_SAMPLE_RATE
        const val AUDIO_BITRATE = 128_000
    }

    override suspend fun buildVerticalVideo(
        project: StoryProject,
        outputFile: File,
        onProgress: (Float, String) -> Unit
    ): Result<VideoExportResult> = withContext(Dispatchers.Default) {
        val synced = TimelineSyncEngine.synchronizeProject(project)
        if (synced.scenes.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Agrega al menos una escena antes de construir el video."))
        }

        val tempFiles = mutableListOf<File>()
        try {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            onProgress(0.08f, "Preparando narración de voz...")
            val mixedPcm = prepareMasterAudioPcm(synced, tempFiles, onProgress)

            onProgress(0.30f, "Inicializando codificador vertical 9:16...")
            val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val audioFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                AUDIO_SAMPLE_RATE,
                1
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32768)
            }

            val videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = videoEncoder.createInputSurface()
            videoEncoder.start()

            val audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            audioEncoder.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            audioEncoder.start()

            val muxerLock = Any()
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var muxerStartedFlag = false
            val muxerReady = CompletableDeferred<Unit>()

            fun maybeStartMuxer() {
                synchronized(muxerLock) {
                    if (!muxerStartedFlag && videoTrackIndex >= 0 && audioTrackIndex >= 0) {
                        muxer.start()
                        muxerStartedFlag = true
                        muxerReady.complete(Unit)
                    }
                }
            }

            coroutineScope {
                val videoJob = async(Dispatchers.Default) {
                    encodeVideoTrack(
                        project = synced,
                        encoder = videoEncoder,
                        inputSurface = inputSurface,
                        muxer = muxer,
                        muxerLock = muxerLock,
                        muxerReady = muxerReady,
                        onFormatReady = { fmt ->
                            synchronized(muxerLock) {
                                videoTrackIndex = muxer.addTrack(fmt)
                            }
                            maybeStartMuxer()
                            videoTrackIndex
                        },
                        onProgress = { videoFrac ->
                            onProgress(0.32f + videoFrac * 0.60f, "Renderizando escenas y subtítulos...")
                        }
                    )
                }

                val audioJob = async(Dispatchers.Default) {
                    encodeAudioTrack(
                        pcmBytes = mixedPcm,
                        encoder = audioEncoder,
                        muxer = muxer,
                        muxerLock = muxerLock,
                        muxerReady = muxerReady,
                        onFormatReady = { fmt ->
                            synchronized(muxerLock) {
                                audioTrackIndex = muxer.addTrack(fmt)
                            }
                            maybeStartMuxer()
                            audioTrackIndex
                        }
                    )
                }

                videoJob.await()
                audioJob.await()
            }

            onProgress(0.96f, "Finalizando archivo MP4...")
            runCatching { videoEncoder.stop() }
            runCatching { videoEncoder.release() }
            runCatching { inputSurface.release() }
            runCatching { audioEncoder.stop() }
            runCatching { audioEncoder.release() }
            if (muxerStartedFlag) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }

            if (!outputFile.exists() || outputFile.length() < 1024L) {
                return@withContext Result.failure(IllegalStateException("El archivo MP4 resultante está vacío."))
            }

            onProgress(1.0f, "¡Video listo!")
            Result.success(
                VideoExportResult(
                    outputFile = outputFile,
                    durationMs = synced.totalDurationMs,
                    width = WIDTH,
                    height = HEIGHT,
                    fileSizeBytes = outputFile.length()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "MP4 build failed", e)
            Result.failure(e)
        } finally {
            tempFiles.forEach { runCatching { it.delete() } }
        }
    }

    private suspend fun prepareMasterAudioPcm(
        project: StoryProject,
        tempFiles: MutableList<File>,
        onProgress: (Float, String) -> Unit
    ): ByteArray {
        val voiceOut = ByteArrayOutputStream()
        val audioCfg = project.audioSettings

        val globalUserPcm = if (audioCfg.voiceProfile == VoiceProfile.USER_RECORDING &&
            !audioCfg.userRecordingPath.isNullOrBlank()
        ) {
            WavAudioUtils.decodeAudioFileTo44kMonoPcm(File(audioCfg.userRecordingPath))
        } else null

        val useGlobalRecording = globalUserPcm != null && globalUserPcm.isNotEmpty() &&
            project.scenes.all { it.recordedAudioPath.isNullOrBlank() }

        var globalOffsetBytes = 0

        project.scenes.forEachIndexed { index, scene ->
            val targetScenePcmBytes = (((scene.durationMs * AUDIO_SAMPLE_RATE) / 1000L).toInt()) * 2
            val sceneVoicePcm = when {
                audioCfg.voiceProfile == VoiceProfile.USER_RECORDING && !scene.recordedAudioPath.isNullOrBlank() -> {
                    val decoded = WavAudioUtils.decodeAudioFileTo44kMonoPcm(File(scene.recordedAudioPath))
                    WavAudioUtils.fitPcmToDuration(decoded, scene.durationMs)
                }
                useGlobalRecording && globalUserPcm != null -> {
                    val remaining = (globalUserPcm.size - globalOffsetBytes).coerceAtLeast(0)
                    val silenceTailMs = if (index == project.scenes.lastIndex) {
                        (audioCfg.sceneSilenceSec * 500f).toLong()
                    } else {
                        (audioCfg.sceneSilenceSec * 1000f).toLong()
                    }
                    val speechBytes = (((scene.durationMs - silenceTailMs).coerceAtLeast(600L) * AUDIO_SAMPLE_RATE) / 1000L).toInt() * 2
                    val sliceLen = minOf(remaining, speechBytes)
                    val out = ByteArray(targetScenePcmBytes)
                    if (sliceLen > 0) {
                        System.arraycopy(globalUserPcm, globalOffsetBytes, out, 0, sliceLen)
                        globalOffsetBytes += sliceLen
                    }
                    out
                }
                else -> {
                    val tmpWav = File(context.cacheDir, "scene_voice_${scene.id}_${System.currentTimeMillis()}.wav")
                    tempFiles.add(tmpWav)
                    voiceEngine.synthesizeSpeechToWav(
                        text = scene.narrationText,
                        profile = audioCfg.voiceProfile,
                        speed = audioCfg.voiceSpeed,
                        phrasePauseSec = audioCfg.phrasePauseSec,
                        outputFile = tmpWav,
                        useAiWhenAvailable = true
                    )
                    val decoded = WavAudioUtils.readWavPcm44kMono(tmpWav)
                    WavAudioUtils.fitPcmToDuration(decoded, scene.durationMs)
                }
            }
            voiceOut.write(sceneVoicePcm)
        }

        val fullVoicePcm = voiceOut.toByteArray()

        onProgress(0.22f, "Mezclando música y nivelación automática...")
        val musicPcm = when {
            audioCfg.musicStyle == MusicStyle.NONE -> null
            audioCfg.musicStyle == MusicStyle.AI_CUSTOM && !audioCfg.customMusicPath.isNullOrBlank() -> {
                WavAudioUtils.decodeAudioFileTo44kMonoPcm(File(audioCfg.customMusicPath))
            }
            else -> {
                val tmpMusic = File(context.cacheDir, "bgm_${System.currentTimeMillis()}.wav")
                tempFiles.add(tmpMusic)
                musicEngine.generateTrackWav(
                    style = audioCfg.musicStyle,
                    durationMs = project.totalDurationMs,
                    outputFile = tmpMusic,
                    useAiWhenAvailable = false
                )
                WavAudioUtils.readWavPcm44kMono(tmpMusic)
            }
        }

        return WavAudioUtils.mixVoiceAndMusic(fullVoicePcm, musicPcm, audioCfg)
    }

    private suspend fun encodeVideoTrack(
        project: StoryProject,
        encoder: MediaCodec,
        inputSurface: android.view.Surface,
        muxer: MediaMuxer,
        muxerLock: Any,
        muxerReady: CompletableDeferred<Unit>,
        onFormatReady: (MediaFormat) -> Int,
        onProgress: (Float) -> Unit
    ) {
        val frameDurationUs = 1_000_000L / FPS
        val totalFrames = project.scenes.sumOf {
            ((it.durationMs * FPS) / 1000L).toInt().coerceAtLeast(1)
        }.coerceAtLeast(1)

        var renderedFrames = 0
        var emittedFrames = 0L
        var trackIndex = -1
        var lastPtsUs = -1L

        val renderer = FrameCanvasRenderer()

        suspend fun drainEncoder(endOfStream: Boolean) {
            val info = MediaCodec.BufferInfo()
            while (true) {
                val idx = encoder.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
                when {
                    idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream) break
                    }
                    idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = onFormatReady(encoder.outputFormat)
                    }
                    idx >= 0 -> {
                        val buf = encoder.getOutputBuffer(idx)
                        if (buf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            muxerReady.await()
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val pts = maxOf(lastPtsUs + 1L, emittedFrames * frameDurationUs)
                            lastPtsUs = pts
                            info.presentationTimeUs = pts
                            emittedFrames++
                            synchronized(muxerLock) {
                                muxer.writeSampleData(trackIndex, buf, info)
                            }
                        }
                        encoder.releaseOutputBuffer(idx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        for (scene in project.scenes) {
            val sceneFrames = ((scene.durationMs * FPS) / 1000L).toInt().coerceAtLeast(1)
            val isVideoClip = (scene.mediaType == SceneMediaType.VIDEO_CLIP ||
                scene.mediaType == SceneMediaType.AI_ANIMATED_CLIP) &&
                !scene.mediaPath.isNullOrBlank()

            val photoBitmap = if (!isVideoClip) loadBitmapSafely(scene.mediaPath, 1280) else null
            val extraBitmaps = scene.extraMediaPaths
                .take(3)
                .mapNotNull { loadBitmapSafely(it, 1024) }
            val retriever = if (isVideoClip) {
                runCatching {
                    MediaMetadataRetriever().apply { setDataSource(scene.mediaPath) }
                }.getOrNull()
            } else null

            val clipDurationMs = retriever?.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(500L) ?: 3000L

            var cachedClipFrame: Bitmap? = null
            var lastSampleStep = -1

            try {
                for (f in 0 until sceneFrames) {
                    val progressFraction = f.toFloat() / sceneFrames.toFloat()
                    val sceneLocalMs = (f * 1000L) / FPS

                    val frameBitmap = if (retriever != null) {
                        val sampleStep = (f / 2)
                        if (sampleStep != lastSampleStep || cachedClipFrame == null) {
                            lastSampleStep = sampleStep
                            val clipTimeUs = ((sceneLocalMs % clipDurationMs) * 1000L)
                            cachedClipFrame = retriever.getFrameAtTime(
                                clipTimeUs,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                            ) ?: cachedClipFrame
                        }
                        cachedClipFrame
                    } else {
                        photoBitmap
                    }

                    val canvas = inputSurface.lockCanvas(null)
                    try {
                        renderer.drawSceneFrame(
                            canvas = canvas,
                            bitmap = frameBitmap,
                            extraBitmaps = extraBitmaps,
                            scene = scene,
                            mode = project.mode,
                            subtitleSettings = scene.subtitleOverride ?: project.subtitleSettings,
                            sceneProgress = progressFraction,
                            sceneLocalMs = sceneLocalMs
                        )
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }

                    renderedFrames++
                    if (renderedFrames % 4 == 0) {
                        onProgress(renderedFrames.toFloat() / totalFrames.toFloat())
                    }
                    drainEncoder(endOfStream = false)
                }
            } finally {
                runCatching { retriever?.release() }
            }
        }

        encoder.signalEndOfInputStream()
        drainEncoder(endOfStream = true)
    }

    private suspend fun encodeAudioTrack(
        pcmBytes: ByteArray,
        encoder: MediaCodec,
        muxer: MediaMuxer,
        muxerLock: Any,
        muxerReady: CompletableDeferred<Unit>,
        onFormatReady: (MediaFormat) -> Int
    ) {
        val info = MediaCodec.BufferInfo()
        var trackIndex = -1
        var inputOffset = 0
        var samplesFed = 0L
        var inputDone = false
        var outputDone = false
        var lastAudioPtsUs = -1L

        while (!outputDone) {
            if (!inputDone) {
                val inIdx = encoder.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val buf = encoder.getInputBuffer(inIdx)!!
                    buf.clear()
                    val remaining = pcmBytes.size - inputOffset
                    if (remaining <= 0) {
                        val ptsUs = (samplesFed * 1_000_000L) / AUDIO_SAMPLE_RATE
                        encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        val chunkSize = minOf(remaining, buf.capacity())
                        buf.put(pcmBytes, inputOffset, chunkSize)
                        val ptsUs = (samplesFed * 1_000_000L) / AUDIO_SAMPLE_RATE
                        encoder.queueInputBuffer(inIdx, 0, chunkSize, ptsUs, 0)
                        inputOffset += chunkSize
                        samplesFed += (chunkSize / 2L)
                    }
                }
            }

            val outIdx = encoder.dequeueOutputBuffer(info, 10_000L)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    trackIndex = onFormatReady(encoder.outputFormat)
                }
                outIdx >= 0 -> {
                    val outBuf = encoder.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        muxerReady.await()
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        if (info.presentationTimeUs <= lastAudioPtsUs) {
                            info.presentationTimeUs = lastAudioPtsUs + 1L
                        }
                        lastAudioPtsUs = info.presentationTimeUs
                        synchronized(muxerLock) {
                            muxer.writeSampleData(trackIndex, outBuf, info)
                        }
                    }
                    encoder.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }
        }
    }

    private class FrameCanvasRenderer {
        private val bgPaint = Paint().apply { color = Color.rgb(13, 16, 23) }
        private val dividerPaint = Paint().apply { color = Color.rgb(13, 16, 23) }
        private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val topScrimPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, 240f,
                Color.argb(190, 10, 12, 18), Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        private val bottomScrimPaint = Paint().apply {
            shader = LinearGradient(
                0f, HEIGHT - 420f, 0f, HEIGHT.toFloat(),
                Color.TRANSPARENT, Color.argb(220, 10, 12, 18),
                Shader.TileMode.CLAMP
            )
        }
        private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 15, 53, 74)
        }
        private val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(56, 189, 248)
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        private val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(194, 232, 255)
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val subBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(196, 13, 16, 23)
        }
        private val subTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(4f, 0f, 2f, Color.BLACK)
        }

        private fun drawBitmapCroppedIntoRect(
            canvas: Canvas,
            bmp: Bitmap,
            target: RectF,
            zoom: Float
        ) {
            if (bmp.isRecycled) return
            canvas.save()
            canvas.clipRect(target)
            val scale = maxOf(
                target.width() / bmp.width.toFloat(),
                target.height() / bmp.height.toFloat()
            ) * zoom
            val drawW = bmp.width * scale
            val drawH = bmp.height * scale
            val left = target.centerX() - drawW / 2f
            val top = target.centerY() - drawH / 2f
            canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), bitmapPaint)
            canvas.restore()
        }

        fun drawSceneFrame(
            canvas: Canvas,
            bitmap: Bitmap?,
            extraBitmaps: List<Bitmap>,
            scene: StoryScene,
            mode: StoryMode,
            subtitleSettings: SubtitleSettings,
            sceneProgress: Float,
            sceneLocalMs: Long
        ) {
            canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)
            val zoom = 1.0f + (0.06f * sceneProgress)
            val gap = 6f

            if (scene.reportLayout == ReportRenderLayout.VIDEO_PLUS_IMAGE &&
                bitmap != null && !bitmap.isRecycled && extraBitmaps.isNotEmpty()
            ) {
                val topH = HEIGHT * 0.58f - gap / 2f
                val bottomTop = HEIGHT * 0.58f + gap / 2f
                drawBitmapCroppedIntoRect(canvas, bitmap, RectF(0f, 0f, WIDTH.toFloat(), topH), zoom)

                val bottomPanels = extraBitmaps.take(2)
                if (bottomPanels.size == 1) {
                    drawBitmapCroppedIntoRect(
                        canvas,
                        bottomPanels[0],
                        RectF(0f, bottomTop, WIDTH.toFloat(), HEIGHT.toFloat()),
                        1.0f
                    )
                } else {
                    val midX = WIDTH / 2f
                    drawBitmapCroppedIntoRect(
                        canvas,
                        bottomPanels[0],
                        RectF(0f, bottomTop, midX - gap / 2f, HEIGHT.toFloat()),
                        1.0f
                    )
                    drawBitmapCroppedIntoRect(
                        canvas,
                        bottomPanels[1],
                        RectF(midX + gap / 2f, bottomTop, WIDTH.toFloat(), HEIGHT.toFloat()),
                        1.0f
                    )
                }
                canvas.drawRect(0f, topH, WIDTH.toFloat(), bottomTop, dividerPaint)
            } else if (scene.reportLayout == ReportRenderLayout.MULTI_IMAGE_COLLAGE &&
                bitmap != null && !bitmap.isRecycled && extraBitmaps.isNotEmpty()
            ) {
                val panels = (listOf(bitmap) + extraBitmaps).take(4)
                when (panels.size) {
                    2 -> {
                        val midY = HEIGHT / 2f
                        drawBitmapCroppedIntoRect(canvas, panels[0], RectF(0f, 0f, WIDTH.toFloat(), midY - gap / 2f), zoom)
                        drawBitmapCroppedIntoRect(canvas, panels[1], RectF(0f, midY + gap / 2f, WIDTH.toFloat(), HEIGHT.toFloat()), 1.0f)
                    }
                    3 -> {
                        val splitY = HEIGHT * 0.55f
                        val midX = WIDTH / 2f
                        drawBitmapCroppedIntoRect(canvas, panels[0], RectF(0f, 0f, WIDTH.toFloat(), splitY - gap / 2f), zoom)
                        drawBitmapCroppedIntoRect(canvas, panels[1], RectF(0f, splitY + gap / 2f, midX - gap / 2f, HEIGHT.toFloat()), 1.0f)
                        drawBitmapCroppedIntoRect(canvas, panels[2], RectF(midX + gap / 2f, splitY + gap / 2f, WIDTH.toFloat(), HEIGHT.toFloat()), 1.0f)
                    }
                    else -> {
                        val midY = HEIGHT / 2f
                        val midX = WIDTH / 2f
                        drawBitmapCroppedIntoRect(canvas, panels[0], RectF(0f, 0f, midX - gap / 2f, midY - gap / 2f), zoom)
                        drawBitmapCroppedIntoRect(canvas, panels[1], RectF(midX + gap / 2f, 0f, WIDTH.toFloat(), midY - gap / 2f), 1.0f)
                        drawBitmapCroppedIntoRect(canvas, panels[2], RectF(0f, midY + gap / 2f, midX - gap / 2f, HEIGHT.toFloat()), 1.0f)
                        drawBitmapCroppedIntoRect(canvas, panels[3], RectF(midX + gap / 2f, midY + gap / 2f, WIDTH.toFloat(), HEIGHT.toFloat()), 1.0f)
                    }
                }
            } else if (bitmap != null && !bitmap.isRecycled) {
                drawBitmapCroppedIntoRect(canvas, bitmap, RectF(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat()), zoom)
            } else {
                val fallbackPaint = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                        Color.rgb(29, 36, 51), Color.rgb(74, 27, 16),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), fallbackPaint)
            }

            canvas.drawRect(0f, 0f, WIDTH.toFloat(), 240f, topScrimPaint)
            canvas.drawRect(0f, HEIGHT - 420f, WIDTH.toFloat(), HEIGHT.toFloat(), bottomScrimPaint)

            if (mode == StoryMode.REPORT && scene.isAiRecreation) {
                val label = "RECREACIÓN GENERADA POR IA"
                val textWidth = badgeTextPaint.measureText(label)
                val pillRect = RectF(36f, 54f, 36f + textWidth + 36f, 108f)
                canvas.drawRoundRect(pillRect, 14f, 14f, badgeBgPaint)
                canvas.drawRoundRect(pillRect, 14f, 14f, badgeBorderPaint)
                canvas.drawText(label, 54f, 90f, badgeTextPaint)
            } else if (mode == StoryMode.REPORT &&
                scene.reportLayout != ReportRenderLayout.SINGLE &&
                extraBitmaps.isNotEmpty()
            ) {
                val label = if (scene.reportLayout == ReportRenderLayout.VIDEO_PLUS_IMAGE) {
                    "VIDEO + EVIDENCIA"
                } else {
                    "REPORTE ${1 + extraBitmaps.size} IMÁGENES"
                }
                val textWidth = badgeTextPaint.measureText(label)
                val pillRect = RectF(36f, 54f, 36f + textWidth + 36f, 108f)
                canvas.drawRoundRect(pillRect, 14f, 14f, badgeBgPaint)
                canvas.drawRoundRect(pillRect, 14f, 14f, badgeBorderPaint)
                canvas.drawText(label, 54f, 90f, badgeTextPaint)
            }

            val activeBlock = scene.subtitleBlocks.firstOrNull {
                sceneLocalMs in it.startMs..it.endMs
            }
            if (activeBlock != null && activeBlock.text.isNotBlank()) {
                val pxSize = (subtitleSettings.fontSizeSp * 1.95f).coerceIn(28f, 72f)
                subTextPaint.textSize = pxSize
                val maxTextWidth = (WIDTH - 96).coerceAtLeast(300)
                val layout = StaticLayout.Builder.obtain(
                    activeBlock.text,
                    0,
                    activeBlock.text.length,
                    subTextPaint,
                    maxTextWidth
                )
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(6f, 1.05f)
                    .setMaxLines(subtitleSettings.maxLines.coerceIn(1, 4))
                    .build()

                val boxWidth = (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) }
                    ?.plus(56f)?.coerceAtMost(WIDTH - 48f) ?: 400f
                val boxHeight = layout.height + 34f
                val boxLeft = (WIDTH - boxWidth) / 2f
                val boxBottom = HEIGHT - 150f
                val boxTop = boxBottom - boxHeight

                val bgRect = RectF(boxLeft, boxTop, boxLeft + boxWidth, boxBottom)
                canvas.drawRoundRect(bgRect, 18f, 18f, subBoxPaint)

                canvas.save()
                val textLeft = (WIDTH - maxTextWidth) / 2f
                canvas.translate(textLeft, boxTop + 17f)
                layout.draw(canvas)
                canvas.restore()
            }
        }
    }
}
