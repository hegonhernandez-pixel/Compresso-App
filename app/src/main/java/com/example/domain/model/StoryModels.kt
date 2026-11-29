package com.example.domain.model

import java.util.UUID

enum class StoryMode(val label: String, val tagline: String) {
    TRIBUTE("Homenaje", "Fotos originales primero y tono emotivo"),
    REPORT("Reporte", "Fiel a tus hechos con aviso en recreaciones IA")
}

enum class ExportStatus(val label: String) {
    DRAFT("Borrador"),
    EXPORTING("Construyendo"),
    EXPORTED("Exportado"),
    ERROR("Error al exportar")
}

enum class SceneMediaType(val label: String) {
    PHOTO("Foto original"),
    VIDEO_CLIP("Clip importado"),
    AI_GENERATED("Imagen generada IA"),
    AI_TRANSFORMED("Foto transformada IA"),
    AI_ANIMATED_CLIP("Clip animado IA")
}

enum class MediaProvider(val label: String) {
    DEVICE_GALLERY("Galería local"),
    GOOGLE_PHOTOS("Google Fotos"),
    CAMERA("Cámara"),
    AI_GENERATED("IA generativa"),
    AI_TRANSFORMED("IA transformada")
}

enum class PersistenceMode(val label: String) {
    GOOGLE_CLOUD("Sincronizado con Google"),
    LOCAL_ONLY("Solo en este dispositivo")
}

enum class ReportRenderLayout(val label: String, val description: String) {
    SINGLE("Toma única", "Una sola foto o clip en formato vertical 9:16"),
    MULTI_IMAGE_COLLAGE("Varias imágenes", "Secciona el reporte en 2 a 4 imágenes juntas"),
    VIDEO_PLUS_IMAGE("Video + Imagen", "Renderizado conjunto de clip en vivo y foto estática")
}

enum class VoiceProfile(val label: String, val pitch: Float, val baseRate: Float) {
    FEMALE("Mujer", 1.12f, 1.0f),
    MALE("Hombre", 0.84f, 0.96f),
    TEEN("Adolescente", 1.24f, 1.06f),
    CHILD("Niño", 1.42f, 1.02f),
    USER_RECORDING("Mi grabación", 1.0f, 1.0f)
}

enum class MusicStyle(val label: String, val description: String) {
    NONE("Sin música", "Solo narración"),
    BIRTHDAY("Cumpleaños", "Melodía cálida y festiva"),
    CELEBRATION("Festejo", "Ritmo alegre y luminoso"),
    NEWS("Noticia", "Pulso sobrio y discreto"),
    AI_CUSTOM("Pista IA (Lyria)", "Composición generada por IA")
}

data class SubtitleSettings(
    val fontSizeSp: Float = 22f,
    val blockDurationSec: Float = 2.6f,
    val maxWordsPerBlock: Int = 6,
    val maxLines: Int = 2,
    val blockGapSec: Float = 0.25f
)

data class AudioSettings(
    val voiceProfile: VoiceProfile = VoiceProfile.FEMALE,
    val voiceSpeed: Float = 1.0f,
    val targetDurationSec: Float = 0f, // 0f = auto from narration
    val voiceVolume: Float = 0.95f,
    val phrasePauseSec: Float = 0.35f,
    val sceneSilenceSec: Float = 0.45f,
    val userRecordingPath: String? = null,
    val userRecordingDurationMs: Long = 0L,
    val musicStyle: MusicStyle = MusicStyle.NONE,
    val musicVolume: Float = 0.28f,
    val autoDucking: Boolean = true,
    val customMusicPath: String? = null
)

data class SubtitleBlock(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val startMs: Long,
    val endMs: Long
)

data class StoryScene(
    val id: String = UUID.randomUUID().toString(),
    val projectId: String,
    val orderIndex: Int,
    val title: String,
    val narrationText: String,
    val mediaPath: String? = null,
    val mediaType: SceneMediaType = SceneMediaType.PHOTO,
    val mediaProvider: MediaProvider = MediaProvider.DEVICE_GALLERY,
    val googlePhotosMediaId: String? = null,
    val googlePhotosAlbumName: String? = null,
    val reportLayout: ReportRenderLayout = ReportRenderLayout.SINGLE,
    val extraMediaPaths: List<String> = emptyList(),
    val isAiRecreation: Boolean = false,
    val durationMs: Long = 4000L,
    val subtitleOverride: SubtitleSettings? = null,
    val recordedAudioPath: String? = null,
    val recordedAudioDurationMs: Long = 0L,
    val subtitleBlocks: List<SubtitleBlock> = emptyList()
)

data class GroundingSource(
    val title: String,
    val url: String
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val projectId: String,
    val isUser: Boolean,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val sources: List<GroundingSource> = emptyList()
)

data class StoryProject(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val mode: StoryMode,
    val rawStoryPrompt: String = "",
    val scriptText: String = "",
    val exportStatus: ExportStatus = ExportStatus.DRAFT,
    val exportedVideoPath: String? = null,
    val exportError: String? = null,
    val totalDurationMs: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val persistenceMode: PersistenceMode = PersistenceMode.LOCAL_ONLY,
    val cloudOwnerUid: String? = null,
    val googlePhotosAlbumTag: String? = null,
    val subtitleSettings: SubtitleSettings = SubtitleSettings(),
    val audioSettings: AudioSettings = AudioSettings(),
    val scenes: List<StoryScene> = emptyList(),
    val chatMessages: List<ChatMessage> = emptyList()
) {
    val coverMediaPath: String?
        get() = scenes.firstOrNull { !it.mediaPath.isNullOrBlank() }?.mediaPath
}
