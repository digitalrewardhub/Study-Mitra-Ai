package com.example.ui.screens

import android.content.Intent
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.example.data.model.ProjectStatus
import com.example.data.model.VideoProject
import com.example.media.VideoRendererEngine
import com.example.ui.theme.BrandGold
import com.example.ui.theme.BrandOrange
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import kotlinx.coroutines.launch
import java.io.File

private enum class ProjectFilter(val label: String) {
    ALL("All"),
    DRAFTS("Drafts"),
    PROCESSING("Processing"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    DOWNLOADS("My Downloads")
}

@Composable
fun ProjectsScreen(
    projects: List<VideoProject>,
    onOpenInEditor: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onPlayVideo: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeFilter by remember { mutableStateOf(ProjectFilter.ALL) }
    var renameTarget by remember { mutableStateOf<VideoProject?>(null) }
    var deleteTarget by remember { mutableStateOf<VideoProject?>(null) }
    var feedbackMsg by remember { mutableStateOf<String?>(null) }

    val filtered = remember(projects, activeFilter) {
        when (activeFilter) {
            ProjectFilter.ALL -> projects
            ProjectFilter.DRAFTS -> projects.filter { it.statusEnum == ProjectStatus.DRAFT }
            ProjectFilter.PROCESSING -> projects.filter {
                it.statusEnum in listOf(ProjectStatus.VALIDATING, ProjectStatus.GENERATING, ProjectStatus.RENDERING)
            }
            ProjectFilter.COMPLETED -> projects.filter { it.statusEnum == ProjectStatus.COMPLETED }
            ProjectFilter.FAILED -> projects.filter { it.statusEnum == ProjectStatus.FAILED }
            ProjectFilter.DOWNLOADS -> projects.filter {
                val p = it.localVideoPath
                !p.isNullOrBlank() && File(p).exists()
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("My Projects & Downloads", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProjectFilter.entries.forEach { f ->
                    FilterChip(
                        selected = activeFilter == f,
                        onClick = { activeFilter = f },
                        label = { Text(f.label) }
                    )
                }
            }
        }

        if (feedbackMsg != null) {
            item {
                Surface(color = BrandGold.copy(alpha = 0.16f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(feedbackMsg.orEmpty(), modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = BrandGold, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("No projects in ${activeFilter.label}", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { project ->
                val videoExists = !project.localVideoPath.isNullOrBlank() && File(project.localVideoPath).exists()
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
                        .clickable { onOpenInEditor(project.id) }
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    project.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${project.modeEnum.displayName} • ${project.slideCount} slides • ${project.qualityEnum.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                            Surface(color = statusColor.copy(alpha = 0.16f), shape = RoundedCornerShape(50)) {
                                Text(
                                    project.statusEnum.label,
                                    color = statusColor,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (!project.errorMessage.isNullOrBlank() && project.statusEnum == ProjectStatus.FAILED) {
                            Spacer(Modifier.height(6.dp))
                            Text(project.errorMessage, color = StatusError, style = MaterialTheme.typography.bodySmall)
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            if (videoExists) {
                                IconButton(onClick = { onPlayVideo(project.localVideoPath!!, project.title) }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Watch MP4", tint = StatusSuccess)
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        val res = VideoRendererEngine.saveToPublicDownloads(
                                            context,
                                            File(project.localVideoPath!!),
                                            "video/mp4"
                                        )
                                        feedbackMsg = res.getOrElse { it.localizedMessage }
                                    }
                                }) {
                                    Icon(Icons.Default.Download, contentDescription = "Save to Downloads")
                                }
                                IconButton(onClick = {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        File(project.localVideoPath!!)
                                    )
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "video/mp4"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Share Video"))
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = "Share Video")
                                }
                            }
                            IconButton(onClick = { onOpenInEditor(project.id) }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Project")
                            }
                            IconButton(onClick = { renameTarget = project }) {
                                Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Rename Project")
                            }
                            IconButton(onClick = { deleteTarget = project }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Project", tint = StatusError)
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        var newName by remember(target) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Project") },
            text = {
                OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                Button(onClick = {
                    onRenameProject(target.id, newName)
                    renameTarget = null
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Project?") },
            text = { Text("Delete \"${target.title}\" and all its slides permanently?") },
            confirmButton = {
                Button(onClick = {
                    onDeleteProject(target.id)
                    deleteTarget = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun Mp4VideoPlayerDialog(
    videoPath: String,
    title: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setVideoPath(videoPath)
                        setOnPreparedListener { mp ->
                            mp.isLooping = false
                            start()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
            )
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        }
    )
}
