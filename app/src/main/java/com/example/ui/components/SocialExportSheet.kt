package com.example.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MediaStorageManager
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioReportCyan
import java.io.File

private data class SocialDestination(
    val label: String,
    val subtitle: String,
    val packageNames: List<String>,
    val accent: Color,
    val icon: ImageVector,
    val testTag: String
)

private val SOCIAL_DESTINATIONS = listOf(
    SocialDestination(
        label = "Instagram Reels",
        subtitle = "Vertical 9:16 optimizado para Reels e Historias",
        packageNames = listOf("com.instagram.android"),
        accent = Color(0xFFE1306C),
        icon = Icons.Default.CameraAlt,
        testTag = "social_instagram_card"
    ),
    SocialDestination(
        label = "TikTok",
        subtitle = "Publicación directa en formato 9:16",
        packageNames = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        accent = StudioReportCyan,
        icon = Icons.Default.Movie,
        testTag = "social_tiktok_card"
    ),
    SocialDestination(
        label = "YouTube Shorts",
        subtitle = "Sube tu historia narrada como Short",
        packageNames = listOf("com.google.android.youtube"),
        accent = Color(0xFFFF3D3D),
        icon = Icons.Default.PlayCircle,
        testTag = "social_youtube_card"
    ),
    SocialDestination(
        label = "WhatsApp",
        subtitle = "Enviar video MP4 a contactos o estados",
        packageNames = listOf("com.whatsapp", "com.whatsapp.w4b"),
        accent = StudioEmerald,
        icon = Icons.Default.Chat,
        testTag = "social_whatsapp_card"
    )
)

fun launchSocialShareIntent(
    context: Context,
    storage: MediaStorageManager,
    videoFile: File,
    title: String,
    targetPackages: List<String> = emptyList()
) {
    val uri = storage.getShareableUri(videoFile)
    val baseIntent = Intent(Intent.ACTION_SEND).apply {
        type = "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    val matchedPackage = targetPackages.firstOrNull { pkg ->
        val targeted = Intent(baseIntent).setPackage(pkg)
        context.packageManager.resolveActivity(targeted, 0) != null
    }

    if (matchedPackage != null) {
        val directIntent = Intent(baseIntent).setPackage(matchedPackage)
        context.startActivity(directIntent)
    } else {
        context.startActivity(
            Intent.createChooser(
                baseIntent,
                context.getString(R.string.share_video_chooser)
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialExportSheet(
    videoFile: File,
    projectTitle: String,
    storage: MediaStorageManager,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Exportar a redes sociales",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Video MP4 vertical 9:16 listo (${(videoFile.length() / 1024L).coerceAtLeast(1L)} KB). Elige tu red o abre el selector del sistema.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SOCIAL_DESTINATIONS.forEach { dest ->
                OutlinedCard(
                    onClick = {
                        onDismiss()
                        launchSocialShareIntent(
                            context = context,
                            storage = storage,
                            videoFile = videoFile,
                            title = projectTitle,
                            targetPackages = dest.packageNames
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag(dest.testTag),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, dest.accent.copy(alpha = 0.45f)),
                    colors = CardDefaults.outlinedCardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = dest.label,
                            tint = dest.accent,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dest.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = dest.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    onDismiss()
                    launchSocialShareIntent(
                        context = context,
                        storage = storage,
                        videoFile = videoFile,
                        title = projectTitle
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("social_system_chooser_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioCoral,
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Default.Share, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Más aplicaciones / Compartir MP4",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
