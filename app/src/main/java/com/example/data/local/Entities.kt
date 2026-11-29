package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.AudioSettings
import com.example.domain.model.ChatMessage
import com.example.domain.model.ExportStatus
import com.example.domain.model.GroundingSource
import com.example.domain.model.MediaProvider
import com.example.domain.model.PersistenceMode
import com.example.domain.model.ReportRenderLayout
import com.example.domain.model.SceneMediaType
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject
import com.example.domain.model.StoryScene
import com.example.domain.model.SubtitleBlock
import com.example.domain.model.SubtitleSettings
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val mode: String,
    val rawStoryPrompt: String,
    val scriptText: String,
    val exportStatus: String,
    val exportedVideoPath: String?,
    val exportError: String?,
    val totalDurationMs: Long,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val subtitleSettingsJson: String,
    val audioSettingsJson: String,
    val persistenceMode: String = PersistenceMode.LOCAL_ONLY.name,
    val cloudOwnerUid: String? = null,
    val googlePhotosAlbumTag: String? = null
)

@Entity(
    tableName = "scenes",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class SceneEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val orderIndex: Int,
    val title: String,
    val narrationText: String,
    val mediaPath: String?,
    val mediaType: String,
    val isAiRecreation: Boolean,
    val durationMs: Long,
    val subtitleOverrideJson: String?,
    val recordedAudioPath: String?,
    val recordedAudioDurationMs: Long,
    val subtitleBlocksJson: String,
    val mediaProvider: String = MediaProvider.DEVICE_GALLERY.name,
    val googlePhotosMediaId: String? = null,
    val googlePhotosAlbumName: String? = null,
    val reportLayout: String = ReportRenderLayout.SINGLE.name,
    val extraMediaPathsJson: String = "[]"
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val isUser: Boolean,
    val text: String,
    val timestampMs: Long,
    val sourcesJson: String
)

object LocalJsonMapper {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val subtitleAdapter = moshi.adapter(SubtitleSettings::class.java)
    private val audioAdapter = moshi.adapter(AudioSettings::class.java)
    private val blockListType = Types.newParameterizedType(List::class.java, SubtitleBlock::class.java)
    private val blockListAdapter = moshi.adapter<List<SubtitleBlock>>(blockListType)
    private val sourceListType = Types.newParameterizedType(List::class.java, GroundingSource::class.java)
    private val sourceListAdapter = moshi.adapter<List<GroundingSource>>(sourceListType)
    private val stringListType = Types.newParameterizedType(List::class.java, String::class.java)
    private val stringListAdapter = moshi.adapter<List<String>>(stringListType)

    fun toEntity(project: StoryProject): ProjectEntity = ProjectEntity(
        id = project.id,
        title = project.title,
        mode = project.mode.name,
        rawStoryPrompt = project.rawStoryPrompt,
        scriptText = project.scriptText,
        exportStatus = project.exportStatus.name,
        exportedVideoPath = project.exportedVideoPath,
        exportError = project.exportError,
        totalDurationMs = project.totalDurationMs,
        createdAtMs = project.createdAtMs,
        updatedAtMs = project.updatedAtMs,
        subtitleSettingsJson = subtitleAdapter.toJson(project.subtitleSettings),
        audioSettingsJson = audioAdapter.toJson(project.audioSettings),
        persistenceMode = project.persistenceMode.name,
        cloudOwnerUid = project.cloudOwnerUid,
        googlePhotosAlbumTag = project.googlePhotosAlbumTag
    )

    fun toEntity(scene: StoryScene): SceneEntity = SceneEntity(
        id = scene.id,
        projectId = scene.projectId,
        orderIndex = scene.orderIndex,
        title = scene.title,
        narrationText = scene.narrationText,
        mediaPath = scene.mediaPath,
        mediaType = scene.mediaType.name,
        isAiRecreation = scene.isAiRecreation,
        durationMs = scene.durationMs,
        subtitleOverrideJson = scene.subtitleOverride?.let { subtitleAdapter.toJson(it) },
        recordedAudioPath = scene.recordedAudioPath,
        recordedAudioDurationMs = scene.recordedAudioDurationMs,
        subtitleBlocksJson = blockListAdapter.toJson(scene.subtitleBlocks),
        mediaProvider = scene.mediaProvider.name,
        googlePhotosMediaId = scene.googlePhotosMediaId,
        googlePhotosAlbumName = scene.googlePhotosAlbumName,
        reportLayout = scene.reportLayout.name,
        extraMediaPathsJson = stringListAdapter.toJson(scene.extraMediaPaths)
    )

    fun toEntity(message: ChatMessage): ChatMessageEntity = ChatMessageEntity(
        id = message.id,
        projectId = message.projectId,
        isUser = message.isUser,
        text = message.text,
        timestampMs = message.timestampMs,
        sourcesJson = sourceListAdapter.toJson(message.sources)
    )

    fun toDomain(
        project: ProjectEntity,
        scenes: List<SceneEntity>,
        messages: List<ChatMessageEntity>
    ): StoryProject {
        return StoryProject(
            id = project.id,
            title = project.title,
            mode = runCatching { StoryMode.valueOf(project.mode) }.getOrDefault(StoryMode.TRIBUTE),
            rawStoryPrompt = project.rawStoryPrompt,
            scriptText = project.scriptText,
            exportStatus = runCatching { ExportStatus.valueOf(project.exportStatus) }.getOrDefault(ExportStatus.DRAFT),
            exportedVideoPath = project.exportedVideoPath,
            exportError = project.exportError,
            totalDurationMs = project.totalDurationMs,
            createdAtMs = project.createdAtMs,
            updatedAtMs = project.updatedAtMs,
            persistenceMode = runCatching { PersistenceMode.valueOf(project.persistenceMode) }
                .getOrDefault(PersistenceMode.LOCAL_ONLY),
            cloudOwnerUid = project.cloudOwnerUid,
            googlePhotosAlbumTag = project.googlePhotosAlbumTag,
            subtitleSettings = runCatching {
                subtitleAdapter.fromJson(project.subtitleSettingsJson)
            }.getOrNull() ?: SubtitleSettings(),
            audioSettings = runCatching {
                audioAdapter.fromJson(project.audioSettingsJson)
            }.getOrNull() ?: AudioSettings(),
            scenes = scenes.sortedBy { it.orderIndex }.map { toDomain(it) },
            chatMessages = messages.sortedBy { it.timestampMs }.map { toDomain(it) }
        )
    }

    fun toDomain(entity: SceneEntity): StoryScene = StoryScene(
        id = entity.id,
        projectId = entity.projectId,
        orderIndex = entity.orderIndex,
        title = entity.title,
        narrationText = entity.narrationText,
        mediaPath = entity.mediaPath,
        mediaType = runCatching { SceneMediaType.valueOf(entity.mediaType) }.getOrDefault(SceneMediaType.PHOTO),
        mediaProvider = runCatching { MediaProvider.valueOf(entity.mediaProvider) }
            .getOrDefault(MediaProvider.DEVICE_GALLERY),
        googlePhotosMediaId = entity.googlePhotosMediaId,
        googlePhotosAlbumName = entity.googlePhotosAlbumName,
        reportLayout = runCatching { ReportRenderLayout.valueOf(entity.reportLayout) }
            .getOrDefault(ReportRenderLayout.SINGLE),
        extraMediaPaths = runCatching {
            stringListAdapter.fromJson(entity.extraMediaPathsJson)
        }.getOrNull() ?: emptyList(),
        isAiRecreation = entity.isAiRecreation,
        durationMs = entity.durationMs,
        subtitleOverride = entity.subtitleOverrideJson?.let {
            runCatching { subtitleAdapter.fromJson(it) }.getOrNull()
        },
        recordedAudioPath = entity.recordedAudioPath,
        recordedAudioDurationMs = entity.recordedAudioDurationMs,
        subtitleBlocks = runCatching {
            blockListAdapter.fromJson(entity.subtitleBlocksJson)
        }.getOrNull() ?: emptyList()
    )

    fun toDomain(entity: ChatMessageEntity): ChatMessage = ChatMessage(
        id = entity.id,
        projectId = entity.projectId,
        isUser = entity.isUser,
        text = entity.text,
        timestampMs = entity.timestampMs,
        sources = runCatching {
            sourceListAdapter.fromJson(entity.sourcesJson)
        }.getOrNull() ?: emptyList()
    )
}
