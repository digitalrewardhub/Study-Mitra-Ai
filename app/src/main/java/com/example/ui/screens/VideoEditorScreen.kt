package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.SlideType
import com.example.data.model.VideoProject
import com.example.data.model.VideoSlide
import com.example.media.VideoRendererEngine
import com.example.media.VoiceStudioManager
import com.example.ui.theme.BrandGold
import com.example.ui.theme.BrandNavy
import com.example.ui.theme.BrandNavyDeep
import com.example.ui.theme.BrandOrange
import com.example.ui.theme.BrandWhite
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.RenderState
import com.example.ui.viewmodel.UiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun VideoEditorScreen(
    project: VideoProject?,
    slidesState: UiState<List<VideoSlide>>,
    renderState: RenderState,
    voiceStudio: VoiceStudioManager,
    onSaveSlide: (VideoSlide) -> Unit,
    onMoveSlide: (Int, Int) -> Unit,
    onDeleteSlide: (VideoSlide) -> Unit,
    onAddSlide: () -> Unit,
    onRegenerateSlide: (VideoSlide) -> Unit,
    onExportMp4: () -> Unit,
    onPlayExportedVideo: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeSlideIndex by remember { mutableIntStateOf(0) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var previewElapsedSec by remember { mutableIntStateOf(0) }
    var editingSlide by remember { mutableStateOf<VideoSlide?>(null) }
    var downloadBanner by remember { mutableStateOf<String?>(null) }

    if (project == null) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Movie, contentDescription = null, tint = BrandGold, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(10.dp))
                Text("No project selected", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Create a project in Studio or open one from My Projects to edit slides and export MP4.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }
        }
        return
    }

    val slides = (slidesState as? UiState.Success)?.data.orEmpty()
    val safeIdx = activeSlideIndex.coerceIn(0, (slides.size - 1).coerceAtLeast(0))
    val activeSlide = slides.getOrNull(safeIdx)

    // Real-time interactive preview loop (countdown timer + answer reveal + TTS voice)
    LaunchedEffect(isPreviewPlaying, safeIdx, slides.size) {
        if (isPreviewPlaying && activeSlide != null) {
            previewElapsedSec = 0
            val narration = activeSlide.narrationText ?: activeSlide.title
            voiceStudio.speakPreview(narration, project.languageEnum, project.voiceGenderEnum, project.voiceSpeed.toFloat())
            val dur = activeSlide.durationSec.toInt().coerceAtLeast(4)
            for (sec in 1..dur) {
                delay(1000L)
                if (!isPreviewPlaying) break
                previewElapsedSec = sec
            }
            if (isPreviewPlaying) {
                if (safeIdx < slides.lastIndex) {
                    activeSlideIndex = safeIdx + 1
                } else {
                    isPreviewPlaying = false
                }
            }
        } else {
            voiceStudio.stopSpeaking()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${slides.size} slides • ${project.aspectRatioEnum.label} • ${project.qualityEnum.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
                OutlinedButton(onClick = onAddSlide, modifier = Modifier.testTag("editor_add_slide_button")) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Slide")
                }
            }
        }

        // Live Interactive Slide Preview Canvas
        if (activeSlide != null) {
            item {
                val aspect = project.aspectRatioEnum.ratioFloat.coerceIn(0.6f, 1.8f)
                val thinkingSec = activeSlide.thinkingTimerSec.toInt().coerceAtLeast(1)
                val isRevealed = previewElapsedSec >= thinkingSec
                val remaining = (thinkingSec - previewElapsedSec).coerceAtLeast(0)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(BrandNavyDeep, BrandNavy)))
                ) {
                    if (!activeSlide.imageUri.isNullOrBlank()) {
                        AsyncImage(
                            model = activeSlide.imageUri,
                            contentDescription = "Slide background",
                            contentScale = ContentScale.Crop,
                            alpha = 0.45f,
                            modifier = Modifier.matchParentSize()
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_slide_backdrop),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.65f,
                            modifier = Modifier.matchParentSize()
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Top Slide Badge & Countdown Timer
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(color = BrandNavy.copy(alpha = 0.85f), shape = RoundedCornerShape(50)) {
                                Text(
                                    text = if (activeSlide.slideTypeEnum == SlideType.QUESTION) {
                                        "Question ${activeSlide.questionNumber} (${safeIdx + 1}/${slides.size})"
                                    } else {
                                        "${activeSlide.slideTypeEnum.label} (${safeIdx + 1}/${slides.size})"
                                    },
                                    color = BrandGold,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }

                            if (activeSlide.slideTypeEnum == SlideType.QUESTION) {
                                Surface(
                                    color = if (isRevealed) StatusSuccess else BrandOrange,
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = if (isRevealed) "Answer: ${activeSlide.correctOption}" else "Timer: ${remaining}s",
                                        color = BrandWhite,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Slide Question or Scene Body
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = activeSlide.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = BrandWhite,
                                fontWeight = FontWeight.Bold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (activeSlide.slideTypeEnum == SlideType.QUESTION) {
                                val opts = listOf(
                                    "A" to activeSlide.optionA.orEmpty(),
                                    "B" to activeSlide.optionB.orEmpty(),
                                    "C" to activeSlide.optionC.orEmpty(),
                                    "D" to activeSlide.optionD.orEmpty()
                                )
                                opts.forEach { (letter, opt) ->
                                    val isCorrect = isRevealed && activeSlide.correctOption == letter
                                    Surface(
                                        color = if (isCorrect) StatusSuccess else BrandNavy.copy(alpha = 0.78f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(
                                                width = 1.dp,
                                                color = if (isCorrect) BrandWhite else BrandGold.copy(alpha = 0.35f),
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                    ) {
                                        Text(
                                            text = "$letter. $opt",
                                            color = BrandWhite,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = isRevealed && !activeSlide.explanation.isNullOrBlank()) {
                                    Surface(
                                        color = StatusSuccess.copy(alpha = 0.9f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Explanation: ${activeSlide.explanation}",
                                            color = BrandWhite,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(8.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Subtitle Bar
                        Surface(
                            color = BrandNavyDeep.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = activeSlide.subtitleText?.takeIf { it.isNotBlank() } ?: activeSlide.title,
                                color = BrandGold,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Preview Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { isPreviewPlaying = !isPreviewPlaying },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandOrange, contentColor = BrandWhite),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(if (isPreviewPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPreviewPlaying) "Pause Preview" else "Preview with Voice")
                    }
                    OutlinedButton(
                        onClick = {
                            isPreviewPlaying = false
                            previewElapsedSec = activeSlide.thinkingTimerSec.toInt()
                        }
                    ) {
                        Text("Reveal Answer")
                    }
                }
            }
        }

        // Export Real MP4 Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Real MP4 & SRT Subtitle Export", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    when (renderState) {
                        is RenderState.Rendering -> {
                            Text(renderState.stage, style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(
                                progress = { renderState.fraction },
                                color = BrandOrange,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        is RenderState.Completed -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StatusSuccess)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "MP4 Ready (${renderState.output.durationSec}s, ${renderState.output.fileSizeBytes / 1024} KB)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StatusSuccess
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onPlayExportedVideo(renderState.output.mp4File.absolutePath, project.title) },
                                    colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess, contentColor = BrandWhite),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play MP4")
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val res = VideoRendererEngine.saveToPublicDownloads(
                                                context,
                                                renderState.output.mp4File,
                                                "video/mp4"
                                            )
                                            downloadBanner = res.getOrElse { it.localizedMessage }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Downloads")
                                }
                                IconButton(
                                    onClick = {
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            renderState.output.mp4File
                                        )
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "video/mp4"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Share StudyMitra Video"))
                                    }
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "Share MP4")
                                }
                            }
                        }
                        is RenderState.Error -> {
                            Text(renderState.message, color = StatusError, style = MaterialTheme.typography.bodySmall)
                        }
                        RenderState.Idle -> {
                            val existingPath = project.localVideoPath
                            if (!existingPath.isNullOrBlank() && File(existingPath).exists()) {
                                OutlinedButton(onClick = { onPlayExportedVideo(existingPath, project.title) }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Watch Last Exported MP4")
                                }
                            }
                        }
                    }

                    if (downloadBanner != null) {
                        Text(downloadBanner.orEmpty(), style = MaterialTheme.typography.bodySmall, color = BrandGold)
                    }

                    Button(
                        onClick = onExportMp4,
                        enabled = renderState !is RenderState.Rendering && slides.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandOrange, contentColor = BrandWhite),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_mp4_button")
                    ) {
                        Icon(Icons.Default.Movie, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Render & Export Real MP4")
                    }
                }
            }
        }

        // Slide Timeline List
        item {
            Text("Slides Timeline (1 Question = 1 Slide)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        itemsIndexed(slides, key = { idx, s -> s.id.ifBlank { "slide_$idx" } }) { idx, slide ->
            val selected = idx == safeIdx
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) BrandOrange.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        activeSlideIndex = idx
                        previewElapsedSec = 0
                    }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (selected) BrandOrange else BrandNavy),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${idx + 1}", color = BrandWhite, style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = slide.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${slide.slideTypeEnum.label} • ${slide.durationSec}s • ${slide.backgroundThemeEnum.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                    }
                    IconButton(onClick = { onMoveSlide(idx, idx - 1) }, enabled = idx > 0) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onMoveSlide(idx, idx + 1) }, enabled = idx < slides.lastIndex) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onRegenerateSlide(slide) }) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "Regenerate with AI", tint = BrandGold, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { editingSlide = slide }) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Slide", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onDeleteSlide(slide) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Slide", tint = StatusError, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    editingSlide?.let { slide ->
        EditQuestionDialog(
            slide = slide,
            onDismiss = { editingSlide = null },
            onSave = { updated ->
                onSaveSlide(updated)
                editingSlide = null
            }
        )
    }
}
