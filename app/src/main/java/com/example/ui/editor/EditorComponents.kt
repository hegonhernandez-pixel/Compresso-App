package com.example.ui.editor

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.ChatMessage
import com.example.domain.model.MediaProvider
import com.example.domain.model.ReportRenderLayout
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryScene
import com.example.domain.sync.TimelineSyncEngine
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioReportCyan
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaAttachRow(
    onPickPhotos: () -> Unit,
    onPickGooglePhotos: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickClip: () -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onPickPhotos,
            modifier = Modifier
                .height(48.dp)
                .testTag("pick_photos_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Fotos")
        }
        OutlinedButton(
            onClick = onPickGooglePhotos,
            modifier = Modifier
                .height(48.dp)
                .testTag("pick_google_photos_button"),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.6f))
        ) {
            Icon(
                Icons.Default.PhotoLibrary,
                contentDescription = null,
                tint = StudioAmber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Google Fotos")
        }
        OutlinedButton(
            onClick = onTakePhoto,
            modifier = Modifier
                .height(48.dp)
                .testTag("take_photo_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Cámara")
        }
        OutlinedButton(
            onClick = onPickClip,
            modifier = Modifier
                .height(48.dp)
                .testTag("pick_clip_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Clip")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatMessageBubble(message: ChatMessage) {
    val context = LocalContext.current
    val bgColor = if (message.isUser) {
        StudioCoral.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val borderColor = if (message.isUser) {
        StudioCoral.copy(alpha = 0.4f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (message.isUser) "Tú" else "CompressOS Estudio",
                style = MaterialTheme.typography.labelSmall,
                color = if (message.isUser) StudioAmber else StudioReportCyan
            )
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (message.sources.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    message.sources.forEach { src ->
                        Surface(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src.url)))
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = StudioReportCyan.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, StudioReportCyan.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = src.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioReportCyan,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SceneEditorCard(
    scene: StoryScene,
    index: Int,
    totalCount: Int,
    isSelected: Boolean,
    mode: StoryMode,
    isAiEnabled: Boolean,
    onSelect: () -> Unit,
    onNarrationChanged: (String) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onPickPhotoForScene: () -> Unit,
    onAddReportImages: () -> Unit,
    onCombineReportClip: () -> Unit,
    onSelectReportLayout: (ReportRenderLayout) -> Unit,
    onRemoveExtraImage: (String) -> Unit,
    onAnalyzeImage: () -> Unit,
    onOpenGenerateImage: () -> Unit,
    onOpenTransformPhoto: () -> Unit,
    onOpenAnimateImage: () -> Unit,
    onRecordSceneVoice: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("scene_card_$index"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) StudioCoral else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 58.dp, height = 84.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onPickPhotoForScene() }
                ) {
                    SceneMediaCanvas(
                        scene = scene,
                        isPlaying = false,
                        sceneProgress = 0f,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = StudioCoral.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "Escena ${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioCoral,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = StudioAmber.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = TimelineSyncEngine.formatDuration(scene.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioAmber,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (scene.mediaProvider == MediaProvider.GOOGLE_PHOTOS) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = StudioEmerald.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "Google Fotos",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioEmerald,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = scene.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Text(
                        text = scene.mediaType.label +
                            if (mode == StoryMode.REPORT && scene.isAiRecreation) " · Marcada en pantalla" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (scene.isAiRecreation) StudioReportCyan else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = index > 0,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("move_up_scene_$index")
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Subir escena")
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = index < totalCount - 1,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("move_down_scene_$index")
                    ) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "Bajar escena")
                    }
                }
            }

            OutlinedTextField(
                value = scene.narrationText,
                onValueChange = onNarrationChanged,
                label = { Text("Narración y subtítulos") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scene_narration_input_$index"),
                minLines = 2,
                maxLines = 4
            )

            // Reporte mode: section into multiple images or joint video + static image rendering
            if (mode == StoryMode.REPORT) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, StudioReportCyan.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Composición del reporte (renderizado conjunto)",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioReportCyan
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ReportRenderLayout.entries.forEach { layoutOption ->
                                FilterChip(
                                    selected = scene.reportLayout == layoutOption,
                                    onClick = { onSelectReportLayout(layoutOption) },
                                    label = { Text(layoutOption.label) },
                                    modifier = Modifier.testTag("report_layout_${layoutOption.name}_$index")
                                )
                            }
                        }

                        if (scene.extraMediaPaths.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                scene.extraMediaPaths.forEach { extraPath ->
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.Black)
                                    ) {
                                        AsyncImage(
                                            model = File(extraPath),
                                            contentDescription = "Evidencia adicional",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Surface(
                                            onClick = { onRemoveExtraImage(extraPath) },
                                            shape = CircleShape,
                                            color = Color(0xCC0D1017),
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(2.dp)
                                                .size(20.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Quitar imagen adicional",
                                                tint = Color.White,
                                                modifier = Modifier.padding(2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = onAddReportImages,
                                modifier = Modifier
                                    .height(44.dp)
                                    .testTag("report_add_images_$index"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Collections, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Seccionar imágenes")
                            }
                            OutlinedButton(
                                onClick = onCombineReportClip,
                                modifier = Modifier
                                    .height(44.dp)
                                    .testTag("report_combine_clip_$index"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Video + Imagen")
                            }
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(
                    onClick = onPickPhotoForScene,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Cambiar medio")
                }

                TextButton(
                    onClick = onRecordSceneVoice,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (scene.recordedAudioDurationMs > 0L) "Regrabar voz" else "Grabar voz")
                }

                if (isAiEnabled) {
                    TextButton(
                        onClick = onOpenGenerateImage,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Generar IA")
                    }

                    if (!scene.mediaPath.isNullOrBlank()) {
                        TextButton(
                            onClick = onOpenTransformPhoto,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Transformar")
                        }
                        TextButton(
                            onClick = onAnalyzeImage,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Analizar")
                        }
                        TextButton(
                            onClick = onOpenAnimateImage,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Animar")
                        }
                    }
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = "Eliminar escena",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
fun AiPromptDialog(
    title: String,
    hint: String,
    initialValue: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(hint) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value) },
                enabled = value.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = StudioCoral)
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun ExportProgressDialog(
    state: ExportUiState,
    onPlayExported: () -> Unit,
    onExportSocial: () -> Unit,
    onDismiss: () -> Unit
) {
    when (state) {
        ExportUiState.Idle -> Unit
        is ExportUiState.Building -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Construyendo MP4 9:16") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(state.stepLabel)
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = StudioCoral
                        )
                        Text(
                            text = "${(state.progress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioAmber
                        )
                    }
                },
                confirmButton = {}
            )
        }
        is ExportUiState.Success -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = StudioEmerald,
                        modifier = Modifier.size(36.dp)
                    )
                },
                title = { Text("Video vertical 9:16 listo") },
                text = {
                    val kb = (state.result.fileSizeBytes / 1024L).coerceAtLeast(1L)
                    Text(
                        "Duración: ${TimelineSyncEngine.formatDuration(state.result.durationMs)} · " +
                            "${state.result.width}x${state.result.height} · ${kb} KB"
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onPlayExported,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                        modifier = Modifier.testTag("export_dialog_play_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reproducir")
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(
                            onClick = onExportSocial,
                            modifier = Modifier.testTag("export_dialog_social_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Redes sociales")
                        }
                        TextButton(onClick = onDismiss) { Text("Cerrar") }
                    }
                }
            )
        }
        is ExportUiState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("No se pudo exportar") },
                text = { Text(state.message) },
                confirmButton = {
                    Button(onClick = onDismiss) { Text("Entendido") }
                }
            )
        }
    }
}
