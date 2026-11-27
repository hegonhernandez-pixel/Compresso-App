package com.example.engine

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.domain.model.StoryMode
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "LiveStorySession"

sealed interface LiveVoiceState {
    data object Idle : LiveVoiceState
    data object Connecting : LiveVoiceState
    data object Active : LiveVoiceState
    data class Error(val message: String) : LiveVoiceState
}

@OptIn(PublicPreviewAPI::class)
class LiveStorySessionManager(private val context: Context) {

    private val _state = MutableStateFlow<LiveVoiceState>(LiveVoiceState.Idle)
    val state: StateFlow<LiveVoiceState> = _state.asStateFlow()

    private var activeSession: LiveSession? = null
    private var sessionJob: Job? = null

    @OptIn(PublicPreviewAPI::class)
    @SuppressLint("MissingPermission")
    fun startConversation(scope: CoroutineScope, mode: StoryMode, storyContext: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            _state.value = LiveVoiceState.Error("Se requiere permiso de micrófono para conversar por voz.")
            return
        }

        stopConversation()
        sessionJob = scope.launch(Dispatchers.IO) {
            _state.value = LiveVoiceState.Connecting
            try {
                val modeNote = when (mode) {
                    StoryMode.TRIBUTE -> "Ayuda al usuario a recordar detalles emotivos para un homenaje en video vertical."
                    StoryMode.REPORT -> "Ayuda al usuario a precisar los hechos (qué, quién, cuándo, dónde) para un reporte objetivo."
                }
                val instruction = content {
                    text(
                        "Eres el productor de voz de CompressOS Studio. Habla en español claro y conciso. " +
                            "$modeNote Contexto actual de la historia: $storyContext"
                    )
                }

                val session = withTimeout(25_000L) {
                    try {
                        val primaryModel = Firebase.ai.liveModel(
                            modelName = "gemini-3.8-live",
                            generationConfig = liveGenerationConfig {
                                responseModality = ResponseModality.AUDIO
                                speechConfig = SpeechConfig(voice = Voice("AOEDE"))
                            },
                            systemInstruction = instruction
                        )
                        primaryModel.connect()
                    } catch (primaryErr: Exception) {
                        if (primaryErr is CancellationException) throw primaryErr
                        Log.w(TAG, "Primary Live model unavailable, trying native audio preview", primaryErr)
                        val fallbackModel = Firebase.ai.liveModel(
                            modelName = "gemini-2.5-flash-native-audio-preview-12-2025",
                            generationConfig = liveGenerationConfig {
                                responseModality = ResponseModality.AUDIO
                                speechConfig = SpeechConfig(voice = Voice("AOEDE"))
                            },
                            systemInstruction = instruction
                        )
                        fallbackModel.connect()
                    }
                }
                activeSession = session
                _state.value = LiveVoiceState.Active
                session.startAudioConversation()
            } catch (e: CancellationException) {
                _state.value = LiveVoiceState.Idle
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live API conversation error", e)
                _state.value = LiveVoiceState.Error(
                    e.localizedMessage ?: "No fue posible iniciar la conversación en vivo."
                )
            }
        }
    }

    fun stopConversation() {
        sessionJob?.cancel()
        sessionJob = null
        val sessionToClose = activeSession
        activeSession = null
        if (sessionToClose != null) {
            runCatching { sessionToClose.stopAudioConversation() }
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { sessionToClose.close() }
            }
        }
        _state.value = LiveVoiceState.Idle
    }
}
