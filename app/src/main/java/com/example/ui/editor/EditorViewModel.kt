package com.example.ui.editor

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.StudioAppContainer
import com.example.domain.model.AudioSettings
import com.example.domain.model.ChatMessage
import com.example.domain.model.ExportStatus
import com.example.domain.model.MediaProvider
import com.example.domain.model.MusicStyle
import com.example.domain.model.ReportRenderLayout
import com.example.domain.model.SceneMediaType
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject
import com.example.domain.model.StoryScene
import com.example.domain.model.SubtitleSettings
import com.example.domain.model.VoiceProfile
import com.example.domain.sync.TimelineSyncEngine
import com.example.engine.LiveVoiceState
import com.example.engine.OfflineScriptPlanner
import com.example.engine.VideoExportResult
import com.example.engine.loadBitmapSafely
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val TAG = "EditorViewModel"

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Building(val progress: Float, val stepLabel: String) : ExportUiState
    data class Success(val result: VideoExportResult) : ExportUiState
    data class Error(val message: String) : ExportUiState
}

class EditorViewModel(
    private val projectId: String,
    private val container: StudioAppContainer
) : ViewModel() {

    private val repository = container.repository
    private val storage = container.storage

    private val _project = MutableStateFlow<StoryProject?>(null)
    val project: StateFlow<StoryProject?> = _project.asStateFlow()

    private val _selectedSceneIndex = MutableStateFlow(0)
    val selectedSceneIndex: StateFlow<Int> = _selectedSceneIndex.asStateFlow()

    private val _useAi = MutableStateFlow(true)
    val useAi: StateFlow<Boolean> = _useAi.asStateFlow()

    private val _aiBusyLabel = MutableStateFlow<String?>(null)
    val aiBusyLabel: StateFlow<String?> = _aiBusyLabel.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _aiError = MutableStateFlow<String?>(null)
    val aiError: StateFlow<String?> = _aiError.asStateFlow()

    private val _exportState = MutableStateFlow<ExportUiState>(ExportUiState.Idle)
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    private val _isPreviewPlaying = MutableStateFlow(false)
    val isPreviewPlaying: StateFlow<Boolean> = _isPreviewPlaying.asStateFlow()

    private val _previewPositionMs = MutableStateFlow(0L)
    val previewPositionMs: StateFlow<Long> = _previewPositionMs.asStateFlow()

    val isRecordingVoice = container.voiceRecorder.isRecording
    val recordingAmplitude = container.voiceRecorder.amplitude
    val recordingElapsedMs = container.voiceRecorder.elapsedMs
    val isPlayingVoiceClip = container.voiceRecorder.isPlaying
    val liveVoiceState: StateFlow<LiveVoiceState> = container.liveSessionManager.state

    private var previewTickerJob: Job? = null
    private var musicSamplePlayer: android.media.MediaPlayer? = null

    init {
        viewModelScope.launch {
            repository.observeProject(projectId).collect { loaded ->
                _project.value = loaded
                if (loaded != null && loaded.scenes.isNotEmpty()) {
                    _selectedSceneIndex.value = _selectedSceneIndex.value
                        .coerceIn(0, loaded.scenes.lastIndex)
                }
            }
        }
    }

    fun setUseAi(enabled: Boolean) {
        _useAi.value = enabled
    }

    fun dismissError() {
        _aiError.value = null
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun dismissExportState() {
        _exportState.value = ExportUiState.Idle
    }

    fun selectScene(index: Int) {
        val current = _project.value ?: return
        if (current.scenes.isEmpty()) return
        _selectedSceneIndex.value = index.coerceIn(0, current.scenes.lastIndex)
    }

    fun updateTitle(newTitle: String) {
        updateAndSave { it.copy(title = newTitle) }
    }

    fun updateFullScript(newScript: String) {
        updateAndSave { it.copy(scriptText = newScript) }
    }

    fun updateSceneNarration(sceneId: String, narration: String) {
        updateAndSave { proj ->
            val updatedScenes = proj.scenes.map { s ->
                if (s.id == sceneId) s.copy(narrationText = narration) else s
            }
            proj.copy(
                scenes = updatedScenes,
                scriptText = updatedScenes.joinToString("\n\n") { it.narrationText }
            )
        }
    }

    fun moveSceneUp(index: Int) {
        updateAndSave { proj ->
            if (index <= 0 || index >= proj.scenes.size) return@updateAndSave proj
            val mutable = proj.scenes.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(index - 1, item)
            _selectedSceneIndex.value = index - 1
            proj.copy(scenes = mutable.mapIndexed { idx, s -> s.copy(orderIndex = idx) })
        }
    }

    fun moveSceneDown(index: Int) {
        updateAndSave { proj ->
            if (index < 0 || index >= proj.scenes.lastIndex) return@updateAndSave proj
            val mutable = proj.scenes.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(index + 1, item)
            _selectedSceneIndex.value = index + 1
            proj.copy(scenes = mutable.mapIndexed { idx, s -> s.copy(orderIndex = idx) })
        }
    }

    fun addBlankScene() {
        updateAndSave { proj ->
            val newScene = StoryScene(
                projectId = proj.id,
                orderIndex = proj.scenes.size,
                title = "Escena ${proj.scenes.size + 1}",
                narrationText = "Describe lo que ocurre en esta escena."
            )
            val list = proj.scenes + newScene
            _selectedSceneIndex.value = list.lastIndex
            proj.copy(scenes = list)
        }
    }

    fun removeScene(sceneId: String) {
        updateAndSave { proj ->
            val filtered = proj.scenes.filterNot { it.id == sceneId }
                .mapIndexed { idx, s -> s.copy(orderIndex = idx) }
            _selectedSceneIndex.value = _selectedSceneIndex.value.coerceIn(0, (filtered.size - 1).coerceAtLeast(0))
            proj.copy(
                scenes = filtered,
                scriptText = filtered.joinToString("\n\n") { it.narrationText }
            )
        }
    }

    fun importGalleryMedia(
        uris: List<Uri>,
        isVideo: Boolean,
        targetSceneId: String? = null,
        fromGooglePhotos: Boolean = false
    ) {
        if (uris.isEmpty()) return
        val current = _project.value ?: return
        val provider = if (fromGooglePhotos) MediaProvider.GOOGLE_PHOTOS else MediaProvider.DEVICE_GALLERY
        viewModelScope.launch {
            _aiBusyLabel.value = when {
                fromGooglePhotos -> "Importando desde Google Fotos..."
                isVideo -> "Importando clips..."
                else -> "Importando fotos..."
            }
            try {
                val copiedPaths = uris.mapNotNull { uri ->
                    val path = storage.copyUriToProjectMedia(current.id, uri, isVideo)
                    path?.let { it to (uri.lastPathSegment ?: UUID.randomUUID().toString()) }
                }
                if (copiedPaths.isEmpty()) {
                    _aiError.value = "No se pudieron copiar los archivos seleccionados."
                    return@launch
                }

                if (fromGooglePhotos) {
                    repository.recordGooglePhotosImport(copiedPaths.size, "Google Fotos")
                }

                updateAndSave { proj ->
                    val mutable = proj.scenes.toMutableList()
                    val mediaType = if (isVideo) SceneMediaType.VIDEO_CLIP else SceneMediaType.PHOTO

                    if (targetSceneId != null && copiedPaths.size == 1) {
                        val (path, gpId) = copiedPaths.first()
                        val idx = mutable.indexOfFirst { it.id == targetSceneId }
                        if (idx >= 0) {
                            mutable[idx] = mutable[idx].copy(
                                mediaPath = path,
                                mediaType = mediaType,
                                mediaProvider = provider,
                                googlePhotosMediaId = if (fromGooglePhotos) gpId else null,
                                googlePhotosAlbumName = if (fromGooglePhotos) "Google Fotos" else null,
                                isAiRecreation = false
                            )
                        }
                    } else {
                        var pathIdx = 0
                        for (i in mutable.indices) {
                            if (pathIdx >= copiedPaths.size) break
                            if (mutable[i].mediaPath.isNullOrBlank()) {
                                val (path, gpId) = copiedPaths[pathIdx]
                                mutable[i] = mutable[i].copy(
                                    mediaPath = path,
                                    mediaType = mediaType,
                                    mediaProvider = provider,
                                    googlePhotosMediaId = if (fromGooglePhotos) gpId else null,
                                    googlePhotosAlbumName = if (fromGooglePhotos) "Google Fotos" else null,
                                    isAiRecreation = false
                                )
                                pathIdx++
                            }
                        }
                        while (pathIdx < copiedPaths.size) {
                            val order = mutable.size
                            val (path, gpId) = copiedPaths[pathIdx]
                            mutable.add(
                                StoryScene(
                                    projectId = proj.id,
                                    orderIndex = order,
                                    title = when {
                                        fromGooglePhotos -> "Google Fotos ${order + 1}"
                                        isVideo -> "Clip ${order + 1}"
                                        else -> "Foto ${order + 1}"
                                    },
                                    narrationText = when (proj.mode) {
                                        StoryMode.TRIBUTE -> "Un momento especial capturado en esta escena."
                                        StoryMode.REPORT -> "Registro visual correspondiente a la escena ${order + 1}."
                                    },
                                    mediaPath = path,
                                    mediaType = mediaType,
                                    mediaProvider = provider,
                                    googlePhotosMediaId = if (fromGooglePhotos) gpId else null,
                                    googlePhotosAlbumName = if (fromGooglePhotos) "Google Fotos" else null,
                                    isAiRecreation = false
                                )
                            )
                            pathIdx++
                        }
                    }
                    proj.copy(
                        scenes = mutable,
                        googlePhotosAlbumTag = if (fromGooglePhotos) "Google Fotos" else proj.googlePhotosAlbumTag
                    )
                }
                _statusBanner.value = if (fromGooglePhotos) {
                    "${copiedPaths.size} elemento(s) importado(s) desde Google Fotos."
                } else {
                    "${copiedPaths.size} archivo(s) guardado(s) en el proyecto."
                }
            } finally {
                _aiBusyLabel.value = null
            }
        }
    }

    fun setSceneReportLayout(sceneId: String, layout: ReportRenderLayout) {
        updateAndSave { proj ->
            proj.copy(
                scenes = proj.scenes.map { s ->
                    if (s.id == sceneId) s.copy(reportLayout = layout) else s
                }
            )
        }
    }

    fun addExtraImagesToReportScene(sceneId: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val current = _project.value ?: return
        viewModelScope.launch {
            _aiBusyLabel.value = "Seccionando imágenes para el reporte..."
            try {
                val copied = uris.take(3).mapNotNull { uri ->
                    storage.copyUriToProjectMedia(current.id, uri, isVideo = false)
                }
                if (copied.isEmpty()) {
                    _aiError.value = "No se pudieron importar las imágenes adicionales."
                    return@launch
                }
                updateAndSave { proj ->
                    val updated = proj.scenes.map { s ->
                        if (s.id != sceneId) s
                        else if (s.mediaPath.isNullOrBlank()) {
                            val head = copied.first()
                            val rest = copied.drop(1)
                            s.copy(
                                mediaPath = head,
                                mediaType = SceneMediaType.PHOTO,
                                extraMediaPaths = rest,
                                reportLayout = if (rest.isNotEmpty()) ReportRenderLayout.MULTI_IMAGE_COLLAGE else ReportRenderLayout.SINGLE
                            )
                        } else {
                            val combinedExtras = (s.extraMediaPaths + copied).distinct().take(3)
                            val isPrimaryVideo = s.mediaType == SceneMediaType.VIDEO_CLIP ||
                                s.mediaType == SceneMediaType.AI_ANIMATED_CLIP
                            s.copy(
                                extraMediaPaths = combinedExtras,
                                reportLayout = if (isPrimaryVideo) {
                                    ReportRenderLayout.VIDEO_PLUS_IMAGE
                                } else {
                                    ReportRenderLayout.MULTI_IMAGE_COLLAGE
                                }
                            )
                        }
                    }
                    proj.copy(scenes = updated)
                }
                _statusBanner.value = "Sección de reporte actualizada con renderizado conjunto."
            } finally {
                _aiBusyLabel.value = null
            }
        }
    }

    fun attachVideoClipToReportScene(sceneId: String, uri: Uri) {
        val current = _project.value ?: return
        viewModelScope.launch {
            _aiBusyLabel.value = "Combinando clip de video con imagen estática..."
            try {
                val clipPath = storage.copyUriToProjectMedia(current.id, uri, isVideo = true)
                if (clipPath.isNullOrBlank()) {
                    _aiError.value = "No se pudo importar el clip para combinar."
                    return@launch
                }
                updateAndSave { proj ->
                    val updated = proj.scenes.map { s ->
                        if (s.id != sceneId) s
                        else {
                            val oldStatic = if (!s.mediaPath.isNullOrBlank() &&
                                s.mediaType != SceneMediaType.VIDEO_CLIP &&
                                s.mediaType != SceneMediaType.AI_ANIMATED_CLIP
                            ) {
                                listOf(s.mediaPath)
                            } else emptyList()
                            val extras = (oldStatic + s.extraMediaPaths).distinct().take(2)
                            s.copy(
                                mediaPath = clipPath,
                                mediaType = SceneMediaType.VIDEO_CLIP,
                                extraMediaPaths = extras,
                                reportLayout = if (extras.isNotEmpty()) {
                                    ReportRenderLayout.VIDEO_PLUS_IMAGE
                                } else {
                                    ReportRenderLayout.SINGLE
                                },
                                isAiRecreation = false
                            )
                        }
                    }
                    proj.copy(scenes = updated)
                }
                _statusBanner.value = "Clip combinado en renderizado conjunto 9:16."
            } finally {
                _aiBusyLabel.value = null
            }
        }
    }

    fun removeExtraImageFromScene(sceneId: String, pathToRemove: String) {
        updateAndSave { proj ->
            proj.copy(
                scenes = proj.scenes.map { s ->
                    if (s.id != sceneId) s
                    else {
                        val remaining = s.extraMediaPaths.filterNot { it == pathToRemove }
                        s.copy(
                            extraMediaPaths = remaining,
                            reportLayout = if (remaining.isEmpty()) ReportRenderLayout.SINGLE else s.reportLayout
                        )
                    }
                }
            )
        }
    }

    fun attachCapturedPhoto(file: File, targetSceneId: String? = null) {
        if (!file.exists() || file.length() == 0L) return
        updateAndSave { proj ->
            val mutable = proj.scenes.toMutableList()
            val idx = if (targetSceneId != null) {
                mutable.indexOfFirst { it.id == targetSceneId }
            } else {
                mutable.indexOfFirst { it.mediaPath.isNullOrBlank() }
            }
            if (idx >= 0) {
                mutable[idx] = mutable[idx].copy(
                    mediaPath = file.absolutePath,
                    mediaType = SceneMediaType.PHOTO,
                    mediaProvider = MediaProvider.CAMERA,
                    isAiRecreation = false
                )
            } else {
                val order = mutable.size
                mutable.add(
                    StoryScene(
                        projectId = proj.id,
                        orderIndex = order,
                        title = "Foto de cámara ${order + 1}",
                        narrationText = "Imagen capturada para la historia.",
                        mediaPath = file.absolutePath,
                        mediaType = SceneMediaType.PHOTO,
                        mediaProvider = MediaProvider.CAMERA,
                        isAiRecreation = false
                    )
                )
            }
            proj.copy(scenes = mutable)
        }
    }

    fun createCameraCaptureRequest(): Pair<File, Uri>? {
        val proj = _project.value ?: return null
        return storage.createTempCameraFileAndUri(proj.id)
    }

    fun sendStoryChatMessage(messageText: String, forceOffline: Boolean = false) {
        val clean = messageText.trim()
        if (clean.isBlank()) return
        val proj = _project.value ?: return

        viewModelScope.launch {
            val userMsg = ChatMessage(
                projectId = proj.id,
                isUser = true,
                text = clean
            )
            val updatedPrompt = if (proj.rawStoryPrompt.isBlank()) clean else "${proj.rawStoryPrompt}\n$clean"
            val withUserMsg = repository.saveProject(
                proj.copy(
                    rawStoryPrompt = updatedPrompt,
                    chatMessages = proj.chatMessages + userMsg
                )
            )

            _aiBusyLabel.value = if (_useAi.value && !forceOffline) {
                "Gemini está estructurando guion y escenas..."
            } else {
                "Organizando escenas localmente..."
            }

            try {
                val result = if (_useAi.value && !forceOffline) {
                    container.chatEngine.proposeScriptAndScenes(withUserMsg, clean, useAiWhenAvailable = true)
                } else {
                    Result.success(OfflineScriptPlanner.buildPlan(withUserMsg, updatedPrompt))
                }

                result.onSuccess { plan ->
                    val existingMedia = withUserMsg.scenes.filter { !it.mediaPath.isNullOrBlank() }
                    val newScenes = plan.scenes.mapIndexed { idx, planned ->
                        val matchedMedia = when {
                            planned.mediaIndex != null && planned.mediaIndex in existingMedia.indices ->
                                existingMedia[planned.mediaIndex]
                            idx < existingMedia.size -> existingMedia[idx]
                            else -> null
                        }
                        StoryScene(
                            projectId = proj.id,
                            orderIndex = idx,
                            title = planned.title,
                            narrationText = planned.narrationText,
                            mediaPath = matchedMedia?.mediaPath,
                            mediaType = matchedMedia?.mediaType ?: SceneMediaType.PHOTO,
                            isAiRecreation = matchedMedia?.isAiRecreation ?: false,
                            recordedAudioPath = withUserMsg.scenes.getOrNull(idx)?.recordedAudioPath,
                            recordedAudioDurationMs = withUserMsg.scenes.getOrNull(idx)?.recordedAudioDurationMs ?: 0L
                        )
                    }

                    // Preserve any unused original photos/clips in TRIBUTE mode so originals always stay first
                    val usedPaths = newScenes.mapNotNull { it.mediaPath }.toSet()
                    val extraOriginals = existingMedia
                        .filter { it.mediaPath !in usedPaths }
                        .mapIndexed { extraIdx, orig ->
                            orig.copy(
                                orderIndex = newScenes.size + extraIdx,
                                narrationText = orig.narrationText.ifBlank { "Recuerdo adicional de la historia." }
                            )
                        }

                    val finalScenes = (newScenes + extraOriginals).mapIndexed { i, s ->
                        s.copy(orderIndex = i)
                    }

                    val aiMsg = ChatMessage(
                        projectId = proj.id,
                        isUser = false,
                        text = plan.assistantMessage,
                        sources = plan.sources
                    )
                    repository.saveProject(
                        withUserMsg.copy(
                            title = if (withUserMsg.title.startsWith("Nuevo ")) plan.title else withUserMsg.title,
                            scriptText = plan.fullScript,
                            scenes = finalScenes,
                            chatMessages = withUserMsg.chatMessages + aiMsg
                        )
                    )
                }.onFailure { err ->
                    Log.e(TAG, "Chat script proposal error", err)
                    _aiError.value = err.localizedMessage
                        ?: "No se pudo conectar con Gemini. Puedes pulsar 'Estructurar sin IA' para continuar localmente."
                }
            } finally {
                _aiBusyLabel.value = null
            }
        }
    }

    fun analyzeSelectedSceneImage(scene: StoryScene) {
        val path = scene.mediaPath ?: return
        val proj = _project.value ?: return
        viewModelScope.launch {
            _aiBusyLabel.value = "Analizando imagen con Gemini..."
            try {
                val bmp = withContext(Dispatchers.IO) { loadBitmapSafely(path, 1024) }
                if (bmp == null) {
                    _aiError.value = "Esta escena usa un clip o no tiene imagen legible para analizar."
                    return@launch
                }
                container.chatEngine.analyzeImage(bmp, proj.mode)
                    .onSuccess { description ->
                        val msg = ChatMessage(
                            projectId = proj.id,
                            isUser = false,
                            text = "Análisis de «${scene.title}»: $description"
                        )
                        updateAndSave { p ->
                            p.copy(chatMessages = p.chatMessages + msg)
                        }
                        _statusBanner.value = "Análisis agregado al chat."
                    }
                    .onFailure { err ->
                        _aiError.value = err.localizedMessage ?: "Error al analizar la imagen."
                    }
            } finally {
                _aiBusyLabel.value = null
            }
        }
    }

    fun factCheckReportWithGoogleSearch() {
        val proj = _project.value ?: return
        val query = proj.rawStoryPrompt.ifBlank { proj.scriptText }
        if (query.isBlank()) {
            _aiError.value = "Escribe o dicta primero los datos del reporte para verificar."
            return
        }
        viewModelScope.launch {
            _aiBusyLabel.value = "Verificando contexto con Google Search..."
            try {
                container.chatEngine.factCheckReport(query)
                    .onSuccess { (summary, sources) ->
                        val msg = ChatMessage(
                            projectId = proj.id,
                            isUser = false,
                            text = "Verificación de contexto:\n$summary",
                            sources = sources
                        )
                        updateAndSave { p -> p.copy(chatMessages = p.chatMessages + msg) }
                    }
                    .onFailure { err ->
                        _aiError.value = err.localizedMessage ?: "No se pudo realizar la búsqueda."
                    }
            } finally {
                _aiBusyLabel.value = null
            }
        }
    }

    fun generateAiImageForScene(sceneId: String, prompt: String) {
        val proj = _project.value ?: return
        if (prompt.isBlank()) return
        viewModelScope.launch {
            _aiBusyLabel.value = "Generando imagen 9:16 con Nano Banana 2.1 (30-60s)..."
            try {
                container.imageEngine.generateImageFromPrompt(prompt)
                    .onSuccess { bmp ->
                        val savedPath = storage.saveBitmapToProjectMedia(proj.id, bmp, "ai_gen")
                        val notice = if (proj.mode == StoryMode.REPORT) {
                            "Imagen generada y marcada como recreación en pantalla."
                        } else {
                            "Imagen generada para la escena."
                        }
                        updateAndSave { p ->
                            val updatedScenes = p.scenes.map { s ->
                                if (s.id == sceneId) {
                                    s.copy(
                                        mediaPath = savedPath,
                                        mediaType = SceneMediaType.AI_GENERATED,
                                        isAiRecreation = true
                                    )
                                } else s
                            }
                            p.copy(
                                scenes = updatedScenes,
                                chatMessages = p.chatMessages + ChatMessage(
                                    projectId = p.id,
                                    isUser = false,
                                    text = notice
                                )
                            )
                        }
                        _statusBanner.value = notice
                    }
                    .onFailure { err ->
                        _aiError.value = err.localizedMessage ?: "No se pudo generar la imagen."
                    }
            } finally {
                _aiBusyLabel.value = null
            }
        }
    }

    fun transformScenePhotoWithAi(scene: StoryScene, instruction: String) {
        val proj = _project.value ?: return
        val path = scene.mediaPath ?: return
        if (instruction.isBlank()) return
        viewModelScope.launch {
            _aiBusyLabel.value = "Transformando foto con Nano Banana 2.1 (30-60s)..."
            try {
                val sourceBmp = withContext(Dispatchers.IO) { loadBitmapSafely(path, 1024) }
                if (sourceBmp == null) {
                    _aiError.value = "No se encontró una foto válida en esta escena para transformar."
                    return@launch
                }
                container.imageEngine.transformPhoto(sourceBmp, instruction)
                    .onSuccess { outBmp ->
                        val savedPath = storage.saveBitmapToProjectMedia(proj.id, outBmp, "ai_edit")
                        val notice = if (proj.mode == StoryMode.REPORT) {
                            "Foto transformada y marcada en pantalla como recreación IA."
                        } else {
                            "Foto transformada aplicada a la escena."
                        }
                        updateAndSave { p ->
                            val updatedScenes = p.scenes.map { s ->
                                if (s.id == scene.id) {
                                    s.copy(
                                        mediaPath = savedPath,
                                        mediaType = SceneMediaType.AI_TRANSFORMED,
                                        isAiRecreation = true
                                    )
                                } else s
                            }
                            p.copy(scenes = updatedScenes)
                        }
                        _statusBanner.value = notice
                    }
                    .onFailure { err ->
                        _aiError.value = err.localizedMessage ?: "No se pudo transformar la foto."
                    }
            } finally {
                _aiBusyLabel.value = null
            }
        }
    }

    fun animateSceneImageToVideo(scene: StoryScene, motionPrompt: String) {
        val proj = _project.value ?: return
        val path = scene.mediaPath ?: return
        viewModelScope.launch {
            _aiBusyLabel.value = "Animando foto con gemini-omni-1.2-flash..."
            try {
                val sourceBmp = withContext(Dispatchers.IO) { loadBitmapSafely(path, 768) }
                if (sourceBmp == null) {
                    _aiError.value = "Selecciona una foto válida para animar."
                    return@launch
                }
                val outClip = File(storage.mediaDir(proj.id), "anim_${UUID.randomUUID()}.mp4")
                container.imageEngine.animateImageToVideo(sourceBmp, motionPrompt, outClip)
                    .onSuccess { clipFile ->
                        updateAndSave { p ->
                            val updated = p.scenes.map { s ->
                                if (s.id == scene.id) {
                                    s.copy(
                                        mediaPath = clipFile.absolutePath,
                                        mediaType = SceneMediaType.AI_ANIMATED_CLIP,
                                        isAiRecreation = true
                                    )
                                } else s
                            }
                            p.copy(scenes = updated)
                        }
                        _statusBanner.value = "Clip animado agregado a la escena."
                    }
                    .onFailure { err ->
                        _aiError.value = err.localizedMessage ?: "No se pudo animar la imagen."
                    }
            } finally {
                _aiBusyLabel.value = null
            }
        }
    }

    fun toggleLiveVoiceConversation() {
        val proj = _project.value ?: return
        when (liveVoiceState.value) {
            is LiveVoiceState.Active, is LiveVoiceState.Connecting -> {
                container.liveSessionManager.stopConversation()
            }
            else -> {
                container.liveSessionManager.startConversation(
                    scope = viewModelScope,
                    mode = proj.mode,
                    storyContext = proj.scriptText.ifBlank { proj.rawStoryPrompt }
                )
            }
        }
    }

    // ---- Subtitle Settings ----

    fun applySubtitleSettings(settings: SubtitleSettings, applyToAll: Boolean, sceneId: String?) {
        updateAndSave { proj ->
            if (applyToAll || sceneId == null) {
                proj.copy(
                    subtitleSettings = settings,
                    scenes = proj.scenes.map { it.copy(subtitleOverride = null) }
                )
            } else {
                proj.copy(
                    scenes = proj.scenes.map { s ->
                        if (s.id == sceneId) s.copy(subtitleOverride = settings) else s
                    }
                )
            }
        }
        _statusBanner.value = if (applyToAll) {
            "Subtítulos aplicados y sincronizados en todo el video."
        } else {
            "Subtítulos aplicados solo a la escena actual."
        }
    }

    // ---- Audio & Music Settings ----

    fun updateAudioSettings(newAudio: AudioSettings) {
        updateAndSave { proj ->
            proj.copy(audioSettings = newAudio)
        }
    }

    fun previewSyntheticVoice(profile: VoiceProfile, speed: Float) {
        val proj = _project.value
        val sampleText = when (proj?.mode) {
            StoryMode.REPORT -> "Este es un adelanto de la narración informativa para tu reporte en CompressOS Studio."
            else -> "Hola, así sonará tu historia narrada con esta voz en CompressOS Studio."
        }
        viewModelScope.launch {
            container.voiceEngine.previewVoiceSample(profile, speed, sampleText)
                .onFailure { err ->
                    _aiError.value = err.localizedMessage ?: "No se pudo reproducir la muestra de voz."
                }
        }
    }

    fun startRecordingGlobalNarration() {
        val proj = _project.value ?: return
        val file = storage.newUserRecordingFile(proj.id, "global")
        container.voiceRecorder.startRecording(
            scope = viewModelScope,
            outputWavFile = file,
            onFinished = { wavFile, durationMs ->
                updateAndSave { p ->
                    p.copy(
                        audioSettings = p.audioSettings.copy(
                            voiceProfile = VoiceProfile.USER_RECORDING,
                            userRecordingPath = wavFile.absolutePath,
                            userRecordingDurationMs = durationMs
                        )
                    )
                }
                _statusBanner.value = "Grabación guardada (${TimelineSyncEngine.formatDuration(durationMs)}) y sincronizada."
            },
            onError = { msg -> _aiError.value = msg }
        )
    }

    fun startRecordingSceneNarration(sceneId: String) {
        val proj = _project.value ?: return
        val file = storage.newUserRecordingFile(proj.id, "scene")
        container.voiceRecorder.startRecording(
            scope = viewModelScope,
            outputWavFile = file,
            onFinished = { wavFile, durationMs ->
                updateAndSave { p ->
                    val updatedScenes = p.scenes.map { s ->
                        if (s.id == sceneId) {
                            s.copy(
                                recordedAudioPath = wavFile.absolutePath,
                                recordedAudioDurationMs = durationMs
                            )
                        } else s
                    }
                    p.copy(
                        audioSettings = p.audioSettings.copy(voiceProfile = VoiceProfile.USER_RECORDING),
                        scenes = updatedScenes
                    )
                }
                _statusBanner.value = "Voz de escena guardada (${TimelineSyncEngine.formatDuration(durationMs)})."
            },
            onError = { msg -> _aiError.value = msg }
        )
    }

    fun stopRecordingNarration() {
        container.voiceRecorder.stopRecording()
    }

    fun togglePlayRecordedVoice(path: String?) {
        if (path.isNullOrBlank()) return
        if (isPlayingVoiceClip.value) {
            container.voiceRecorder.stopPlayback()
        } else {
            container.voiceRecorder.playAudioFile(path) { msg ->
                _aiError.value = msg
            }
        }
    }

    fun previewMusicTrack(style: MusicStyle) {
        stopMusicSamplePreview()
        val proj = _project.value ?: return
        if (style == MusicStyle.NONE) return
        viewModelScope.launch {
            val fileToPlay = if (style == MusicStyle.AI_CUSTOM && !proj.audioSettings.customMusicPath.isNullOrBlank()) {
                File(proj.audioSettings.customMusicPath)
            } else {
                val tmp = File(storage.projectDir(proj.id), "preview_music_${style.name}.wav")
                container.musicEngine.generateTrackWav(style, 6000L, tmp, useAiWhenAvailable = false)
                tmp
            }
            if (fileToPlay.exists()) {
                musicSamplePlayer = android.media.MediaPlayer().apply {
                    setDataSource(fileToPlay.absolutePath)
                    setOnCompletionListener { stopMusicSamplePreview() }
                    prepare()
                    start()
                }
            }
        }
    }

    fun stopMusicSamplePreview() {
        runCatching { musicSamplePlayer?.stop() }
        runCatching { musicSamplePlayer?.release() }
        musicSamplePlayer = null
    }

    fun generateAiMusicTrack(prompt: String) {
        val proj = _project.value ?: return
        viewModelScope.launch {
            _aiBusyLabel.value = "Componiendo música con Lyria..."
            try {
                val out = storage.newCustomMusicFile(proj.id)
                val targetDur = proj.totalDurationMs.coerceAtLeast(15_000L)
                container.musicEngine.generateTrackWav(
                    style = MusicStyle.AI_CUSTOM,
                    durationMs = targetDur,
                    outputFile = out,
                    customPrompt = prompt,
                    useAiWhenAvailable = true
                ).onSuccess { file ->
                    updateAndSave { p ->
                        p.copy(
                            audioSettings = p.audioSettings.copy(
                                musicStyle = MusicStyle.AI_CUSTOM,
                                customMusicPath = file.absolutePath
                            )
                        )
                    }
                    _statusBanner.value = "Pista musical de Lyria agregada al proyecto."
                }.onFailure { err ->
                    _aiError.value = err.localizedMessage ?: "Lyria no está disponible ahora; puedes elegir Cumpleaños, Festejo o Noticia."
                }
            } finally {
                _aiBusyLabel.value = null
            }
        }
    }

    // ---- Synced Timeline Preview ----

    fun togglePreviewPlayback() {
        if (_isPreviewPlaying.value) {
            stopPreviewPlayback()
            return
        }
        val proj = _project.value ?: return
        if (proj.scenes.isEmpty()) return

        _isPreviewPlaying.value = true
        _previewPositionMs.value = 0L

        viewModelScope.launch {
            container.previewPlayer.buildAndPlayPreview(
                project = proj,
                onPreparedDuration = { totalMs ->
                    startPreviewTicker(totalMs)
                },
                onCompleted = {
                    stopPreviewPlayback()
                },
                onError = { msg ->
                    stopPreviewPlayback()
                    _aiError.value = msg
                }
            )
        }
    }

    private fun startPreviewTicker(totalMs: Long) {
        previewTickerJob?.cancel()
        previewTickerJob = viewModelScope.launch {
            val start = System.currentTimeMillis()
            while (isActive && _isPreviewPlaying.value) {
                val elapsed = (System.currentTimeMillis() - start).coerceAtMost(totalMs)
                _previewPositionMs.value = elapsed
                if (elapsed >= totalMs) break
                delay(40L)
            }
        }
    }

    fun stopPreviewPlayback() {
        previewTickerJob?.cancel()
        previewTickerJob = null
        container.previewPlayer.stop()
        _isPreviewPlaying.value = false
        _previewPositionMs.value = 0L
    }

    // ---- Export 9:16 MP4 ----

    fun buildVerticalVideo(onExportCompleted: (String) -> Unit) {
        val current = _project.value ?: return
        if (current.scenes.isEmpty()) {
            _aiError.value = "Agrega al menos una escena con foto, clip o texto antes de construir el video."
            return
        }
        stopPreviewPlayback()
        stopMusicSamplePreview()

        viewModelScope.launch {
            val outFile = storage.newExportMp4File(current.id)
            _exportState.value = ExportUiState.Building(0.05f, "Preparando exportación 9:16...")
            updateAndSave { it.copy(exportStatus = ExportStatus.EXPORTING, exportError = null) }

            val result = container.videoPipeline.buildVerticalVideo(
                project = current,
                outputFile = outFile,
                onProgress = { prog, label ->
                    _exportState.value = ExportUiState.Building(prog, label)
                }
            )

            result.onSuccess { exportResult ->
                updateAndSave {
                    it.copy(
                        exportStatus = ExportStatus.EXPORTED,
                        exportedVideoPath = exportResult.outputFile.absolutePath,
                        exportError = null,
                        totalDurationMs = exportResult.durationMs
                    )
                }
                _exportState.value = ExportUiState.Success(exportResult)
                onExportCompleted(current.id)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val msg = err.localizedMessage ?: "Error inesperado durante la exportación."
                updateAndSave {
                    it.copy(
                        exportStatus = ExportStatus.ERROR,
                        exportError = msg
                    )
                }
                _exportState.value = ExportUiState.Error(msg)
            }
        }
    }

    private fun updateAndSave(transform: (StoryProject) -> StoryProject) {
        val current = _project.value ?: return
        val next = transform(current)
        viewModelScope.launch {
            repository.saveProject(next)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopPreviewPlayback()
        stopMusicSamplePreview()
        container.voiceEngine.stopPreview()
        container.voiceRecorder.stopPlayback()
        container.liveSessionManager.stopConversation()
    }

    companion object {
        fun provideFactory(
            projectId: String,
            container: StudioAppContainer
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { EditorViewModel(projectId, container) }
        }
    }
}
