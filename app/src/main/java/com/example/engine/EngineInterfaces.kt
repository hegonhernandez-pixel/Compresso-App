package com.example.engine

import android.graphics.Bitmap
import com.example.domain.model.GroundingSource
import com.example.domain.model.MusicStyle
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject
import com.example.domain.model.VoiceProfile
import java.io.File

data class PlannedScene(
    val title: String,
    val narrationText: String,
    val mediaIndex: Int? = null,
    val visualPrompt: String? = null
)

data class StoryPlanResult(
    val title: String,
    val fullScript: String,
    val scenes: List<PlannedScene>,
    val assistantMessage: String,
    val sources: List<GroundingSource> = emptyList(),
    val usedOfflineFallback: Boolean = false
)

data class VideoExportResult(
    val outputFile: File,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long
)

interface StoryChatEngine {
    suspend fun proposeScriptAndScenes(
        project: StoryProject,
        userMessage: String,
        useAiWhenAvailable: Boolean
    ): Result<StoryPlanResult>

    suspend fun analyzeImage(
        bitmap: Bitmap,
        mode: StoryMode
    ): Result<String>

    suspend fun factCheckReport(
        query: String
    ): Result<Pair<String, List<GroundingSource>>>
}

interface ImageMediaEngine {
    suspend fun generateImageFromPrompt(prompt: String): Result<Bitmap>
    suspend fun transformPhoto(source: Bitmap, instruction: String): Result<Bitmap>
    suspend fun animateImageToVideo(
        source: Bitmap,
        prompt: String,
        outputFile: File
    ): Result<File>
}

interface VoiceSynthesisEngine {
    fun getAvailableProfiles(): List<VoiceProfile>
    suspend fun previewVoiceSample(profile: VoiceProfile, speed: Float, sampleText: String): Result<Unit>
    suspend fun synthesizeSpeechToWav(
        text: String,
        profile: VoiceProfile,
        speed: Float,
        phrasePauseSec: Float,
        outputFile: File,
        useAiWhenAvailable: Boolean = true
    ): Result<File>
    fun stopPreview()
}

interface MusicEngine {
    suspend fun generateTrackWav(
        style: MusicStyle,
        durationMs: Long,
        outputFile: File,
        customPrompt: String? = null,
        useAiWhenAvailable: Boolean = false
    ): Result<File>
}

/**
 * Replaceable video assembly contract.
 * Currently backed by AndroidMediaCodecVideoPipeline; designed so a native C++/Vulkan
 * CompressOS pipeline can drop in without altering UI or domain code.
 */
interface VideoAssemblyPipeline {
    val engineName: String
    suspend fun buildVerticalVideo(
        project: StoryProject,
        outputFile: File,
        onProgress: (progress: Float, stepLabel: String) -> Unit
    ): Result<VideoExportResult>
}
