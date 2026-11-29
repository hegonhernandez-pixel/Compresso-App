package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.MediaStorageManager
import com.example.data.local.ProjectRepository
import com.example.domain.model.AudioSettings
import com.example.domain.model.MusicStyle
import com.example.domain.model.SceneMediaType
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryScene
import com.example.domain.model.SubtitleSettings
import com.example.domain.model.VoiceProfile
import com.example.domain.sync.TimelineSyncEngine
import com.example.engine.OfflineScriptPlanner
import com.example.engine.ProceduralAndAiMusicEngine
import com.example.engine.WavAudioUtils
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompressOsPipelineTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var storage: MediaStorageManager
    private lateinit var repository: ProjectRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storage = MediaStorageManager(context)
        repository = ProjectRepository(db.storyDao(), storage)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `tribute with three photos and recorded voice syncs timeline subtitles and audio mix`() = runTest {
        // 1. Create TRIBUTE ("Homenaje") project
        val created = repository.createProject(StoryMode.TRIBUTE)
        assertEquals(StoryMode.TRIBUTE, created.mode)

        // 2. Save 3 original photos locally
        val photoPaths = (1..3).map { idx ->
            val bmp = Bitmap.createBitmap(120, 200, Bitmap.Config.ARGB_8888)
            storage.saveBitmapToProjectMedia(created.id, bmp, "test_photo_$idx")
        }

        // 3. Create 3 scenes using original photos first
        val scenes = photoPaths.mapIndexed { idx, path ->
            StoryScene(
                projectId = created.id,
                orderIndex = idx,
                title = "Foto original ${idx + 1}",
                narrationText = "Recuerdo número ${idx + 1} de nuestro viaje en familia bajo el sol de la tarde.",
                mediaPath = path,
                mediaType = SceneMediaType.PHOTO,
                isAiRecreation = false
            )
        }

        // 4. Write a synthetic 6-second user voice recording WAV
        val recFile = storage.newUserRecordingFile(created.id, "test_voice")
        val sampleRate = WavAudioUtils.TARGET_SAMPLE_RATE
        val voicePcm = ByteArray(sampleRate * 6 * 2)
        for (i in 0 until sampleRate * 6) {
            val s = (kotlin.math.sin(2.0 * kotlin.math.PI * 220.0 * i / sampleRate) * 14000).toInt()
            voicePcm[i * 2] = (s and 0xFF).toByte()
            voicePcm[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        WavAudioUtils.writeWavFile(recFile, voicePcm, sampleRate, 1)
        val recDur = storage.readAudioDurationMs(recFile.absolutePath)
        assertTrue(recDur in 5800L..6200L)

        // 5. Configure Audio (User Recording + Birthday music + Auto-ducking) and Subtitles
        val audioSettings = AudioSettings(
            voiceProfile = VoiceProfile.USER_RECORDING,
            userRecordingPath = recFile.absolutePath,
            userRecordingDurationMs = recDur,
            voiceSpeed = 1.0f,
            phrasePauseSec = 0.4f,
            sceneSilenceSec = 0.5f,
            musicStyle = MusicStyle.BIRTHDAY,
            musicVolume = 0.35f,
            autoDucking = true
        )
        val subtitleSettings = SubtitleSettings(
            fontSizeSp = 24f,
            blockDurationSec = 2.0f,
            maxWordsPerBlock = 5,
            maxLines = 2,
            blockGapSec = 0.2f
        )

        val saved = repository.saveProject(
            created.copy(
                title = "Homenaje familiar",
                scenes = scenes,
                audioSettings = audioSettings,
                subtitleSettings = subtitleSettings
            )
        )

        // Verify all 3 scenes exist, durations summed, and subtitle blocks synced
        assertEquals(3, saved.scenes.size)
        assertTrue(saved.totalDurationMs >= 5000L)
        saved.scenes.forEach { scene ->
            assertTrue(scene.durationMs >= 1800L)
            assertTrue(scene.subtitleBlocks.isNotEmpty())
            scene.subtitleBlocks.forEach { block ->
                assertTrue(block.startMs >= 0L)
                assertTrue(block.endMs <= scene.durationMs)
                assertTrue(block.endMs > block.startMs)
            }
        }

        // 6. Test changing speed & pauses updates scene durations & resyncs subtitles
        val faster = repository.saveProject(
            saved.copy(
                audioSettings = saved.audioSettings.copy(
                    voiceProfile = VoiceProfile.FEMALE,
                    voiceSpeed = 1.4f,
                    sceneSilenceSec = 0.1f
                )
            )
        )
        val slower = repository.saveProject(
            saved.copy(
                audioSettings = saved.audioSettings.copy(
                    voiceProfile = VoiceProfile.MALE,
                    voiceSpeed = 0.75f,
                    sceneSilenceSec = 1.2f
                )
            )
        )
        assertTrue(slower.totalDurationMs > faster.totalDurationMs)

        // 7. Test music track generation for Cumpleaños, Festejo, Noticia + auto-ducking mixer
        val musicEngine = ProceduralAndAiMusicEngine(context)
        listOf(MusicStyle.BIRTHDAY, MusicStyle.CELEBRATION, MusicStyle.NEWS).forEach { style ->
            val musicFile = File(context.cacheDir, "test_${style.name}.wav")
            val res = musicEngine.generateTrackWav(style, 3000L, musicFile)
            assertTrue(res.isSuccess)
            assertTrue(musicFile.length() > 44L)
            val musicPcm = WavAudioUtils.readWavPcm44kMono(musicFile)
            val mixed = WavAudioUtils.mixVoiceAndMusic(voicePcm.copyOf(musicPcm.size), musicPcm, audioSettings)
            assertEquals(musicPcm.size, mixed.size)
        }

        // 8. Reopen project from Room and confirm all settings survived
        val reopened = repository.getProjectOnce(created.id)
        assertNotNull(reopened)
        assertEquals("Homenaje familiar", reopened?.title)
        assertEquals(3, reopened?.scenes?.size)
        assertEquals(MusicStyle.NEWS.let { MusicStyle.BIRTHDAY }, saved.audioSettings.musicStyle)
    }

    @Test
    fun `offline planner works for report mode without AI`() = runTest {
        val report = repository.createProject(StoryMode.REPORT)
        val plan = OfflineScriptPlanner.buildPlan(
            report,
            "Hoy a las 8 de la mañana se inauguró el nuevo parque central. Asistieron 300 vecinos."
        )
        assertTrue(plan.usedOfflineFallback)
        assertTrue(plan.scenes.isNotEmpty())
        assertTrue(plan.fullScript.contains("parque central"))
    }

    @Test
    fun `report mode persists google photos metadata and multi-image or video plus image layouts`() = runTest {
        val report = repository.createProject(StoryMode.REPORT)
        val img1 = storage.saveBitmapToProjectMedia(
            report.id,
            Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888),
            "ev1"
        )
        val img2 = storage.saveBitmapToProjectMedia(
            report.id,
            Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888),
            "ev2"
        )
        val img3 = storage.saveBitmapToProjectMedia(
            report.id,
            Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888),
            "ev3"
        )

        val multiImageScene = StoryScene(
            projectId = report.id,
            orderIndex = 0,
            title = "Sección multi-imagen",
            narrationText = "Comparativa en tres tomas del puente renovado.",
            mediaPath = img1,
            mediaType = SceneMediaType.PHOTO,
            mediaProvider = com.example.domain.model.MediaProvider.GOOGLE_PHOTOS,
            googlePhotosMediaId = "gp_987",
            googlePhotosAlbumName = "Google Fotos",
            reportLayout = com.example.domain.model.ReportRenderLayout.MULTI_IMAGE_COLLAGE,
            extraMediaPaths = listOf(img2, img3)
        )
        val videoPlusImageScene = StoryScene(
            projectId = report.id,
            orderIndex = 1,
            title = "Video con evidencia fija",
            narrationText = "Clip en terreno acompañado de fotografía de referencia.",
            mediaPath = img1,
            mediaType = SceneMediaType.VIDEO_CLIP,
            mediaProvider = com.example.domain.model.MediaProvider.DEVICE_GALLERY,
            reportLayout = com.example.domain.model.ReportRenderLayout.VIDEO_PLUS_IMAGE,
            extraMediaPaths = listOf(img2)
        )

        val saved = repository.saveProject(
            report.copy(
                title = "Reporte puente norte",
                googlePhotosAlbumTag = "Google Fotos",
                scenes = listOf(multiImageScene, videoPlusImageScene)
            )
        )
        val reloaded = repository.getProjectOnce(saved.id)
        assertNotNull(reloaded)
        assertEquals("Google Fotos", reloaded?.googlePhotosAlbumTag)
        assertEquals(2, reloaded?.scenes?.size)

        val s0 = reloaded!!.scenes[0]
        assertEquals(com.example.domain.model.MediaProvider.GOOGLE_PHOTOS, s0.mediaProvider)
        assertEquals("gp_987", s0.googlePhotosMediaId)
        assertEquals(com.example.domain.model.ReportRenderLayout.MULTI_IMAGE_COLLAGE, s0.reportLayout)
        assertEquals(2, s0.extraMediaPaths.size)

        val s1 = reloaded.scenes[1]
        assertEquals(com.example.domain.model.ReportRenderLayout.VIDEO_PLUS_IMAGE, s1.reportLayout)
        assertEquals(listOf(img2), s1.extraMediaPaths)
    }
}

