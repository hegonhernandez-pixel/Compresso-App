package com.example.ui.editor

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.MediaStorageManager
import com.example.domain.model.ExportStatus
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryScene
import com.example.engine.LiveVoiceState
import com.example.ui.components.SocialExportSheet
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioReportCyan
import java.io.File
import java.util.Locale

private enum class AiDialogType { GENERATE, TRANSFORM, ANIMATE }

@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    storage: MediaStorageManager,
    onBack: () -> Unit,
    onOpenPlayer: (String) -> Unit
) {
    val project by viewModel.project.collectAsStateWithLifecycle()
    val selectedSceneIndex by viewModel.selectedSceneIndex.collectAsStateWithLifecycle()
    val useAi by viewModel.useAi.collectAsStateWithLifecycle()
    val aiBusyLabel by viewModel.aiBusyLabel.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val aiError by viewModel.aiError.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val isPreviewPlaying by viewModel.isPreviewPlaying.collectAsStateWithLifecycle()
    val previewPositionMs by viewModel.previewPositionMs.collectAsStateWithLifecycle()
    val isRecordingVoice by viewModel.isRecordingVoice.collectAsStateWithLifecycle()
    val recordingAmplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val recordingElapsedMs by viewModel.recordingElapsedMs.collectAsStateWithLifecycle()
    val isPlayingVoiceClip by viewModel.isPlayingVoiceClip.collectAsStateWithLifecycle()
    val liveVoiceState by viewModel.liveVoiceState.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var chatInput by remember { mutableStateOf("") }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSocialExportSheet by remember { mutableStateOf(false) }
    var targetSceneIdForMedia by remember { mutableStateOf<String?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var activeAiDialog by remember { mutableStateOf<Pair<AiDialogType, StoryScene>?>(null) }
    var speechWarning by remember { mutableStateOf<String?>(null) }

    // Zero-permission Photo Picker for photos
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importGalleryMedia(uris, isVideo = false, targetSceneId = targetSceneIdForMedia)
        }
        targetSceneIdForMedia = null
    }

    // Zero-permission Android Photo Picker connected to Google Photos cloud library
    val googlePhotosPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importGalleryMedia(
                uris = uris,
                isVideo = false,
                targetSceneId = targetSceneIdForMedia,
                fromGooglePhotos = true
            )
        }
        targetSceneIdForMedia = null
    }

    // Zero-permission Photo Picker for Reporte multi-image sectioning
    val reportExtraImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 3)
    ) { uris ->
        val sceneId = targetSceneIdForMedia
        if (sceneId != null && uris.isNotEmpty()) {
            viewModel.addExtraImagesToReportScene(sceneId, uris)
        }
        targetSceneIdForMedia = null
    }

    // Zero-permission Photo Picker for combining video clip + static image in Reporte
    val reportCompanionClipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val sceneId = targetSceneIdForMedia
        if (sceneId != null && uri != null) {
            viewModel.attachVideoClipToReportScene(sceneId, uri)
        }
        targetSceneIdForMedia = null
    }

    // Zero-permission Photo Picker for video clips
    val clipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importGalleryMedia(listOf(uri), isVideo = true, targetSceneId = targetSceneIdForMedia)
        }
        targetSceneIdForMedia = null
    }

    // Camera capture via FileProvider URI (no CAMERA permission needed)
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null) {
            viewModel.attachCapturedPhoto(file, targetSceneIdForMedia)
        }
        pendingCameraFile = null
        targetSceneIdForMedia = null
    }

    // Dictation launcher
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                chatInput = if (chatInput.isBlank()) spoken else "$chatInput $spoken"
            }
        }
    }

    // Runtime RECORD_AUDIO launcher for Live Voice conversation or scene recording
    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingMicAction?.invoke()
        } else {
            speechWarning = "Concede permiso de micrófono para usar voz en vivo o grabar narración."
        }
        pendingMicAction = null
    }

    val currentProject = project
    if (currentProject == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Cargando proyecto...")
        }
        return
    }

    val currentScene = currentProject.scenes.getOrNull(selectedSceneIndex)

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("editor_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Volver a proyectos"
                            )
                        }

                        OutlinedTextField(
                            value = currentProject.title,
                            onValueChange = { viewModel.updateTitle(it) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            textStyle = MaterialTheme.typography.titleMedium
                        )

                        val exportedReady = currentProject.exportStatus == ExportStatus.EXPORTED &&
                            !currentProject.exportedVideoPath.isNullOrBlank() &&
                            File(currentProject.exportedVideoPath).exists()
                        if (exportedReady) {
                            IconButton(
                                onClick = { showSocialExportSheet = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("editor_export_social_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = stringResource(R.string.export_social_action),
                                    tint = StudioEmerald
                                )
                            }
                        }

                        // Live Voice API (gemini-3.8-live) toggle
                        val isLiveActive = liveVoiceState is LiveVoiceState.Active || liveVoiceState is LiveVoiceState.Connecting
                        IconButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    viewModel.toggleLiveVoiceConversation()
                                } else {
                                    pendingMicAction = { viewModel.toggleLiveVoiceConversation() }
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("live_voice_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = "Conversación por voz en vivo (Gemini Live)",
                                tint = if (isLiveActive) StudioEmerald else StudioAmber
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val modeColor = if (currentProject.mode == StoryMode.TRIBUTE) StudioCoral else StudioReportCyan
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = modeColor.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = currentProject.mode.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = modeColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = if (useAi) StudioAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (useAi) "IA activa" else "Modo local",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Switch(
                                checked = useAi,
                                onCheckedChange = { viewModel.setUseAi(it) }
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            // Persistent Bottom Bar with Subtítulos, Audio, and Construir video
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { showSubtitleSheet = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("subtitles_button"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_subtitles),
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    OutlinedButton(
                        onClick = { showAudioSheet = true },
                        modifier = Modifier
                            .weight(0.85f)
                            .height(50.dp)
                            .testTag("audio_button"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_audio),
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Button(
                        onClick = { viewModel.buildVerticalVideo { /* Dialog opens via exportState */ } },
                        modifier = Modifier
                            .weight(1.25f)
                            .height(50.dp)
                            .testTag("build_video_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioCoral,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.action_build_video),
                            maxLines = 1,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
            ) {
                if (aiBusyLabel != null) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = StudioCoral
                    )
                    Text(
                        text = aiBusyLabel!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioAmber,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                (aiError ?: speechWarning)?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                viewModel.dismissError()
                                speechWarning = null
                            }) {
                                Text("OK")
                            }
                        }
                    }
                }

                statusBanner?.let { banner ->
                    Surface(
                        color = StudioEmerald.copy(alpha = 0.14f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioEmerald,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.dismissBanner() }) {
                                Text("OK")
                            }
                        }
                    }
                }

                if (liveVoiceState is LiveVoiceState.Active || liveVoiceState is LiveVoiceState.Connecting) {
                    Surface(
                        color = StudioEmerald.copy(alpha = 0.16f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (liveVoiceState is LiveVoiceState.Connecting) {
                                    "Conectando con Gemini Live..."
                                } else {
                                    "Gemini Live activo — habla para conversar sobre tu historia"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioEmerald,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.toggleLiveVoiceConversation() }) {
                                Text("Colgar")
                            }
                        }
                    }
                } else if (liveVoiceState is LiveVoiceState.Error) {
                    Text(
                        text = (liveVoiceState as LiveVoiceState.Error).message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                VerticalPreviewStage(
                    project = currentProject,
                    selectedSceneIndex = selectedSceneIndex,
                    isPlaying = isPreviewPlaying,
                    previewPositionMs = previewPositionMs,
                    onTogglePlay = { viewModel.togglePreviewPlayback() },
                    modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
                )

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = StudioCoral
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Chat y Guion") },
                        modifier = Modifier.testTag("tab_chat_script")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Escenas (${currentProject.scenes.size})") },
                        modifier = Modifier.testTag("tab_scenes")
                    )
                }

                if (selectedTab == 0) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            MediaAttachRow(
                                onPickPhotos = {
                                    targetSceneIdForMedia = null
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onPickGooglePhotos = {
                                    targetSceneIdForMedia = null
                                    googlePhotosPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                },
                                onTakePhoto = {
                                    targetSceneIdForMedia = null
                                    val req = viewModel.createCameraCaptureRequest()
                                    if (req != null) {
                                        pendingCameraFile = req.first
                                        cameraLauncher.launch(req.second)
                                    }
                                },
                                onPickClip = {
                                    targetSceneIdForMedia = null
                                    clipPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                    )
                                }
                            )
                        }

                        if (currentProject.mode == StoryMode.REPORT && useAi) {
                            item {
                                OutlinedButton(
                                    onClick = { viewModel.factCheckReportWithGoogleSearch() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("fact_check_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Public, contentDescription = null, tint = StudioReportCyan)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Verificar contexto con Google Search")
                                }
                            }
                        }

                        items(currentProject.chatMessages, key = { it.id }) { msg ->
                            ChatMessageBubble(message = msg)
                        }

                        item {
                            // Story dictation + text prompt composer
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = chatInput,
                                        onValueChange = { chatInput = it },
                                        label = { Text("Cuenta o dicta qué pasó...") },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("story_chat_input"),
                                        minLines = 2,
                                        maxLines = 4
                                    )
                                    IconButton(
                                        onClick = {
                                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                putExtra(
                                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                                )
                                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("es", "ES"))
                                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Dicta tu historia")
                                            }
                                            try {
                                                speechLauncher.launch(intent)
                                            } catch (_: ActivityNotFoundException) {
                                                speechWarning = "El dictado del sistema no está disponible; escribe tu historia o graba tu voz en Audio."
                                            }
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("dictate_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Mic,
                                            contentDescription = "Dictar historia",
                                            tint = StudioAmber
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            val msg = chatInput
                                            chatInput = ""
                                            viewModel.sendStoryChatMessage(msg, forceOffline = false)
                                        },
                                        enabled = chatInput.isNotBlank(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("send_story_chat_button"),
                                        colors = ButtonDefaults.buttonColors(containerColor = StudioCoral)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Proponer guion")
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val msg = chatInput
                                            chatInput = ""
                                            viewModel.sendStoryChatMessage(msg, forceOffline = true)
                                        },
                                        enabled = chatInput.isNotBlank(),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("offline_plan_button")
                                    ) {
                                        Text("Sin IA")
                                    }
                                }
                            }
                        }

                        item {
                            OutlinedTextField(
                                value = currentProject.scriptText,
                                onValueChange = { viewModel.updateFullScript(it) },
                                label = { Text("Guion completo editable") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("editable_script_field"),
                                minLines = 4,
                                maxLines = 8
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(currentProject.scenes, key = { _, s -> s.id }) { idx, scene ->
                            SceneEditorCard(
                                scene = scene,
                                index = idx,
                                totalCount = currentProject.scenes.size,
                                isSelected = idx == selectedSceneIndex,
                                mode = currentProject.mode,
                                isAiEnabled = useAi,
                                onSelect = { viewModel.selectScene(idx) },
                                onNarrationChanged = { text ->
                                    viewModel.updateSceneNarration(scene.id, text)
                                },
                                onMoveUp = { viewModel.moveSceneUp(idx) },
                                onMoveDown = { viewModel.moveSceneDown(idx) },
                                onPickPhotoForScene = {
                                    targetSceneIdForMedia = scene.id
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onAddReportImages = {
                                    targetSceneIdForMedia = scene.id
                                    reportExtraImagesLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onCombineReportClip = {
                                    targetSceneIdForMedia = scene.id
                                    reportCompanionClipLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                    )
                                },
                                onSelectReportLayout = { layout ->
                                    viewModel.setSceneReportLayout(scene.id, layout)
                                },
                                onRemoveExtraImage = { extraPath ->
                                    viewModel.removeExtraImageFromScene(scene.id, extraPath)
                                },
                                onAnalyzeImage = { viewModel.analyzeSelectedSceneImage(scene) },
                                onOpenGenerateImage = { activeAiDialog = AiDialogType.GENERATE to scene },
                                onOpenTransformPhoto = { activeAiDialog = AiDialogType.TRANSFORM to scene },
                                onOpenAnimateImage = { activeAiDialog = AiDialogType.ANIMATE to scene },
                                onRecordSceneVoice = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        viewModel.startRecordingSceneNarration(scene.id)
                                    } else {
                                        pendingMicAction = { viewModel.startRecordingSceneNarration(scene.id) }
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                onRemove = { viewModel.removeScene(scene.id) }
                            )
                        }

                        item {
                            OutlinedButton(
                                onClick = { viewModel.addBlankScene() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("add_scene_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Agregar escena")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSubtitleSheet) {
        SubtitleSettingsSheet(
            currentScene = currentScene,
            projectMode = currentProject.mode,
            projectDefaults = currentProject.subtitleSettings,
            onDismiss = { showSubtitleSheet = false },
            onApply = { settings, applyToAll ->
                viewModel.applySubtitleSettings(settings, applyToAll, currentScene?.id)
            }
        )
    }

    if (showAudioSheet) {
        AudioSettingsSheet(
            audioSettings = currentProject.audioSettings,
            projectMode = currentProject.mode,
            isRecordingVoice = isRecordingVoice,
            recordingAmplitude = recordingAmplitude,
            recordingElapsedMs = recordingElapsedMs,
            isPlayingRecordedClip = isPlayingVoiceClip,
            isAiEnabled = useAi,
            onUpdateAudio = { viewModel.updateAudioSettings(it) },
            onPreviewVoice = { profile, speed -> viewModel.previewSyntheticVoice(profile, speed) },
            onStartRecordVoice = { viewModel.startRecordingGlobalNarration() },
            onStopRecordVoice = { viewModel.stopRecordingNarration() },
            onTogglePlayRecordedVoice = { path -> viewModel.togglePlayRecordedVoice(path) },
            onPreviewMusic = { style -> viewModel.previewMusicTrack(style) },
            onStopMusicPreview = { viewModel.stopMusicSamplePreview() },
            onGenerateAiMusic = { prompt -> viewModel.generateAiMusicTrack(prompt) },
            onDismiss = { showAudioSheet = false }
        )
    }

    activeAiDialog?.let { (type, targetScene) ->
        when (type) {
            AiDialogType.GENERATE -> AiPromptDialog(
                title = "Generar imagen con IA",
                hint = "Describe la imagen para esta escena",
                initialValue = targetScene.narrationText,
                confirmLabel = "Generar",
                onDismiss = { activeAiDialog = null },
                onConfirm = { prompt ->
                    activeAiDialog = null
                    viewModel.generateAiImageForScene(targetScene.id, prompt)
                }
            )
            AiDialogType.TRANSFORM -> AiPromptDialog(
                title = "Transformar foto elegida",
                hint = "¿Cómo quieres transformar esta foto?",
                initialValue = "Estilo cinematográfico con iluminación cálida dorada",
                confirmLabel = "Transformar",
                onDismiss = { activeAiDialog = null },
                onConfirm = { instruction ->
                    activeAiDialog = null
                    viewModel.transformScenePhotoWithAi(targetScene, instruction)
                }
            )
            AiDialogType.ANIMATE -> AiPromptDialog(
                title = "Animar foto a clip",
                hint = "Describe el movimiento de la escena",
                initialValue = "Paneo cinematográfico suave y movimiento sutil",
                confirmLabel = "Animar",
                onDismiss = { activeAiDialog = null },
                onConfirm = { prompt ->
                    activeAiDialog = null
                    viewModel.animateSceneImageToVideo(targetScene, prompt)
                }
            )
        }
    }

    ExportProgressDialog(
        state = exportState,
        onPlayExported = {
            viewModel.dismissExportState()
            onOpenPlayer(currentProject.id)
        },
        onExportSocial = {
            viewModel.dismissExportState()
            showSocialExportSheet = true
        },
        onDismiss = { viewModel.dismissExportState() }
    )

    if (showSocialExportSheet) {
        val path = currentProject.exportedVideoPath
        val file = if (!path.isNullOrBlank()) File(path).takeIf { it.exists() } else null
        if (file != null) {
            SocialExportSheet(
                videoFile = file,
                projectTitle = currentProject.title,
                storage = storage,
                onDismiss = { showSocialExportSheet = false }
            )
        } else {
            showSocialExportSheet = false
        }
    }
}
