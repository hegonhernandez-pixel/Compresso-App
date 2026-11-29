package com.example.data.local

import com.example.data.remote.CloudStoryRepository
import com.example.data.remote.GooglePhotosConnectionDto
import com.example.domain.model.AudioSettings
import com.example.domain.model.ChatMessage
import com.example.domain.model.MusicStyle
import com.example.domain.model.PersistenceMode
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject
import com.example.domain.sync.TimelineSyncEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class ProjectRepository(
    private val dao: StoryDao,
    private val storage: MediaStorageManager,
    private val cloudRepository: CloudStoryRepository? = null,
    private val authUidProvider: () -> String? = { null }
) {
    fun observeAllProjects(): Flow<List<StoryProject>> =
        dao.observeAllProjects().map { list ->
            list.map { LocalJsonMapper.toDomain(it.project, it.scenes, it.messages) }
        }

    fun observeProject(projectId: String): Flow<StoryProject?> =
        dao.observeProject(projectId).map { relation ->
            relation?.let { LocalJsonMapper.toDomain(it.project, it.scenes, it.messages) }
        }

    fun observeGooglePhotosConnection(): Flow<GooglePhotosConnectionDto?> {
        val uid = authUidProvider()?.takeIf { it.isNotBlank() } ?: return flowOf(null)
        return cloudRepository?.observeGooglePhotosConnection(uid) ?: flowOf(null)
    }

    suspend fun getProjectOnce(projectId: String): StoryProject? {
        return dao.getProjectOnce(projectId)?.let {
            LocalJsonMapper.toDomain(it.project, it.scenes, it.messages)
        }
    }

    suspend fun createProject(mode: StoryMode): StoryProject {
        val id = java.util.UUID.randomUUID().toString()
        val uid = authUidProvider()?.takeIf { it.isNotBlank() }
        val defaultTitle = when (mode) {
            StoryMode.TRIBUTE -> "Nuevo homenaje"
            StoryMode.REPORT -> "Nuevo reporte"
        }
        val welcomeMsg = when (mode) {
            StoryMode.TRIBUTE -> "¡Hola! Cuéntame o dicta la historia para este homenaje y agrega tus fotos, clips o recuerdos desde Google Fotos. Priorizaré tus imágenes originales."
            StoryMode.REPORT -> "Listo para tu reporte. Comparte hechos, fotos o clips (también puedes seccionar varias imágenes o combinar video + imagen). Marcaré cualquier recreación IA."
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
            persistenceMode = if (uid != null) PersistenceMode.GOOGLE_CLOUD else PersistenceMode.LOCAL_ONLY,
            cloudOwnerUid = uid,
            audioSettings = initialAudio,
            chatMessages = listOf(
                ChatMessage(
                    projectId = id,
                    isUser = false,
                    text = welcomeMsg
                )
            )
        )
        return saveProject(project)
    }

    suspend fun saveProject(project: StoryProject): StoryProject {
        val uid = authUidProvider()?.takeIf { it.isNotBlank() }
        val effectivePersistence = if (uid != null) PersistenceMode.GOOGLE_CLOUD else project.persistenceMode
        val synced = TimelineSyncEngine.synchronizeProject(project).copy(
            updatedAtMs = System.currentTimeMillis(),
            persistenceMode = effectivePersistence,
            cloudOwnerUid = uid ?: project.cloudOwnerUid
        )
        dao.saveFullProject(
            project = LocalJsonMapper.toEntity(synced),
            scenes = synced.scenes.map { LocalJsonMapper.toEntity(it) },
            messages = synced.chatMessages.map { LocalJsonMapper.toEntity(it) }
        )
        if (uid != null && effectivePersistence == PersistenceMode.GOOGLE_CLOUD) {
            cloudRepository?.syncProjectToCloud(uid, synced)
        }
        return synced
    }

    suspend fun deleteProject(projectId: String) {
        val uid = authUidProvider()?.takeIf { it.isNotBlank() }
        dao.deleteProjectById(projectId)
        storage.deleteProjectFiles(projectId)
        if (uid != null) {
            cloudRepository?.deleteCloudProject(uid, projectId)
        }
    }

    suspend fun recordGooglePhotosImport(importedCount: Int, albumLabel: String = "Google Fotos") {
        val uid = authUidProvider()?.takeIf { it.isNotBlank() } ?: return
        cloudRepository?.recordGooglePhotosImport(uid, importedCount, albumLabel)
    }

    suspend fun syncLocalAndCloudOnSignIn(uid: String): Result<Int> {
        if (uid.isBlank() || cloudRepository == null) return Result.success(0)
        val localProjects = observeAllProjects().first()
        var syncedCount = 0

        // 1. Upload local projects to user's Firestore workspace
        for (local in localProjects) {
            val upgraded = local.copy(
                persistenceMode = PersistenceMode.GOOGLE_CLOUD,
                cloudOwnerUid = uid
            )
            dao.saveFullProject(
                project = LocalJsonMapper.toEntity(upgraded),
                scenes = upgraded.scenes.map { LocalJsonMapper.toEntity(it) },
                messages = upgraded.chatMessages.map { LocalJsonMapper.toEntity(it) }
            )
            val res = cloudRepository.syncProjectToCloud(uid, upgraded)
            if (res.isSuccess) syncedCount++
        }

        // 2. Pull any cloud projects missing from local Room DB
        val localIds = localProjects.map { it.id }.toSet()
        cloudRepository.fetchCloudProjects(uid).onSuccess { remoteProjects ->
            for (remote in remoteProjects) {
                if (remote.id !in localIds) {
                    val synced = TimelineSyncEngine.synchronizeProject(remote)
                    dao.saveFullProject(
                        project = LocalJsonMapper.toEntity(synced),
                        scenes = synced.scenes.map { LocalJsonMapper.toEntity(it) },
                        messages = synced.chatMessages.map { LocalJsonMapper.toEntity(it) }
                    )
                    syncedCount++
                }
            }
        }

        return Result.success(syncedCount)
    }
}
