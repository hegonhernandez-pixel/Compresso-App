package com.example.data.local

import com.example.domain.model.AudioSettings
import com.example.domain.model.ChatMessage
import com.example.domain.model.MusicStyle
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject
import com.example.domain.sync.TimelineSyncEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ProjectRepository(
    private val dao: StoryDao,
    private val storage: MediaStorageManager
) {
    fun observeAllProjects(): Flow<List<StoryProject>> =
        dao.observeAllProjects().map { list ->
            list.map { LocalJsonMapper.toDomain(it.project, it.scenes, it.messages) }
        }

    fun observeProject(projectId: String): Flow<StoryProject?> =
        dao.observeProject(projectId).map { relation ->
            relation?.let { LocalJsonMapper.toDomain(it.project, it.scenes, it.messages) }
        }

    suspend fun getProjectOnce(projectId: String): StoryProject? {
        return dao.getProjectOnce(projectId)?.let {
            LocalJsonMapper.toDomain(it.project, it.scenes, it.messages)
        }
    }

    suspend fun createProject(mode: StoryMode): StoryProject {
        val id = java.util.UUID.randomUUID().toString()
        val defaultTitle = when (mode) {
            StoryMode.TRIBUTE -> "Nuevo homenaje"
            StoryMode.REPORT -> "Nuevo reporte"
        }
        val welcomeMsg = when (mode) {
            StoryMode.TRIBUTE -> "¡Hola! Cuéntame o dicta la historia para este homenaje y agrega tus fotos o clips. Priorizaré tus imágenes originales."
            StoryMode.REPORT -> "Listo para tu reporte. Comparte los hechos clave, fotos o clips. Conservaré tus datos y marcaré cualquier recreación generada por IA."
        }
        val initialAudio = when (mode) {
            StoryMode.TRIBUTE -> AudioSettings(
                musicStyle = MusicStyle.CELEBRATION,
                musicVolume = 0.25f,
                autoDucking = true
            )
            StoryMode.REPORT -> AudioSettings(
                voiceSpeed = 1.0f,
                musicStyle = MusicStyle.NEWS,
                musicVolume = 0.14f,
                autoDucking = true
            )
        }
        val project = StoryProject(
            id = id,
            title = defaultTitle,
            mode = mode,
            audioSettings = initialAudio,
            chatMessages = listOf(
                ChatMessage(
                    projectId = id,
                    isUser = false,
                    text = welcomeMsg
                )
            )
        )
        saveProject(project)
        return project
    }

    suspend fun saveProject(project: StoryProject): StoryProject {
        val synced = TimelineSyncEngine.synchronizeProject(project).copy(
            updatedAtMs = System.currentTimeMillis()
        )
        dao.saveFullProject(
            project = LocalJsonMapper.toEntity(synced),
            scenes = synced.scenes.map { LocalJsonMapper.toEntity(it) },
            messages = synced.chatMessages.map { LocalJsonMapper.toEntity(it) }
        )
        return synced
    }

    suspend fun deleteProject(projectId: String) {
        dao.deleteProjectById(projectId)
        storage.deleteProjectFiles(projectId)
    }
}
