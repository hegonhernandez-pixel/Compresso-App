package com.example.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.domain.model.GroundingSource
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File

private const val TAG = "FirebaseAiEngines"

class FirebaseStoryChatEngine : StoryChatEngine {

    private val scriptSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Título corto y atractivo para la historia (máximo 6 palabras)"),
            "assistantMessage" to Schema.string(description = "Respuesta breve y amable explicando el guion propuesto"),
            "fullScript" to Schema.string(description = "Guion completo concatenado"),
            "scenes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Título corto de la escena"),
                        "narrationText" to Schema.string(description = "Texto exacto para narrar en esta escena"),
                        "mediaIndex" to Schema.integer(description = "Índice base-0 de la foto o clip existente que mejor encaja, o -1 si requiere imagen nueva", nullable = true),
                        "visualPrompt" to Schema.string(description = "Descripción breve si se sugiere generar una imagen", nullable = true)
                    ),
                    optionalProperties = listOf("mediaIndex", "visualPrompt")
                ),
                description = "Lista ordenada de escenas"
            )
        )
    )

    private val plannerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = scriptSchema
                temperature = 0.5f
            }
        )
    }

    private val visionModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-4-neon")
    }

    private val visionFallbackModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
    }

    private val groundedSearchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            tools = listOf(Tool.googleSearch())
        )
    }

    override suspend fun proposeScriptAndScenes(
        project: StoryProject,
        userMessage: String,
        useAiWhenAvailable: Boolean
    ): Result<StoryPlanResult> {
        if (!useAiWhenAvailable) {
            return Result.success(OfflineScriptPlanner.buildPlan(project, userMessage))
        }

        return try {
            val mediaSummary = project.scenes.mapIndexedNotNull { idx, scene ->
                if (!scene.mediaPath.isNullOrBlank()) {
                    "[$idx] ${scene.mediaType.label}: ${scene.title}"
                } else null
            }.joinToString("\n").ifBlank { "Sin archivos adjuntos todavía." }

            val modeRules = when (project.mode) {
                StoryMode.TRIBUTE -> """
                    Modo: HOMENAJE.
                    - Tono cálido, emotivo, cercano y humano.
                    - Usa PRIMERO todas las fotos/clips originales del usuario asignando su mediaIndex.
                    - Divide en 3 a 6 escenas claras para un video vertical 9:16.
                """.trimIndent()
                StoryMode.REPORT -> """
                    Modo: REPORTE.
                    - Tono periodístico sobrio, claro y objetivo en español.
                    - Conserva ESTRICTAMENTE los hechos, fechas, lugares y cifras aportados por el usuario; NO inventes datos.
                    - Asigna mediaIndex a las fotos/clips del usuario. Si falta material visual, sugiere visualPrompt claro para recreación.
                """.trimIndent()
            }

            val existingScenesSummary = if (project.scenes.isNotEmpty()) {
                project.scenes.joinToString("\n") { s ->
                    "- Escena ${s.orderIndex + 1} (${s.title}): ${s.narrationText}"
                }
            } else "Ninguna aún."

            val prompt = """
                Eres el asistente editorial de CompressOS Studio para historias verticales 9:16.
                $modeRules

                Título actual: ${project.title}
                Historia original / contexto: ${project.rawStoryPrompt}
                Medios disponibles:
                $mediaSummary

                Escenas actuales:
                $existingScenesSummary

                Mensaje reciente del usuario:
                $userMessage

                Responde únicamente con el JSON siguiendo el esquema indicado. Todo el texto debe estar en español natural para narración en voz alta.
            """.trimIndent()

            val response = withTimeout(60_000L) {
                plannerModel.generateContent(prompt)
            }
            val rawJson = response.text ?: throw IllegalStateException("El modelo devolvió una respuesta vacía.")
            val json = JSONObject(rawJson)
            val title = json.optString("title", project.title).ifBlank { project.title }
            val assistantMessage = json.optString("assistantMessage", "Propuesta de guion lista.")
            val fullScript = json.optString("fullScript", "")
            val scenesArray = json.getJSONArray("scenes")
            val plannedScenes = (0 until scenesArray.length()).map { i ->
                val obj = scenesArray.getJSONObject(i)
                val idx = if (obj.isNull("mediaIndex")) null else obj.optInt("mediaIndex", -1).takeIf { it >= 0 }
                val visual = if (obj.isNull("visualPrompt")) null else obj.optString("visualPrompt").takeIf { it.isNotBlank() }
                PlannedScene(
                    title = obj.optString("title", "Escena ${i + 1}"),
                    narrationText = obj.optString("narrationText", ""),
                    mediaIndex = idx,
                    visualPrompt = visual
                )
            }
            Result.success(
                StoryPlanResult(
                    title = title,
                    fullScript = fullScript.ifBlank { plannedScenes.joinToString("\n\n") { it.narrationText } },
                    scenes = plannedScenes,
                    assistantMessage = assistantMessage,
                    usedOfflineFallback = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Script generation timed out", e)
            Result.failure(Exception("La IA tardó más de 60 segundos. Puedes reintentar o usar el modo sin conexión."))
        } catch (e: Exception) {
            Log.e(TAG, "Script generation failed", e)
            Result.failure(e)
        }
    }

    override suspend fun analyzeImage(bitmap: Bitmap, mode: StoryMode): Result<String> {
        val instruction = when (mode) {
            StoryMode.TRIBUTE -> "Describe brevemente en español qué se ve en esta imagen y qué emoción o detalle especial destaca para incluirlo en un homenaje en video (máximo 2 frases)."
            StoryMode.REPORT -> "Describe objetivamente en español los hechos visibles en esta imagen para un reporte informativo, sin especular (máximo 2 frases)."
        }
        return try {
            val response = withTimeout(45_000L) {
                try {
                    visionModel.generateContent(
                        content {
                            image(bitmap)
                            text(instruction)
                        }
                    )
                } catch (primaryError: Exception) {
                    if (primaryError is CancellationException) throw primaryError
                    Log.w(TAG, "Primary vision model failed, trying gemini-3.8-flash", primaryError)
                    visionFallbackModel.generateContent(
                        content {
                            image(bitmap)
                            text(instruction)
                        }
                    )
                }
            }
            val text = response.text?.trim()
            if (text.isNullOrBlank()) {
                Result.failure(IllegalStateException("No se obtuvo descripción de la imagen."))
            } else {
                Result.success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image analysis failed", e)
            Result.failure(e)
        }
    }

    override suspend fun factCheckReport(query: String): Result<Pair<String, List<GroundingSource>>> {
        return try {
            val response = withTimeout(50_000L) {
                groundedSearchModel.generateContent(
                    "Verifica brevemente en español los datos públicos relevantes para este reporte y resume puntos verificables con claridad:\n$query"
                )
            }
            val text = response.text?.trim() ?: throw IllegalStateException("Sin respuesta de verificación.")
            val chunks = response.candidates.firstOrNull()?.groundingMetadata?.groundingChunks.orEmpty()
            val sources = chunks.mapNotNull { chunk ->
                val web = chunk.web ?: return@mapNotNull null
                val title = web.title ?: "Fuente web"
                val uri = web.uri ?: return@mapNotNull null
                GroundingSource(title = title, url = uri)
            }
            Result.success(text to sources)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Search grounding failed", e)
            Result.failure(e)
        }
    }
}

class FirebaseImageMediaEngine : ImageMediaEngine {

    private val imageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private val videoAnimModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-omni-1.2-flash")
    }

    override suspend fun generateImageFromPrompt(prompt: String): Result<Bitmap> {
        return try {
            val enrichedPrompt = "Vertical 9:16 composition, cinematic photography, clean framing: $prompt"
            val response = withTimeout(60_000L) {
                imageModel.generateContent(enrichedPrompt)
            }
            val bitmap = response.candidates.firstOrNull()
                ?.content?.parts
                ?.filterIsInstance<com.google.firebase.ai.type.ImagePart>()
                ?.firstOrNull()?.image
            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("El modelo no devolvió ninguna imagen."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("La generación de imagen superó los 60 segundos."))
        } catch (e: Exception) {
            Log.e(TAG, "generateImageFromPrompt failed", e)
            Result.failure(e)
        }
    }

    override suspend fun transformPhoto(source: Bitmap, instruction: String): Result<Bitmap> {
        return try {
            val scaled = downscaleForInlinePayload(source, maxDim = 1024)
            val response = withTimeout(60_000L) {
                imageModel.generateContent(
                    content {
                        image(scaled)
                        text("Transforma esta fotografía manteniendo la esencia de los sujetos y composición vertical: $instruction")
                    }
                )
            }
            val bitmap = response.candidates.firstOrNull()
                ?.content?.parts
                ?.filterIsInstance<com.google.firebase.ai.type.ImagePart>()
                ?.firstOrNull()?.image
            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("El modelo no devolvió la imagen transformada."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("La transformación de foto superó los 60 segundos."))
        } catch (e: Exception) {
            Log.e(TAG, "transformPhoto failed", e)
            Result.failure(e)
        }
    }

    override suspend fun animateImageToVideo(
        source: Bitmap,
        prompt: String,
        outputFile: File
    ): Result<File> {
        return try {
            // Check if gemini-omni-1.2-flash returns inline video bytes via Firebase AI Logic;
            // otherwise surface the backend capability status honestly.
            val scaled = downscaleForInlinePayload(source, maxDim = 768)
            val response = withTimeout(60_000L) {
                videoAnimModel.generateContent(
                    content {
                        image(scaled)
                        text("Animate this image smoothly in 9:16 portrait motion: $prompt")
                    }
                )
            }
            val inlinePart = response.candidates.firstOrNull()
                ?.content?.parts
                ?.filterIsInstance<com.google.firebase.ai.type.InlineDataPart>()
                ?.firstOrNull { it.mimeType.startsWith("video/") }

            if (inlinePart != null) {
                withContext(Dispatchers.IO) {
                    outputFile.writeBytes(inlinePart.inlineData)
                }
                Result.success(outputFile)
            } else {
                Result.failure(
                    IllegalStateException(
                        "La animación directa a video con gemini-omni-1.2-flash requiere la API de Interactions en el backend. Puedes continuar usando movimiento Ken Burns en las fotos o importar tus propios clips."
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "animateImageToVideo failed", e)
            Result.failure(e)
        }
    }

    private fun downscaleForInlinePayload(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
}

fun loadBitmapSafely(path: String?, maxDim: Int = 1280): Bitmap? {
    if (path.isNullOrBlank()) return null
    return try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val loadOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(path, loadOpts)
    } catch (_: Exception) {
        null
    }
}
