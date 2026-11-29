package com.example

import android.content.Context
import com.example.auth.AuthSessionManager
import com.example.data.local.AppDatabase
import com.example.data.local.MediaStorageManager
import com.example.data.local.ProjectRepository
import com.example.data.remote.CloudStoryRepository
import com.example.engine.AndroidMediaCodecVideoPipeline
import com.example.engine.FirebaseImageMediaEngine
import com.example.engine.FirebaseStoryChatEngine
import com.example.engine.HybridVoiceSynthesisEngine
import com.example.engine.ImageMediaEngine
import com.example.engine.LiveStorySessionManager
import com.example.engine.MusicEngine
import com.example.engine.ProceduralAndAiMusicEngine
import com.example.engine.SharedAudioPreviewPlayer
import com.example.engine.StoryChatEngine
import com.example.engine.VideoAssemblyPipeline
import com.example.engine.VoiceRecorderManager
import com.example.engine.VoiceSynthesisEngine

/**
 * Dependency container wiring auth, persistence, and replaceable engine implementations.
 * Swap videoPipeline / chatEngine / imageEngine here to plug in native C++/Vulkan
 * or CompressOS pipeline modules.
 */
class StudioAppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    val storage: MediaStorageManager by lazy { MediaStorageManager(appContext) }
    val cloudRepository: CloudStoryRepository by lazy { CloudStoryRepository(appContext) }
    val authSessionManager: AuthSessionManager by lazy {
        AuthSessionManager(appContext, cloudRepository)
    }
    val repository: ProjectRepository by lazy {
        ProjectRepository(
            dao = database.storyDao(),
            storage = storage,
            cloudRepository = cloudRepository,
            authUidProvider = { authSessionManager.currentUidOrNull }
        )
    }

    var chatEngine: StoryChatEngine = FirebaseStoryChatEngine()
    var imageEngine: ImageMediaEngine = FirebaseImageMediaEngine()
    var voiceEngine: VoiceSynthesisEngine = HybridVoiceSynthesisEngine(appContext)
    var musicEngine: MusicEngine = ProceduralAndAiMusicEngine(appContext)
    var videoPipeline: VideoAssemblyPipeline =
        AndroidMediaCodecVideoPipeline(appContext, voiceEngine, musicEngine)

    val voiceRecorder: VoiceRecorderManager by lazy { VoiceRecorderManager(appContext) }
    val liveSessionManager: LiveStorySessionManager by lazy { LiveStorySessionManager(appContext) }
    val previewPlayer: SharedAudioPreviewPlayer by lazy {
        SharedAudioPreviewPlayer(appContext, voiceEngine, musicEngine)
    }
}
