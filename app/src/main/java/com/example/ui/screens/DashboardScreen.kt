package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AdminConfig
import com.example.data.model.ProjectStatus
import com.example.data.model.UserProfile
import com.example.data.model.VideoMode
import com.example.data.model.VideoProject
import com.example.ui.theme.BrandGold
import com.example.ui.theme.BrandNavy
import com.example.ui.theme.BrandNavyDeep
import com.example.ui.theme.BrandOrange
import com.example.ui.theme.BrandWhite
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess

@Composable
fun DashboardScreen(
    userProfile: UserProfile?,
    adminConfig: AdminConfig,
    projects: List<VideoProject>,
    darkMode: Boolean,
    todayDate: String,
    onToggleTheme: () -> Unit,
    onSelectMode: (VideoMode) -> Unit,
    onLoadSampleMcqs: () -> Unit,
    onOpenProject: (String) -> Unit,
    onNavigateToProjects: () -> Unit
) {
    val dailyUsed = if (userProfile?.lastUsageDate == todayDate) userProfile.dailyVideosGenerated else 0L

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Brand & Credits Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "StudyMitra AI",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Hello, ${userProfile?.displayName?.substringBefore(" ") ?: "Creator"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = BrandGold.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Toll, contentDescription = "Credits", tint = BrandGold, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "${userProfile?.credits ?: 0} cr",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (darkMode) BrandGold else BrandNavy
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("theme_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (darkMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "Toggle Dark or Light Mode"
                        )
                    }
                }
            }
        }

        // Hero Studio Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(BrandNavyDeep, BrandNavy)))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_studio_hero),
                    contentDescription = "Studio Banner",
                    contentScale = ContentScale.Crop,
                    alpha = 0.38f,
                    modifier = Modifier.matchParentSize()
                )
                Column(modifier = Modifier.padding(20.dp)) {
                    Surface(
                        color = BrandOrange,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "1 SLIDE = 1 QUESTION • HINDI & ENGLISH",
                            style = MaterialTheme.typography.labelSmall,
                            color = BrandWhite,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Create AI Educational & MCQ Videos",
                        style = MaterialTheme.typography.headlineSmall,
                        color = BrandWhite,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Paste 25–200 MCQs, a chapter, or images. Validate answers, add AI voiceover & export real MP4.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BrandWhite.copy(alpha = 0.85f)
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onSelectMode(VideoMode.TEXT_TO_LONG_VIDEO) },
                            colors = ButtonDefaults.buttonColors(containerColor = BrandOrange, contentColor = BrandWhite),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("hero_create_video_button")
                        ) {
                            Icon(Icons.Default.AddCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Create Video")
                        }
                        Surface(
                            color = BrandWhite.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onLoadSampleMcqs() }
                        ) {
                            Text(
                                text = "Try 25 GK MCQs",
                                style = MaterialTheme.typography.labelLarge,
                                color = BrandGold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Daily Quota: $dailyUsed / ${adminConfig.dailyVideoLimit} videos used today",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandWhite.copy(alpha = 0.72f)
                    )
                }
            }
        }

        // 4 Video Generation Modes
        item {
            Text(
                text = "Video Generation Modes",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ModeCard(
                        modifier = Modifier.weight(1f),
                        title = "Image to Video",
                        subtitle = "Photos to animated narrated scenes",
                        icon = Icons.Default.Image,
                        accent = BrandOrange,
                        enabled = adminConfig.imageToVideoEnabled,
                        tag = "mode_image_to_video",
                        onClick = { onSelectMode(VideoMode.IMAGE_TO_VIDEO) }
                    )
                    ModeCard(
                        modifier = Modifier.weight(1f),
                        title = "Text to Video",
                        subtitle = "Topic or script to visual scenes",
                        icon = Icons.Default.AutoAwesome,
                        accent = BrandGold,
                        enabled = adminConfig.textToVideoEnabled,
                        tag = "mode_text_to_video",
                        onClick = { onSelectMode(VideoMode.TEXT_TO_VIDEO) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ModeCard(
                        modifier = Modifier.weight(1f),
                        title = "Question to Video",
                        subtitle = "Single/multi MCQ + 4 options + timer",
                        icon = Icons.Default.Quiz,
                        accent = StatusSuccess,
                        enabled = adminConfig.questionToVideoEnabled,
                        tag = "mode_question_to_video",
                        onClick = { onSelectMode(VideoMode.QUESTION_TO_VIDEO) }
                    )
                    ModeCard(
                        modifier = Modifier.weight(1f),
                        title = "Text to Long Video",
                        subtitle = "5–30 min marathon (25–200 MCQs)",
                        icon = Icons.Default.MenuBook,
                        accent = BrandOrange,
                        enabled = adminConfig.textToLongVideoEnabled,
                        tag = "mode_text_to_long_video",
                        onClick = { onSelectMode(VideoMode.TEXT_TO_LONG_VIDEO) }
                    )
                }
            }
        }

        // Recent Projects
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Projects",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (projects.isNotEmpty()) {
                    Text(
                        text = "View All",
                        style = MaterialTheme.typography.labelLarge,
                        color = BrandOrange,
                        modifier = Modifier
                            .clickable { onNavigateToProjects() }
                            .padding(8.dp)
                    )
                }
            }
        }

        if (projects.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.VideoLibrary,
                            contentDescription = null,
                            tint = BrandGold,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("No projects yet", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tap Create Video or Try 25 GK MCQs to build your first educational video.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        } else {
            items(projects.take(5), key = { it.id }) { project ->
                RecentProjectCard(project = project, onClick = { onOpenProject(project.id) })
            }
        }
    }
}

@Composable
private fun ModeCard(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (enabled) subtitle else "Disabled by Admin",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecentProjectCard(
    project: VideoProject,
    onClick: () -> Unit
) {
    val statusColor = when (project.statusEnum) {
        ProjectStatus.COMPLETED -> StatusSuccess
        ProjectStatus.FAILED -> StatusError
        ProjectStatus.RENDERING, ProjectStatus.GENERATING -> BrandOrange
        else -> BrandGold
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BrandNavy),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = BrandGold)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${project.modeEnum.displayName} • ${project.slideCount} slides • ${project.aspectRatioEnum.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }
            Surface(
                color = statusColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = project.statusEnum.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
