package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryScene
import com.example.domain.model.SubtitleSettings
import com.example.domain.sync.TimelineSyncEngine
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioReportCyan
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitleSettingsSheet(
    currentScene: StoryScene?,
    projectMode: StoryMode,
    projectDefaults: SubtitleSettings,
    onDismiss: () -> Unit,
    onApply: (settings: SubtitleSettings, applyToAll: Boolean) -> Unit
) {
    val initial = currentScene?.subtitleOverride ?: projectDefaults
    var settings by remember(currentScene?.id, initial) { mutableStateOf(initial) }

    val previewText = currentScene?.narrationText?.ifBlank {
        "Así lucirán tus subtítulos sobre la escena actual."
    } ?: "Así lucirán tus subtítulos sobre la escena actual."
    val sceneDurMs = currentScene?.durationMs ?: 4500L

    val previewBlocks = remember(settings, previewText, sceneDurMs) {
        TimelineSyncEngine.generateSubtitleBlocks(
            narrationText = previewText,
            sceneDurationMs = sceneDurMs,
            settings = settings
        )
    }

    var blockIdx by remember { mutableIntStateOf(0) }
    LaunchedEffect(previewBlocks, settings.blockDurationSec, settings.blockGapSec) {
        blockIdx = 0
        if (previewBlocks.size > 1) {
            while (true) {
                val active = previewBlocks[blockIdx % previewBlocks.size]
                val dur = (active.endMs - active.startMs).coerceIn(600L, 6000L)
                delay(dur)
                val gapMs = (settings.blockGapSec * 1000L).toLong().coerceAtLeast(0L)
                if (gapMs > 0L) delay(gapMs)
                blockIdx = (blockIdx + 1) % previewBlocks.size
            }
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Ajustes de subtítulos",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Live preview on the current scene
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .aspectRatio(9f / 16f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0D1017))
                ) {
                    if (currentScene != null) {
                        SceneMediaCanvas(
                            scene = currentScene,
                            isPlaying = false,
                            sceneProgress = 0f
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color(0xBB0D1017))
                                )
                            )
                    )
                    if (projectMode == StoryMode.REPORT && currentScene?.isAiRecreation == true) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp),
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xDD0F354A),
                            border = BorderStroke(1.dp, StudioReportCyan)
                        ) {
                            Text(
                                text = stringResource(R.string.ai_recreation_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFC2E8FF),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }

                    val activeText = previewBlocks.getOrNull(blockIdx)?.text ?: previewText
                    SubtitleOverlayPill(
                        text = activeText,
                        settings = settings,
                        scaleFactor = 0.50f,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 6.dp, vertical = 14.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Vista previa en vivo",
                        style = MaterialTheme.typography.titleMedium,
                        color = StudioAmber
                    )
                    Text(
                        text = "Bloques generados: ${previewBlocks.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = currentScene?.title ?: "Escena actual",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Font size
            SliderSettingRow(
                label = "Tamaño de letra",
                valueLabel = "${settings.fontSizeSp.roundToInt()} sp",
                value = settings.fontSizeSp,
                range = 16f..34f,
                onValueChange = { settings = settings.copy(fontSizeSp = it) }
            )

            // Block duration
            SliderSettingRow(
                label = "Segundos por bloque",
                valueLabel = "${"%.1f".format(settings.blockDurationSec)} s",
                value = settings.blockDurationSec,
                range = 1.2f..6.0f,
                onValueChange = { settings = settings.copy(blockDurationSec = it) }
            )

            // Max words per block
            SliderSettingRow(
                label = "Máximo de palabras por bloque",
                valueLabel = "${settings.maxWordsPerBlock} palabras",
                value = settings.maxWordsPerBlock.toFloat(),
                range = 3f..12f,
                steps = 8,
                onValueChange = { settings = settings.copy(maxWordsPerBlock = it.roundToInt()) }
            )

            // Lines shown at once
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Líneas a la vez",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3).forEach { lineCount ->
                        FilterChip(
                            selected = settings.maxLines == lineCount,
                            onClick = { settings = settings.copy(maxLines = lineCount) },
                            label = { Text("$lineCount ${if (lineCount == 1) "línea" else "líneas"}") }
                        )
                    }
                }
            }

            // Interval between blocks
            SliderSettingRow(
                label = "Intervalo entre bloques",
                valueLabel = "${"%.2f".format(settings.blockGapSec)} s",
                value = settings.blockGapSec,
                range = 0.0f..1.0f,
                onValueChange = { settings = settings.copy(blockGapSec = it) }
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onApply(settings, false)
                        onDismiss()
                    },
                    enabled = currentScene != null,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("apply_subtitles_scene_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Solo esta escena")
                }

                Button(
                    onClick = {
                        onApply(settings, true)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("apply_subtitles_all_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCoral)
                ) {
                    Text("Todo el video")
                }
            }
        }
    }
}

@Composable
fun SliderSettingRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                color = StudioAmber
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = StudioCoral,
                activeTrackColor = StudioCoral
            )
        )
    }
}
