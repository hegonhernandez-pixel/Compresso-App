package com.example.domain.sync

import com.example.domain.model.AudioSettings
import com.example.domain.model.StoryProject
import com.example.domain.model.StoryScene
import com.example.domain.model.SubtitleBlock
import com.example.domain.model.SubtitleSettings
import com.example.domain.model.VoiceProfile
import kotlin.math.max
import kotlin.math.roundToLong

object TimelineSyncEngine {

    private const val MIN_SCENE_DURATION_MS = 1800L
    private const val WORDS_PER_SECOND_BASE = 2.35f

    /**
     * Estimates speech duration (excluding trailing scene silence) in milliseconds
     * for a single scene based on word count, punctuation pauses, speed, or user recording.
     */
    fun estimateSpeechDurationMs(
        scene: StoryScene,
        audioSettings: AudioSettings
    ): Long {
        if (audioSettings.voiceProfile == VoiceProfile.USER_RECORDING) {
            if (scene.recordedAudioDurationMs > 0L) {
                return scene.recordedAudioDurationMs
            }
            if (audioSettings.userRecordingDurationMs > 0L) {
                return 0L // Caller distributes global recording proportionally
            }
        }

        val text = scene.narrationText.trim()
        if (text.isEmpty()) return 2500L

        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        val phraseBreaks = Regex("[.,;!?]+").findAll(text).count().coerceAtLeast(1) - 1
        val speed = audioSettings.voiceSpeed.coerceIn(0.6f, 1.8f)

        val spokenSec = (words.size / (WORDS_PER_SECOND_BASE * speed))
        val pauseSec = phraseBreaks * (audioSettings.phrasePauseSec / speed)
        val totalMs = ((spokenSec + pauseSec) * 1000f).roundToLong()
        return totalMs.coerceAtLeast(1500L)
    }

    /**
     * Splits a scene's narration text into timed subtitle blocks synchronized with
     * the scene's active speech window and SubtitleSettings.
     */
    fun generateSubtitleBlocks(
        narrationText: String,
        sceneDurationMs: Long,
        settings: SubtitleSettings,
        trailingSilenceMs: Long = 0L
    ): List<SubtitleBlock> {
        val clean = narrationText.trim()
        if (clean.isEmpty()) return emptyList()

        val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()

        val maxWords = settings.maxWordsPerBlock.coerceIn(1, 20)
        val maxLines = settings.maxLines.coerceIn(1, 4)

        val chunks = mutableListOf<String>()
        var index = 0
        while (index < words.size) {
            val end = (index + maxWords).coerceAtMost(words.size)
            val slice = words.subList(index, end)
            chunks.add(wrapWordsIntoLines(slice, maxLines))
            index = end
        }

        if (chunks.isEmpty()) return emptyList()

        val activeWindowMs = (sceneDurationMs - trailingSilenceMs)
            .coerceAtLeast((sceneDurationMs * 0.8f).roundToLong())
            .coerceAtLeast(1000L)

        val requestedGapMs = (settings.blockGapSec * 1000f).roundToLong().coerceAtLeast(0L)
        val requestedBlockMs = (settings.blockDurationSec * 1000f).roundToLong().coerceAtLeast(600L)

        val totalGapBudget = requestedGapMs * (chunks.size - 1)
        val availableForBlocks = (activeWindowMs - totalGapBudget).coerceAtLeast(chunks.size * 500L)

        val weights = chunks.map { chunk ->
            chunk.split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(1)
        }
        val totalWeight = weights.sum().coerceAtLeast(1)

        // Blend requested block duration with proportional available time so subtitles stay inside the scene
        val totalRequestedDuration = chunks.size * requestedBlockMs
        val scale = if (totalRequestedDuration > availableForBlocks) {
            availableForBlocks.toFloat() / totalRequestedDuration.toFloat()
        } else {
            1.0f
        }

        val effectiveGapMs = if (chunks.size > 1 && totalGapBudget < availableForBlocks / 2) {
            requestedGapMs
        } else if (chunks.size > 1) {
            (activeWindowMs / (chunks.size * 6L)).coerceAtMost(requestedGapMs)
        } else {
            0L
        }

        val blocks = mutableListOf<SubtitleBlock>()
        var cursorMs = 0L

        chunks.forEachIndexed { i, chunkText ->
            val weightShare = ((availableForBlocks * weights[i]) / totalWeight.toFloat()).roundToLong()
            val targetDuration = (requestedBlockMs * scale).roundToLong()
            val blockDuration = if (totalRequestedDuration <= activeWindowMs - (effectiveGapMs * (chunks.size - 1))) {
                // Fit nicely across the speech window weighted by words, bounded near targetDuration
                max(650L, ((weightShare + targetDuration) / 2L))
            } else {
                max(500L, weightShare)
            }

            val start = cursorMs.coerceAtMost(sceneDurationMs - 400L).coerceAtLeast(0L)
            val end = if (i == chunks.lastIndex) {
                (start + blockDuration).coerceAtMost(activeWindowMs).coerceAtLeast(start + 400L)
            } else {
                (start + blockDuration).coerceAtMost(sceneDurationMs - 200L)
            }

            blocks.add(
                SubtitleBlock(
                    text = chunkText,
                    startMs = start,
                    endMs = end.coerceAtMost(sceneDurationMs)
                )
            )
            cursorMs = end + effectiveGapMs
        }

        return blocks
    }

    private fun wrapWordsIntoLines(words: List<String>, maxLines: Int): String {
        if (maxLines <= 1 || words.size <= 1) return words.joinToString(" ")
        val lines = mutableListOf<String>()
        val perLine = ((words.size + maxLines - 1) / maxLines).coerceAtLeast(1)
        var i = 0
        while (i < words.size && lines.size < maxLines) {
            val remainingLines = maxLines - lines.size
            if (remainingLines == 1) {
                lines.add(words.subList(i, words.size).joinToString(" "))
                break
            } else {
                val end = (i + perLine).coerceAtMost(words.size)
                lines.add(words.subList(i, end).joinToString(" "))
                i = end
            }
        }
        return lines.joinToString("\n")
    }

    /**
     * Recomputes every scene's duration and subtitle blocks whenever voice, speed,
     * target duration, pauses, silence between scenes, or subtitle settings change.
     */
    fun synchronizeProject(project: StoryProject): StoryProject {
        if (project.scenes.isEmpty()) {
            return project.copy(totalDurationMs = 0L)
        }

        val audio = project.audioSettings
        val silenceMs = (audio.sceneSilenceSec * 1000f).roundToLong().coerceAtLeast(0L)

        // 1. Compute base speech duration per scene
        val wordCounts = project.scenes.map { scene ->
            scene.narrationText.trim().split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(4)
        }
        val totalWords = wordCounts.sum().coerceAtLeast(1)

        val useGlobalRecording = audio.voiceProfile == VoiceProfile.USER_RECORDING &&
            audio.userRecordingDurationMs > 0L &&
            project.scenes.all { it.recordedAudioDurationMs <= 0L }

        val baseSpeechDurations = project.scenes.mapIndexed { idx, scene ->
            if (useGlobalRecording) {
                val share = (audio.userRecordingDurationMs * wordCounts[idx]) / totalWords.toFloat()
                share.roundToLong().coerceAtLeast(1500L)
            } else {
                estimateSpeechDurationMs(scene, audio)
            }
        }

        // 2. Apply target narration duration scaling if user selected a target > 0
        val targetTotalMs = (audio.targetDurationSec * 1000f).roundToLong()
        val totalSilenceMs = silenceMs * project.scenes.size
        val scaledSpeechDurations = if (targetTotalMs > 0L) {
            val targetSpeechPool = (targetTotalMs - totalSilenceMs)
                .coerceAtLeast(project.scenes.size * 1200L)
            val currentSpeechSum = baseSpeechDurations.sum().coerceAtLeast(1L)
            val ratio = targetSpeechPool.toFloat() / currentSpeechSum.toFloat()
            baseSpeechDurations.map { (it * ratio).roundToLong().coerceAtLeast(1200L) }
        } else {
            baseSpeechDurations
        }

        // 3. Build updated scenes with synchronized subtitle blocks
        val syncedScenes = project.scenes.mapIndexed { index, scene ->
            val speechMs = scaledSpeechDurations[index]
            val sceneSilence = if (index == project.scenes.lastIndex) {
                (silenceMs / 2L).coerceAtLeast(250L)
            } else {
                silenceMs
            }
            val totalSceneMs = (speechMs + sceneSilence).coerceAtLeast(MIN_SCENE_DURATION_MS)
            val effectiveSubtitleSettings = scene.subtitleOverride ?: project.subtitleSettings
            val blocks = generateSubtitleBlocks(
                narrationText = scene.narrationText,
                sceneDurationMs = totalSceneMs,
                settings = effectiveSubtitleSettings,
                trailingSilenceMs = sceneSilence
            )
            scene.copy(
                orderIndex = index,
                durationMs = totalSceneMs,
                subtitleBlocks = blocks
            )
        }

        val totalDuration = syncedScenes.sumOf { it.durationMs }
        return project.copy(
            scenes = syncedScenes,
            totalDurationMs = totalDuration
        )
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val minutes = totalSec / 60L
        val seconds = totalSec % 60L
        return "%d:%02d".format(minutes, seconds)
    }
}
