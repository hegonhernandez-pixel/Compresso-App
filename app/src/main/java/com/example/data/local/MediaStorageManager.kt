package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class MediaStorageManager(private val context: Context) {

    private val projectsRoot: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    fun projectDir(projectId: String): File =
        File(projectsRoot, projectId).apply { mkdirs() }

    fun mediaDir(projectId: String): File =
        File(projectDir(projectId), "media").apply { mkdirs() }

    fun audioDir(projectId: String): File =
        File(projectDir(projectId), "audio").apply { mkdirs() }

    fun exportDir(projectId: String): File =
        File(projectDir(projectId), "exports").apply { mkdirs() }

    fun createTempCameraFileAndUri(projectId: String): Pair<File, Uri> {
        val file = File(mediaDir(projectId), "cam_${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return file to uri
    }

    fun getShareableUri(file: File): Uri =
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

    suspend fun copyUriToProjectMedia(
        projectId: String,
        sourceUri: Uri,
        isVideo: Boolean
    ): String? = withContext(Dispatchers.IO) {
        try {
            val ext = if (isVideo) "mp4" else "jpg"
            val prefix = if (isVideo) "clip" else "photo"
            val destFile = File(mediaDir(projectId), "${prefix}_${UUID.randomUUID()}.$ext")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            destFile.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    suspend fun saveBitmapToProjectMedia(
        projectId: String,
        bitmap: Bitmap,
        prefix: String = "ai_img"
    ): String = withContext(Dispatchers.IO) {
        val destFile = File(mediaDir(projectId), "${prefix}_${UUID.randomUUID()}.png")
        FileOutputStream(destFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        destFile.absolutePath
    }

    fun newUserRecordingFile(projectId: String, suffix: String = "narration"): File =
        File(audioDir(projectId), "rec_${suffix}_${System.currentTimeMillis()}.wav")

    fun newExportMp4File(projectId: String): File =
        File(exportDir(projectId), "story_${System.currentTimeMillis()}.mp4")

    fun newCustomMusicFile(projectId: String): File =
        File(audioDir(projectId), "music_${System.currentTimeMillis()}.wav")

    suspend fun readAudioDurationMs(filePath: String): Long = withContext(Dispatchers.IO) {
        try {
            val file = File(filePath)
            if (!file.exists()) return@withContext 0L
            // Fast WAV header check first
            if (file.extension.equals("wav", ignoreCase = true) && file.length() > 44) {
                val bytes = file.inputStream().use { it.readNBytes(44) }
                if (bytes.size >= 44 && String(bytes, 0, 4) == "RIFF") {
                    val sampleRate = (bytes[24].toInt() and 0xFF) or
                        ((bytes[25].toInt() and 0xFF) shl 8) or
                        ((bytes[26].toInt() and 0xFF) shl 16) or
                        ((bytes[27].toInt() and 0xFF) shl 24)
                    val byteRate = (bytes[28].toInt() and 0xFF) or
                        ((bytes[29].toInt() and 0xFF) shl 8) or
                        ((bytes[30].toInt() and 0xFF) shl 16) or
                        ((bytes[31].toInt() and 0xFF) shl 24)
                    if (byteRate > 0) {
                        val dataBytes = file.length() - 44L
                        return@withContext (dataBytes * 1000L) / byteRate
                    } else if (sampleRate > 0) {
                        val dataBytes = file.length() - 44L
                        return@withContext (dataBytes * 1000L) / (sampleRate * 2L)
                    }
                }
            }
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(filePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            } finally {
                retriever.release()
            }
        } catch (_: Exception) {
            0L
        }
    }

    suspend fun deleteProjectFiles(projectId: String) = withContext(Dispatchers.IO) {
        File(projectsRoot, projectId).deleteRecursively()
    }
}
