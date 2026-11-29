package com.example.ui.editor

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.ReportRenderLayout
import com.example.domain.model.SceneMediaType
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject
import com.example.domain.model.StoryScene
import com.example.domain.model.SubtitleSettings
import com.example.domain.sync.TimelineSyncEngine
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioReportCyan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun VerticalPreviewStage(
    project: StoryProject,
    selectedSceneIndex: Int,
    isPlaying: Boolean,
    previewPositionMs: Long,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scenes = project.scenes
    val (activeScene, sceneLocalMs) = remember(scenes, selectedSceneIndex, isPlaying, previewPositionMs) {
        if (scenes.isEmpty()) {
            null to 0L
        } else if (!isPlaying) {
            val s = scenes[selectedSceneIndex.coerceIn(0, scenes.lastIndex)]
            s to 200L
        } else {
            var acc = 0L
            var foundScene = scenes.last()
            var local = 0L
            for (s in scenes) {
                if (previewPositionMs < acc + s.durationMs) {
                    foundScene = s
                    local = (previewPositionMs - acc).coerceAtLeast(0L)
                    break
                }
                acc += s.durationMs
            }
            foundScene to local
        }
    }

    val effectiveSubSettings = activeScene?.subtitleOverride ?: project.subtitleSettings
    val activeSubtitleText = remember(activeScene, sceneLocalMs, isPlaying) {
        if (activeScene == null) null
        else if (isPlaying) {
            activeScene.subtitleBlocks.firstOrNull { sceneLocalMs in it.startMs..it.endMs }?.text
        } else {
            activeScene.subtitleBlocks.firstOrNull()?.text ?: activeScene.narrationText
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(178.dp)
                .aspectRatio(9f / 16f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF0D1017))
        ) {
            if (activeScene != null) {
                SceneMediaCanvas(
                    scene = activeScene,
                    isPlaying = isPlaying,
                    sceneProgress = if (activeScene.durationMs > 0L) {
                        (sceneLocalMs.toFloat() / activeScene.durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                )

                // Top & bottom scrims matching exported MP4
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x990D1017),
                                0.25f to Color.Transparent,
                                0.65f to Color.Transparent,
                                1.0f to Color(0xCC0D1017)
                            )
                        )
                )

                // Mandatory Reporte AI recreation badge
                if (project.mode == StoryMode.REPORT && activeScene.isAiRecreation) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xDD0F354A),
                        border = BorderStroke(1.dp, StudioReportCyan)
                    ) {
                        Text(
                            text = stringResource(R.string.ai_recreation_badge),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                            color = Color(0xFFC2E8FF),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                } else if (project.mode == StoryMode.REPORT &&
                    activeScene.reportLayout != ReportRenderLayout.SINGLE &&
                    activeScene.extraMediaPaths.isNotEmpty()
                ) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xCC111827),
                        border = BorderStroke(1.dp, StudioReportCyan.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = if (activeScene.reportLayout == ReportRenderLayout.VIDEO_PLUS_IMAGE) {
                                "VIDEO + EVIDENCIA"
                            } else {
                                "REPORTE ${1 + activeScene.extraMediaPaths.size} IMÁGENES"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                            color = Color(0xFFC2E8FF),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }

                // Subtitle overlay preview
                if (!activeSubtitleText.isNullOrBlank()) {
                    SubtitleOverlayPill(
                        text = activeSubtitleText,
                        settings = effectiveSubSettings,
                        scaleFactor = 0.56f,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 10.dp, vertical = 22.dp)
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = StudioCoral,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Vista 9:16",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = "Agrega fotos, clips o dicta tu historia",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (scenes.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    shape = CircleShape,
                    color = Color(0xAA141924)
                ) {
                    IconButton(
                        onClick = onTogglePlay,
                        modifier = Modifier
                            .size(40.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("preview_play_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pausar vista previa" else "Reproducir vista previa",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        if (scenes.isNotEmpty()) {
            val total = project.totalDurationMs.coerceAtLeast(1L)
            val progress = if (isPlaying) (previewPositionMs.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = TimelineSyncEngine.formatDuration(if (isPlaying) previewPositionMs else 0L),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = StudioCoral,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Text(
                    text = TimelineSyncEngine.formatDuration(project.totalDurationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun SceneMediaCanvas(
    scene: StoryScene,
    isPlaying: Boolean,
    sceneProgress: Float,
    modifier: Modifier = Modifier
) {
    val zoom by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f + (0.06f * sceneProgress) else 1.0f,
        label = "kenBurnsZoom"
    )
    val path = scene.mediaPath
    val isVideo = scene.mediaType == SceneMediaType.VIDEO_CLIP ||
        scene.mediaType == SceneMediaType.AI_ANIMATED_CLIP
    val validExtras = scene.extraMediaPaths.filter { File(it).exists() }

    if (scene.reportLayout == ReportRenderLayout.VIDEO_PLUS_IMAGE &&
        !path.isNullOrBlank() && File(path).exists() && validExtras.isNotEmpty()
    ) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF0D1017)),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.58f)
            ) {
                SingleMediaPanel(
                    path = path,
                    isVideo = isVideo,
                    contentDesc = scene.title,
                    zoom = zoom,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.42f),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                validExtras.take(2).forEach { extraPath ->
                    SingleMediaPanel(
                        path = extraPath,
                        isVideo = false,
                        contentDesc = scene.title,
                        zoom = 1f,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }
    } else if (scene.reportLayout == ReportRenderLayout.MULTI_IMAGE_COLLAGE &&
        !path.isNullOrBlank() && File(path).exists() && validExtras.isNotEmpty()
    ) {
        val panels = (listOf(path) + validExtras).take(4)
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF0D1017)),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            when (panels.size) {
                2 -> {
                    panels.forEach { p ->
                        SingleMediaPanel(
                            path = p,
                            isVideo = p == path && isVideo,
                            contentDesc = scene.title,
                            zoom = zoom,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
                3 -> {
                    SingleMediaPanel(
                        path = panels[0],
                        isVideo = isVideo,
                        contentDesc = scene.title,
                        zoom = zoom,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.55f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.45f),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        panels.drop(1).forEach { p ->
                            SingleMediaPanel(
                                path = p,
                                isVideo = false,
                                contentDesc = scene.title,
                                zoom = 1f,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        SingleMediaPanel(
                            path = panels[0],
                            isVideo = isVideo,
                            contentDesc = scene.title,
                            zoom = zoom,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        SingleMediaPanel(
                            path = panels[1],
                            isVideo = false,
                            contentDesc = scene.title,
                            zoom = 1f,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        SingleMediaPanel(
                            path = panels[2],
                            isVideo = false,
                            contentDesc = scene.title,
                            zoom = 1f,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        SingleMediaPanel(
                            path = panels[3],
                            isVideo = false,
                            contentDesc = scene.title,
                            zoom = 1f,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }
    } else if (!path.isNullOrBlank() && File(path).exists()) {
        SingleMediaPanel(
            path = path,
            isVideo = isVideo,
            contentDesc = scene.title,
            zoom = zoom,
            modifier = modifier.fillMaxSize()
        )
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF1D2433), Color(0xFF4A1B10))
                    )
                )
        )
    }
}

@Composable
private fun SingleMediaPanel(
    path: String,
    isVideo: Boolean,
    contentDesc: String,
    zoom: Float,
    modifier: Modifier = Modifier
) {
    if (isVideo) {
        var thumb by remember(path) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(path) {
            thumb = withContext(Dispatchers.IO) {
                runCatching {
                    val r = MediaMetadataRetriever()
                    try {
                        r.setDataSource(path)
                        r.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    } finally {
                        r.release()
                    }
                }.getOrNull()
            }
        }
        if (thumb != null) {
            Image(
                bitmap = thumb!!.asImageBitmap(),
                contentDescription = contentDesc,
                contentScale = ContentScale.Crop,
                modifier = modifier.graphicsLayer(scaleX = zoom, scaleY = zoom)
            )
        } else {
            Box(
                modifier = modifier.background(Color(0xFF1D2433)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = StudioCoral
                )
            }
        }
    } else {
        AsyncImage(
            model = File(path),
            contentDescription = contentDesc,
            contentScale = ContentScale.Crop,
            modifier = modifier.graphicsLayer(scaleX = zoom, scaleY = zoom)
        )
    }
}

@Composable
fun SubtitleOverlayPill(
    text: String,
    settings: SubtitleSettings,
    scaleFactor: Float = 0.65f,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = Color(0xCC0D1017)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = (settings.fontSizeSp * scaleFactor).coerceIn(10f, 24f).sp,
            lineHeight = (settings.fontSizeSp * scaleFactor * 1.25f).coerceIn(13f, 30f).sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = settings.maxLines.coerceIn(1, 4),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
