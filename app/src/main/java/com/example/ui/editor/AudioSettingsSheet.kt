package com.example.ui.editor

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.domain.model.AudioSettings
import com.example.domain.model.MusicStyle
import com.example.domain.model.StoryMode
import com.example.domain.model.VoiceProfile
import com.example.domain.sync.TimelineSyncEngine
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioReportCyan
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioSettingsSheet(
    audioSettings: AudioSettings,
    projectMode: StoryMode,
    isRecordingVoice: Boolean,
    recordingAmplitude: Float,
    recordingElapsedMs: Long,
    isPlayingRecordedClip: Boolean,
    isAiEnabled: Boolean,
    onUpdateAudio: (AudioSettings) -> Unit,
    onPreviewVoice: (VoiceProfile, Float) -> Unit,
    onStartRecordVoice: () -> Unit,
    onStopRecordVoice: () -> Unit,
    onTogglePlayRecordedVoice: (String?) -> Unit,
    onPreviewMusic: (MusicStyle) -> Unit,
    onStopMusicPreview: () -> Unit,
    onGenerateAiMusic: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var localAudio by remember(audioSettings) { mutableStateOf(audioSettings) }
    var lyriaPrompt by remember {
        mutableStateOf(
            if (projectMode == StoryMode.REPORT) "Pulso informativo discreto y moderno"
            else "Música emotiva acústica cálida para recuerdos"
        )
    }
    var micDeniedMessage by remember { mutableStateOf<String?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micDeniedMessage = null
            onStartRecordVoice()
        } else {
            micDeniedMessage = "Concede el permiso de micrófono para grabar tu propia voz."
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = {
            onStopMusicPreview()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Audio, Voz y Música",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            // ---- Narrator Voice ----
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = StudioCoral)
                Text(
                    text = "Voz del narrador",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VoiceProfile.entries.forEach { profile ->
                    FilterChip(
                        selected = localAudio.voiceProfile == profile,
                        onClick = {
                            localAudio = localAudio.copy(voiceProfile = profile)
                            onUpdateAudio(localAudio)
                        },
                        label = { Text(profile.label) },
                        modifier = Modifier.testTag("voice_chip_${profile.name.lowercase()}")
                    )
                }
            }

            if (localAudio.voiceProfile != VoiceProfile.USER_RECORDING) {
                OutlinedButton(
                    onClick = { onPreviewVoice(localAudio.voiceProfile, localAudio.voiceSpeed) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("preview_voice_sample_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Escuchar muestra de «${localAudio.voiceProfile.label}»")
                }
            } else {
                // User microphone recording panel
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, StudioCoral.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isRecordingVoice) {
                                    "Grabando... ${TimelineSyncEngine.formatDuration(recordingElapsedMs)}"
                                } else if (!localAudio.userRecordingPath.isNullOrBlank()) {
                                    "Grabación lista (${TimelineSyncEngine.formatDuration(localAudio.userRecordingDurationMs)})"
                                } else {
                                    "Graba tu narración directamente"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isRecordingVoice) StudioCoral else MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = if (isRecordingVoice) StudioCoral else StudioAmber
                            )
                        }

                        if (isRecordingVoice) {
                            LinearProgressIndicator(
                                progress = { recordingAmplitude.coerceIn(0.05f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = StudioCoral
                            )
                        }

                        micDeniedMessage?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (isRecordingVoice) {
                                        onStopRecordVoice()
                                    } else {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) onStartRecordVoice()
                                        else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("record_voice_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isRecordingVoice) MaterialTheme.colorScheme.error else StudioCoral
                                )
                            ) {
                                Icon(
                                    imageVector = if (isRecordingVoice) Icons.Default.Stop else Icons.Default.Mic,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isRecordingVoice) "Detener" else "Grabar voz")
                            }

                            if (!localAudio.userRecordingPath.isNullOrBlank() && !isRecordingVoice) {
                                OutlinedButton(
                                    onClick = { onTogglePlayRecordedVoice(localAudio.userRecordingPath) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("play_recorded_voice_button")
                                ) {
                                    Icon(
                                        imageVector = if (isPlayingRecordedClip) Icons.Default.Stop else Icons.Default.PlayArrow,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isPlayingRecordedClip) "Parar" else "Escuchar")
                                }
                            }
                        }
                    }
                }
            }

            // Voice timing & volume controls
            SliderSettingRow(
                label = "Velocidad de voz",
                valueLabel = "${"%.2f".format(localAudio.voiceSpeed)}x",
                value = localAudio.voiceSpeed,
                range = 0.7f..1.5f,
                onValueChange = {
                    localAudio = localAudio.copy(voiceSpeed = it)
                    onUpdateAudio(localAudio)
                }
            )

            SliderSettingRow(
                label = "Duración objetivo de la narración",
                valueLabel = if (localAudio.targetDurationSec <= 1f) "Automática" else "${localAudio.targetDurationSec.roundToInt()} s",
                value = localAudio.targetDurationSec,
                range = 0f..90f,
                onValueChange = {
                    val snapped = if (it < 8f) 0f else it
                    localAudio = localAudio.copy(targetDurationSec = snapped)
                    onUpdateAudio(localAudio)
                }
            )

            SliderSettingRow(
                label = "Volumen de la voz",
                valueLabel = "${(localAudio.voiceVolume * 100).roundToInt()}%",
                value = localAudio.voiceVolume,
                range = 0f..1.25f,
                onValueChange = {
                    localAudio = localAudio.copy(voiceVolume = it)
                    onUpdateAudio(localAudio)
                }
            )

            SliderSettingRow(
                label = "Pausa entre frases",
                valueLabel = "${"%.2f".format(localAudio.phrasePauseSec)} s",
                value = localAudio.phrasePauseSec,
                range = 0.1f..1.5f,
                onValueChange = {
                    localAudio = localAudio.copy(phrasePauseSec = it)
                    onUpdateAudio(localAudio)
                }
            )

            SliderSettingRow(
                label = "Silencio entre escenas",
                valueLabel = "${"%.2f".format(localAudio.sceneSilenceSec)} s",
                value = localAudio.sceneSilenceSec,
                range = 0.0f..2.0f,
                onValueChange = {
                    localAudio = localAudio.copy(sceneSilenceSec = it)
                    onUpdateAudio(localAudio)
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            // ---- Background Music ----
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = StudioAmber)
                Text(
                    text = "Música de fondo",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (projectMode == StoryMode.REPORT) {
                Text(
                    text = "En modo Reporte se sugiere una narración sobria y pista «Noticia» discreta opcional.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioReportCyan
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MusicStyle.entries.forEach { style ->
                    val isSelected = localAudio.musicStyle == style
                    Surface(
                        onClick = {
                            localAudio = localAudio.copy(musicStyle = style)
                            onUpdateAudio(localAudio)
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) StudioCoral.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) StudioCoral else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("music_style_${style.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = style.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = style.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (style != MusicStyle.NONE) {
                                IconButton(
                                    onClick = { onPreviewMusic(style) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("preview_music_${style.name.lowercase()}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Escuchar pista ${style.label}",
                                        tint = StudioAmber
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (localAudio.musicStyle == MusicStyle.AI_CUSTOM && isAiEnabled) {
                OutlinedTextField(
                    value = lyriaPrompt,
                    onValueChange = { lyriaPrompt = it },
                    label = { Text("Estilo musical para Lyria") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onGenerateAiMusic(lyriaPrompt) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = StudioAmber, contentColor = Color.Black)
                ) {
                    Text("Generar pista con Lyria")
                }
            }

            if (localAudio.musicStyle != MusicStyle.NONE) {
                SliderSettingRow(
                    label = "Volumen de música",
                    valueLabel = "${(localAudio.musicVolume * 100).roundToInt()}%",
                    value = localAudio.musicVolume,
                    range = 0f..1.0f,
                    onValueChange = {
                        localAudio = localAudio.copy(musicVolume = it)
                        onUpdateAudio(localAudio)
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bajar música al hablar",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Atenúa la música automáticamente durante la narración.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = localAudio.autoDucking,
                        onCheckedChange = {
                            localAudio = localAudio.copy(autoDucking = it)
                            onUpdateAudio(localAudio)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = StudioEmerald),
                        modifier = Modifier.testTag("auto_ducking_switch")
                    )
                }
            }

            Button(
                onClick = {
                    onStopMusicPreview()
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("close_audio_sheet_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = StudioCoral)
            ) {
                Text("Listo — Escenas y subtítulos sincronizados")
            }
        }
    }
}
