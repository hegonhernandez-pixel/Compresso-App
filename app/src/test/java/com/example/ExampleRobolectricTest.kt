package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AuthSessionState
import com.example.data.local.AppDatabase
import com.example.data.local.MediaStorageManager
import com.example.data.local.ProjectRepository
import com.example.ui.home.HomeScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.theme.CompressOsStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("CompressOS Studio", appName)
    }

    @Test
    fun `home screen create story opens mode selection`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getInstance(context)
        val storage = MediaStorageManager(context)
        val repo = ProjectRepository(db.storyDao(), storage)
        val vm = HomeViewModel(repo)

        composeTestRule.setContent {
            CompressOsStudioTheme {
                HomeScreen(
                    viewModel = vm,
                    storage = storage,
                    sessionState = AuthSessionState.LocalOnly,
                    onRequestGoogleSignIn = {},
                    onSignOut = {},
                    onOpenProject = {},
                    onPlayExportedVideo = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("connect_google_photos_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("create_story_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mode_tribute_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mode_report_card").assertIsDisplayed()
    }
}
