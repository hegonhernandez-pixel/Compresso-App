package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ai.configureAppCheck
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.home.HomeScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.theme.CompressOsStudioTheme

const val ROUTE_HOME = "home"
const val ROUTE_EDITOR = "editor"
const val ROUTE_PLAYER = "player"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            CompressOsStudioTheme {
                val container = remember { StudioAppContainer(applicationContext) }
                CompressOsNavigation(container = container)
            }
        }
    }
}

@Composable
fun CompressOsNavigation(container: StudioAppContainer) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ROUTE_HOME
    ) {
        composable(ROUTE_HOME) {
            val homeViewModel: HomeViewModel = viewModel(
                factory = HomeViewModel.provideFactory(container.repository)
            )
            HomeScreen(
                viewModel = homeViewModel,
                storage = container.storage,
                onOpenProject = { projectId ->
                    navController.navigate("$ROUTE_EDITOR/$projectId")
                },
                onPlayExportedVideo = { projectId ->
                    navController.navigate("$ROUTE_PLAYER/$projectId")
                }
            )
        }

        composable(
            route = "$ROUTE_EDITOR/{projectId}",
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) { backStackEntry ->
            val projectId = backStackEntry.arguments?.getString("projectId") ?: return@composable
            val editorViewModel: EditorViewModel = viewModel(
                factory = EditorViewModel.provideFactory(projectId, container)
            )
            EditorScreen(
                viewModel = editorViewModel,
                storage = container.storage,
                onBack = { navController.popBackStack() },
                onOpenPlayer = { id ->
                    navController.navigate("$ROUTE_PLAYER/$id")
                }
            )
        }

        composable(
            route = "$ROUTE_PLAYER/{projectId}",
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) { backStackEntry ->
            val projectId = backStackEntry.arguments?.getString("projectId") ?: return@composable
            VideoPlayerScreen(
                projectId = projectId,
                repository = container.repository,
                storage = container.storage,
                onBack = { navController.popBackStack() },
                onOpenEditor = {
                    navController.popBackStack()
                }
            )
        }
    }
}
