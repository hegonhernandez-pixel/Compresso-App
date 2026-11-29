package com.example.data.remote

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.domain.model.AudioSettings
import com.example.domain.model.ExportStatus
import com.example.domain.model.MediaProvider
import com.example.domain.model.MusicStyle
import com.example.domain.model.PersistenceMode
import com.example.domain.model.ReportRenderLayout
import com.example.domain.model.SceneMediaType
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject
import com.example.domain.model.StoryScene
import com.example.domain.model.SubtitleSettings
import com.example.domain.model.VoiceProfile
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class UserProfileDto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String? = null,
    val photoUrl: String? = null,
    val googlePhotosConnected: Boolean = false,
    val preferredPersistenceMode: String = PersistenceMode.GOOGLE_CLOUD.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GooglePhotosConnectionDto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val connected: Boolean = false,
    val pickerMode: String = "ANDROID_PHOTO_PICKER",
    val lastImportedCount: Int = 0,
    val linkedAlbumLabel: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StoryProjectDto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val mode: String = StoryMode.TRIBUTE.name,
    val rawStoryPrompt: String = "",
    val scriptText: String = "",
    val exportStatus: String = ExportStatus.DRAFT.name,
    val totalDurationMs: Long = 0L,
    val sceneCount: Int = 0,
    val persistenceMode: String = PersistenceMode.GOOGLE_CLOUD.name,
    val googlePhotosAlbumTag: String? = null,
    val subtitleSettings: Map<String, Any?>? = null,
    val audioSettings: Map<String, Any?>? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StorySceneDto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val orderIndex: Int = 0,
    val title: String = "",
    val narrationText: String = "",
    val mediaType: String = SceneMediaType.PHOTO.name,
    val mediaProvider: String = MediaProvider.DEVICE_GALLERY.name,
    val googlePhotosMediaId: String? = null,
    val googlePhotosAlbumName: String? = null,
    val aiRecreationFlag: Boolean = false,
    val reportRenderLayout: String = ReportRenderLayout.SINGLE.name,
    val secondaryMediaCount: Int = 0,
    val durationMs: Long = 4000L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

class CloudStoryRepository(context: Context) {

    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    }

    private fun userRef(uid: String) = db.collection("users").document(uid)

    private fun googlePhotosRef(uid: String) =
        userRef(uid).collection("connections").document("google_photos")

    private fun projectsRef(uid: String) =
        userRef(uid).collection("projects")

    private fun scenesRef(uid: String, projectId: String) =
        projectsRef(uid).document(projectId).collection("scenes")

    suspend fun upsertUserProfile(
        user: FirebaseUser,
        preferredMode: PersistenceMode = PersistenceMode.GOOGLE_CLOUD,
        googlePhotosConnected: Boolean? = null
    ): Result<Unit> {
        val uid = user.uid
        if (uid.isBlank()) return Result.failure(IllegalStateException("Usuario no autenticado."))
        val path = "users/$uid"
        return try {
            val doc = userRef(uid)
            val snap = doc.get().await()
            if (!snap.exists()) {
                val createMap = mapOf(
                    "userId" to uid,
                    "displayName" to user.displayName?.take(160),
                    "photoUrl" to user.photoUrl?.toString()?.take(1024),
                    "googlePhotosConnected" to (googlePhotosConnected ?: false),
                    "preferredPersistenceMode" to preferredMode.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                doc.set(createMap).await()
            } else {
                val updateMap = mutableMapOf<String, Any>(
                    "preferredPersistenceMode" to preferredMode.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                user.displayName?.take(160)?.let { updateMap["displayName"] = it }
                user.photoUrl?.toString()?.take(1024)?.let { updateMap["photoUrl"] = it }
                if (googlePhotosConnected != null) {
                    updateMap["googlePhotosConnected"] = googlePhotosConnected
                }
                doc.update(updateMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(uid: String): Flow<UserProfileDto?> {
        val path = "users/$uid"
        return userRef(uid)
            .snapshots()
            .map { snap ->
                if (!snap.exists()) null
                else snap.toObject(UserProfileDto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { err ->
                if (err is CancellationException) throw err
                val fsErr = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr != null) handleFirestoreError(fsErr, OperationType.GET, path)
                emit(null)
            }
    }

    fun observeGooglePhotosConnection(uid: String): Flow<GooglePhotosConnectionDto?> {
        val path = "users/$uid/connections/google_photos"
        return googlePhotosRef(uid)
            .snapshots()
            .map { snap ->
                if (!snap.exists()) null
                else snap.toObject(GooglePhotosConnectionDto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { err ->
                if (err is CancellationException) throw err
                val fsErr = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr != null) handleFirestoreError(fsErr, OperationType.GET, path)
                emit(null)
            }
    }

    suspend fun recordGooglePhotosImport(
        uid: String,
        importedCount: Int,
        albumLabel: String = "Google Fotos"
    ): Result<Unit> {
        if (uid.isBlank()) return Result.failure(IllegalStateException("Sesión de Google requerida."))
        val path = "users/$uid/connections/google_photos"
        return try {
            val ref = googlePhotosRef(uid)
            val snap = ref.get().await()
            val safeCount = importedCount.coerceIn(0, 10000)
            val safeLabel = albumLabel.take(160)
            if (!snap.exists()) {
                val map = mapOf(
                    "userId" to uid,
                    "connected" to true,
                    "pickerMode" to "ANDROID_PHOTO_PICKER",
                    "lastImportedCount" to safeCount,
                    "linkedAlbumLabel" to safeLabel,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(map).await()
            } else {
                val prevCount = (snap.getLong("lastImportedCount") ?: 0L).toInt()
                val updateMap = mapOf(
                    "connected" to true,
                    "pickerMode" to "ANDROID_PHOTO_PICKER",
                    "lastImportedCount" to (prevCount + safeCount).coerceAtMost(10000),
                    "linkedAlbumLabel" to safeLabel,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.update(updateMap).await()
            }

            // Also update profile flag safely if profile exists
            val uRef = userRef(uid)
            if (uRef.get().await().exists()) {
                uRef.update(
                    mapOf(
                        "googlePhotosConnected" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun syncProjectToCloud(uid: String, project: StoryProject): Result<Unit> {
        if (uid.isBlank() || project.id.isBlank()) {
            return Result.failure(IllegalArgumentException("UID o ID de proyecto inválido."))
        }
        val projPath = "users/$uid/projects/${project.id}"
        return try {
            val projDoc = projectsRef(uid).document(project.id)
            val existingProj = projDoc.get().await()

            val subtitleMap = mapOf(
                "fontSizeSp" to project.subtitleSettings.fontSizeSp.toDouble(),
                "blockDurationSec" to project.subtitleSettings.blockDurationSec.toDouble(),
                "maxWordsPerBlock" to project.subtitleSettings.maxWordsPerBlock,
                "maxLines" to project.subtitleSettings.maxLines,
                "blockGapSec" to project.subtitleSettings.blockGapSec.toDouble()
            )
            val audioMap = mapOf(
                "voiceProfile" to project.audioSettings.voiceProfile.name,
                "voiceSpeed" to project.audioSettings.voiceSpeed.toDouble(),
                "targetDurationSec" to project.audioSettings.targetDurationSec.toDouble(),
                "voiceVolume" to project.audioSettings.voiceVolume.toDouble(),
                "phrasePauseSec" to project.audioSettings.phrasePauseSec.toDouble(),
                "sceneSilenceSec" to project.audioSettings.sceneSilenceSec.toDouble(),
                "musicStyle" to project.audioSettings.musicStyle.name,
                "musicVolume" to project.audioSettings.musicVolume.toDouble(),
                "autoDucking" to project.audioSettings.autoDucking
            )

            val safeTitle = project.title.ifBlank { "Historia sin título" }.take(200)
            val safePrompt = project.rawStoryPrompt.take(20000)
            val safeScript = project.scriptText.take(30000)
            val safeDuration = project.totalDurationMs.coerceIn(0L, 36_000_000L)
            val safeSceneCount = project.scenes.size.coerceIn(0, 200)

            if (!existingProj.exists()) {
                val createMap = mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "mode" to project.mode.name,
                    "rawStoryPrompt" to safePrompt,
                    "scriptText" to safeScript,
                    "exportStatus" to project.exportStatus.name,
                    "totalDurationMs" to safeDuration,
                    "sceneCount" to safeSceneCount,
                    "persistenceMode" to project.persistenceMode.name,
                    "googlePhotosAlbumTag" to project.googlePhotosAlbumTag?.take(200),
                    "subtitleSettings" to subtitleMap,
                    "audioSettings" to audioMap,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                projDoc.set(createMap).await()
            } else {
                val updateMap = mapOf(
                    "title" to safeTitle,
                    "mode" to project.mode.name,
                    "rawStoryPrompt" to safePrompt,
                    "scriptText" to safeScript,
                    "exportStatus" to project.exportStatus.name,
                    "totalDurationMs" to safeDuration,
                    "sceneCount" to safeSceneCount,
                    "persistenceMode" to project.persistenceMode.name,
                    "googlePhotosAlbumTag" to project.googlePhotosAlbumTag?.take(200),
                    "subtitleSettings" to subtitleMap,
                    "audioSettings" to audioMap,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                projDoc.update(updateMap).await()
            }

            // Sync scenes subcollection
            val scenesCollection = scenesRef(uid, project.id)
            val existingScenesSnap = scenesCollection.get().await()
            val existingSceneIds = existingScenesSnap.documents.map { it.id }.toSet()
            val targetSceneIds = project.scenes.map { it.id }.toSet()

            // Remove deleted scenes
            for (obsoleteId in (existingSceneIds - targetSceneIds)) {
                scenesCollection.document(obsoleteId).delete().await()
            }

            // Upsert current scenes respecting immutable createdAt
            for (scene in project.scenes.take(200)) {
                val sceneDoc = scenesCollection.document(scene.id)
                val safeSceneTitle = scene.title.ifBlank { "Escena ${scene.orderIndex + 1}" }.take(200)
                val safeNarration = scene.narrationText.take(5000)
                val safeDur = scene.durationMs.coerceIn(0L, 600_000L)
                val safeOrder = scene.orderIndex.coerceIn(0, 200)
                val safeExtraCount = scene.extraMediaPaths.size.coerceIn(0, 8)

                if (scene.id !in existingSceneIds) {
                    val createScene = mapOf(
                        "userId" to uid,
                        "projectId" to project.id,
                        "orderIndex" to safeOrder,
                        "title" to safeSceneTitle,
                        "narrationText" to safeNarration,
                        "mediaType" to scene.mediaType.name,
                        "mediaProvider" to scene.mediaProvider.name,
                        "googlePhotosMediaId" to scene.googlePhotosMediaId?.take(256),
                        "googlePhotosAlbumName" to scene.googlePhotosAlbumName?.take(160),
                        "aiRecreationFlag" to scene.isAiRecreation,
                        "reportRenderLayout" to scene.reportLayout.name,
                        "secondaryMediaCount" to safeExtraCount,
                        "durationMs" to safeDur,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }
                    sceneDoc.set(createScene).await()
                } else {
                    val updateScene = mapOf(
                        "orderIndex" to safeOrder,
                        "title" to safeSceneTitle,
                        "narrationText" to safeNarration,
                        "mediaType" to scene.mediaType.name,
                        "mediaProvider" to scene.mediaProvider.name,
                        "googlePhotosMediaId" to scene.googlePhotosMediaId?.take(256),
                        "googlePhotosAlbumName" to scene.googlePhotosAlbumName?.take(160),
                        "aiRecreationFlag" to scene.isAiRecreation,
                        "reportRenderLayout" to scene.reportLayout.name,
                        "secondaryMediaCount" to safeExtraCount,
                        "durationMs" to safeDur,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }
                    sceneDoc.update(updateScene).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, projPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudProject(uid: String, projectId: String): Result<Unit> {
        if (uid.isBlank() || projectId.isBlank()) return Result.success(Unit)
        val path = "users/$uid/projects/$projectId"
        return try {
            val sceneSnaps = scenesRef(uid, projectId).get().await()
            for (s in sceneSnaps.documents) {
                s.reference.delete().await()
            }
            projectsRef(uid).document(projectId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchCloudProjects(uid: String): Result<List<StoryProject>> {
        if (uid.isBlank()) return Result.success(emptyList())
        val path = "users/$uid/projects"
        return try {
            val snaps = projectsRef(uid).get().await()
            val projects = snaps.documents.mapNotNull { doc ->
                val dto = doc.toObject(StoryProjectDto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: return@mapNotNull null
                val scenesSnap = scenesRef(uid, doc.id).get().await()
                val scenes = scenesSnap.documents.mapNotNull { sDoc ->
                    val sDto = sDoc.toObject(StorySceneDto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: return@mapNotNull null
                    StoryScene(
                        id = sDoc.id,
                        projectId = doc.id,
                        orderIndex = sDto.orderIndex,
                        title = sDto.title.ifBlank { "Escena ${sDto.orderIndex + 1}" },
                        narrationText = sDto.narrationText,
                        mediaType = enumValues<SceneMediaType>().firstOrNull { it.name == sDto.mediaType }
                            ?: SceneMediaType.PHOTO,
                        mediaProvider = enumValues<MediaProvider>().firstOrNull { it.name == sDto.mediaProvider }
                            ?: MediaProvider.DEVICE_GALLERY,
                        googlePhotosMediaId = sDto.googlePhotosMediaId,
                        googlePhotosAlbumName = sDto.googlePhotosAlbumName,
                        reportLayout = enumValues<ReportRenderLayout>().firstOrNull { it.name == sDto.reportRenderLayout }
                            ?: ReportRenderLayout.SINGLE,
                        isAiRecreation = sDto.aiRecreationFlag,
                        durationMs = sDto.durationMs
                    )
                }.sortedBy { it.orderIndex }

                StoryProject(
                    id = doc.id,
                    title = dto.title.ifBlank { "Historia guardada" },
                    mode = enumValues<StoryMode>().firstOrNull { it.name == dto.mode } ?: StoryMode.TRIBUTE,
                    rawStoryPrompt = dto.rawStoryPrompt,
                    scriptText = dto.scriptText,
                    exportStatus = enumValues<ExportStatus>().firstOrNull { it.name == dto.exportStatus }
                        ?: ExportStatus.DRAFT,
                    totalDurationMs = dto.totalDurationMs,
                    createdAtMs = dto.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                    updatedAtMs = dto.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                    persistenceMode = PersistenceMode.GOOGLE_CLOUD,
                    cloudOwnerUid = uid,
                    googlePhotosAlbumTag = dto.googlePhotosAlbumTag,
                    subtitleSettings = parseSubtitleMap(dto.subtitleSettings),
                    audioSettings = parseAudioMap(dto.audioSettings),
                    scenes = scenes
                )
            }
            Result.success(projects)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    private fun parseSubtitleMap(map: Map<String, Any?>?): SubtitleSettings {
        if (map == null) return SubtitleSettings()
        return SubtitleSettings(
            fontSizeSp = (map["fontSizeSp"] as? Number)?.toFloat() ?: 22f,
            blockDurationSec = (map["blockDurationSec"] as? Number)?.toFloat() ?: 2.6f,
            maxWordsPerBlock = (map["maxWordsPerBlock"] as? Number)?.toInt() ?: 6,
            maxLines = (map["maxLines"] as? Number)?.toInt() ?: 2,
            blockGapSec = (map["blockGapSec"] as? Number)?.toFloat() ?: 0.25f
        )
    }

    private fun parseAudioMap(map: Map<String, Any?>?): AudioSettings {
        if (map == null) return AudioSettings()
        val voiceRaw = map["voiceProfile"] as? String
        val musicRaw = map["musicStyle"] as? String
        return AudioSettings(
            voiceProfile = enumValues<VoiceProfile>().firstOrNull { it.name == voiceRaw } ?: VoiceProfile.FEMALE,
            voiceSpeed = (map["voiceSpeed"] as? Number)?.toFloat() ?: 1.0f,
            targetDurationSec = (map["targetDurationSec"] as? Number)?.toFloat() ?: 0f,
            voiceVolume = (map["voiceVolume"] as? Number)?.toFloat() ?: 0.95f,
            phrasePauseSec = (map["phrasePauseSec"] as? Number)?.toFloat() ?: 0.35f,
            sceneSilenceSec = (map["sceneSilenceSec"] as? Number)?.toFloat() ?: 0.45f,
            musicStyle = enumValues<MusicStyle>().firstOrNull { it.name == musicRaw } ?: MusicStyle.NONE,
            musicVolume = (map["musicVolume"] as? Number)?.toFloat() ?: 0.28f,
            autoDucking = (map["autoDucking"] as? Boolean) ?: true
        )
    }
}
