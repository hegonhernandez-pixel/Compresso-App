package com.example.engine

import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject

/**
 * Deterministic on-device planner that generates a structured, editable script and
 * scene breakdown without requiring network or AI availability.
 */
object OfflineScriptPlanner {

    fun buildPlan(project: StoryProject, userPrompt: String): StoryPlanResult {
        val raw = userPrompt.trim().ifBlank {
            project.rawStoryPrompt.ifBlank {
                "Hoy reunimos nuestros momentos favoritos en una historia especial."
            }
        }

        val sentences = raw
            .split(Regex("(?<=[.!?\\n])\\s+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf(raw) }

        val existingMediaCount = project.scenes.count { !it.mediaPath.isNullOrBlank() }
        val targetSceneCount = maxOf(sentences.size, existingMediaCount.coerceAtLeast(1)).coerceIn(1, 8)

        val groupedLines = distributeSentences(sentences, targetSceneCount)
        val scenes = groupedLines.mapIndexed { idx, narration ->
            val mediaIdx = if (existingMediaCount > 0) idx % existingMediaCount else null
            val prefixTitle = when (project.mode) {
                StoryMode.TRIBUTE -> when (idx) {
                    0 -> "Inicio del homenaje"
                    targetSceneCount - 1 -> "Cierre emotivo"
                    else -> "Momento ${idx + 1}"
                }
                StoryMode.REPORT -> when (idx) {
                    0 -> "Hecho principal"
                    targetSceneCount - 1 -> "Conclusión"
                    else -> "Dato ${idx + 1}"
                }
            }
            val cleanNarration = when (project.mode) {
                StoryMode.TRIBUTE -> narration
                StoryMode.REPORT -> narration
            }
            PlannedScene(
                title = prefixTitle,
                narrationText = cleanNarration,
                mediaIndex = mediaIdx,
                visualPrompt = null
            )
        }

        val fullScript = scenes.joinToString("\n\n") { it.narrationText }
        val derivedTitle = deriveTitle(raw, project.mode)
        val summaryMsg = when (project.mode) {
            StoryMode.TRIBUTE ->
                "Organicé tu homenaje en ${scenes.size} escenas priorizando tus fotos y clips originales. Puedes editar cualquier texto o reordenar las escenas."
            StoryMode.REPORT ->
                "Estructuré tu reporte en ${scenes.size} escenas conservando exactamente tus hechos. Si generas imágenes con IA, se marcarán en pantalla."
        }

        return StoryPlanResult(
            title = derivedTitle,
            fullScript = fullScript,
            scenes = scenes,
            assistantMessage = summaryMsg,
            usedOfflineFallback = true
        )
    }

    private fun distributeSentences(sentences: List<String>, count: Int): List<String> {
        if (sentences.size >= count) {
            val buckets = MutableList(count) { mutableListOf<String>() }
            sentences.forEachIndexed { idx, s ->
                buckets[idx % count].add(s)
            }
            return buckets.map { it.joinToString(" ") }
        }
        val result = sentences.toMutableList()
        while (result.size < count) {
            val idx = result.size
            result.add("Continuación de la escena ${idx + 1}: ${sentences[idx % sentences.size]}")
        }
        return result
    }

    private fun deriveTitle(text: String, mode: StoryMode): String {
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }.take(5)
        val candidate = words.joinToString(" ").trimEnd('.', ',', ';', ':', '!', '?')
        return if (candidate.length >= 4) candidate else when (mode) {
            StoryMode.TRIBUTE -> "Homenaje especial"
            StoryMode.REPORT -> "Reporte ciudadano"
        }
    }
}
