package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.AdminConfig
import com.example.data.model.AspectRatioOption
import com.example.data.model.BackgroundTheme
import com.example.data.model.UserProfile
import com.example.data.model.ValidationStatus
import com.example.data.model.VideoLanguage
import com.example.data.model.VideoMode
import com.example.data.model.VideoQuality
import com.example.data.model.VideoSlide
import com.example.data.model.VoiceGender
import com.example.ui.theme.BrandGold
import com.example.ui.theme.BrandNavy
import com.example.ui.theme.BrandOrange
import com.example.ui.theme.BrandWhite
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.viewmodel.ActionState
import com.example.ui.viewmodel.CreatorDraftState
import com.example.ui.viewmodel.ThumbnailState

private val DURATION_OPTIONS_SEC = listOf(
    15 to "15s",
    30 to "30s",
    60 to "60s",
    120 to "2m",
    300 to "5m",
    600 to "10m",
    900 to "15m",
    1200 to "20m",
    1800 to "30m"
)

@Composable
fun CreateStudioScreen(
    draft: CreatorDraftState,
    adminConfig: AdminConfig,
    userProfile: UserProfile?,
    actionState: ActionState,
    thumbnailState: ThumbnailState,
    isSpeakingPreview: Boolean,
    estimatedCredits: Long,
    estimatedDurationSec: Int,
    onUpdateDraft: ((CreatorDraftState) -> CreatorDraftState) -> Unit,
    onSelectAspectRatio: (AspectRatioOption) -> Unit,
    onLoadSample25: () -> Unit,
    onParseMcqs: () -> Unit,
    onAiValidateMcqs: () -> Unit,
    onUpdateParsedSlide: (Int, VideoSlide) -> Unit,
    onPreviewVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onGenerateThumbnail: (String, AspectRatioOption) -> Unit,
    onCreateProject: () -> Unit,
    onDismissAction: () -> Unit
) {
    var editingParsedSlidePair by remember { mutableStateOf<Pair<Int, VideoSlide>?>(null) }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onUpdateDraft { d ->
                d.copy(selectedImageUris = (d.selectedImageUris + uris.map { it.toString() }).distinct())
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("Create AI Video", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Configure mode, validate 1-question-per-slide MCQs, customize Hindi/English voice, and preview cost.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
        }

        // Action Status Banner
        if (actionState !is ActionState.Idle) {
            item {
                val (bg, textColor, msg) = when (actionState) {
                    is ActionState.Loading -> Triple(BrandNavy, BrandWhite, actionState.message)
                    is ActionState.Success -> Triple(StatusSuccess.copy(alpha = 0.16f), StatusSuccess, actionState.message)
                    is ActionState.Error -> Triple(StatusError.copy(alpha = 0.16f), StatusError, actionState.message)
                    ActionState.Idle -> Triple(BrandNavy, BrandWhite, "")
                }
                Surface(
                    color = bg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodyMedium, color = textColor, modifier = Modifier.weight(1f))
                            if (actionState !is ActionState.Loading) {
                                TextButton(onClick = onDismissAction) { Text("OK") }
                            }
                        }
                        if (actionState is ActionState.Loading) {
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = BrandOrange)
                        }
                    }
                }
            }
        }

        // Mode Selector
        item {
            SectionTitle("1. Video Generation Mode")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VideoMode.entries.forEach { mode ->
                    FilterChip(
                        selected = draft.mode == mode,
                        onClick = { onUpdateDraft { it.copy(mode = mode) } },
                        label = { Text(mode.displayName) },
                        modifier = Modifier.testTag("studio_mode_${mode.name.lowercase()}")
                    )
                }
            }
        }

        // Title & Input Content
        item {
            OutlinedTextField(
                value = draft.title,
                onValueChange = { title -> onUpdateDraft { it.copy(title = title) } },
                label = { Text("Video Title") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_title_input")
            )
        }

        if (draft.mode == VideoMode.IMAGE_TO_VIDEO) {
            item {
                SectionTitle("2. Upload Images (Zero-Permission Photo Picker)")
                Button(
                    onClick = {
                        multiPhotoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandOrange, contentColor = BrandWhite),
                    modifier = Modifier.testTag("pick_images_button")
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Select Photos (${draft.selectedImageUris.size} chosen)")
                }
                if (draft.selectedImageUris.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(draft.selectedImageUris) { uri ->
                            AsyncImage(
                                model = uri,
                                contentDescription = "Selected scene image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = draft.sourceText,
                    onValueChange = { txt -> onUpdateDraft { it.copy(sourceText = txt) } },
                    label = { Text("Narration Script / Captions (Optional)") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionTitle(
                        if (draft.mode == VideoMode.TEXT_TO_VIDEO) "2. Topic or Script"
                        else "2. Paste Topic, Chapter, or 25–200 MCQs"
                    )
                    if (draft.mode == VideoMode.QUESTION_TO_VIDEO || draft.mode == VideoMode.TEXT_TO_LONG_VIDEO) {
                        TextButton(onClick = onLoadSample25) {
                            Text("Load 25 GK MCQs", color = BrandOrange)
                        }
                    }
                }

                OutlinedTextField(
                    value = draft.sourceText,
                    onValueChange = { txt -> onUpdateDraft { it.copy(sourceText = txt) } },
                    label = {
                        Text(
                            if (draft.mode == VideoMode.TEXT_TO_VIDEO) "Enter topic or full script..."
                            else "Paste MCQs (Q1... A... B... C... D... Answer: B) or enter any exam topic..."
                        )
                    },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("studio_source_input")
                )

                if (draft.mode == VideoMode.QUESTION_TO_VIDEO || draft.mode == VideoMode.TEXT_TO_LONG_VIDEO) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onParseMcqs,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("parse_mcqs_button")
                        ) {
                            Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Parse 1-Per-Slide")
                        }
                        Button(
                            onClick = onAiValidateMcqs,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandNavy, contentColor = BrandWhite),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ai_validate_mcqs_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("AI Validate")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "AI Question Count (if generating from topic): ${draft.requestedMcqCount} MCQs",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = draft.requestedMcqCount.toFloat(),
                        onValueChange = { v -> onUpdateDraft { it.copy(requestedMcqCount = v.toInt()) } },
                        valueRange = 3f..30f
                    )
                }
            }
        }

        // Parsed Question Validation Review Section (STRICT 1 QUESTION PER SLIDE)
        val summary = draft.parsedSummary
        if (summary != null && summary.slides.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "Question Validation Report (1 Slide = 1 Question)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill("${summary.validCount} Valid", StatusSuccess)
                            if (summary.duplicateCount > 0) StatusPill("${summary.duplicateCount} Dup", StatusWarning)
                            if (summary.missingOptionsCount > 0) StatusPill("${summary.missingOptionsCount} Missing Opts", StatusError)
                            if (summary.ambiguousCount > 0) StatusPill("${summary.ambiguousCount} Ambiguous", StatusError)
                        }
                        if (summary.needsReviewCount > 0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Tap any flagged question below to review and confirm its answer before video export.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarning
                            )
                        }
                    }
                }
            }

            val orderedSlides = summary.slides.mapIndexed { i, s -> i to s }
                .sortedBy { if (it.second.validationStatusEnum == ValidationStatus.VALID) 1 else 0 }
                .take(12)

            itemsIndexed(orderedSlides) { _, pair ->
                val (origIndex, slide) = pair
                val isValid = slide.validationStatusEnum == ValidationStatus.VALID
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isValid) MaterialTheme.colorScheme.surfaceContainer
                        else StatusWarning.copy(alpha = 0.12f)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editingParsedSlidePair = origIndex to slide }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isValid) Icons.Default.CheckCircle else Icons.Default.Warning,
                            contentDescription = null,
                            tint = if (isValid) StatusSuccess else StatusWarning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Q${slide.questionNumber}: ${slide.title}",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${slide.validationStatusEnum.label} • Ans: ${slide.correctOption.ifBlank { "Needs Review" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                            )
                        }
                        Icon(Icons.Default.Edit, contentDescription = "Edit Question")
                    }
                }
            }
        }

        // AI Voice Generator Settings
        item {
            SectionTitle("3. AI Voice Studio (Hindi, English & Bilingual)")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VideoLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = draft.language == lang,
                        onClick = { onUpdateDraft { it.copy(language = lang) } },
                        label = { Text(lang.label) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoiceGender.entries.forEach { gender ->
                    FilterChip(
                        selected = draft.voiceGender == gender,
                        onClick = { onUpdateDraft { it.copy(voiceGender = gender) } },
                        label = { Text(gender.label) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Speaking Speed: ${String.format(java.util.Locale.US, "%.2fx", draft.voiceSpeed)}", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = draft.voiceSpeed,
                onValueChange = { spd -> onUpdateDraft { it.copy(voiceSpeed = spd) } },
                valueRange = 0.65f..1.65f
            )
            Text("Thinking Timer: ${draft.thinkingTimerSec}s  •  Pause Between Questions: ${draft.pauseBetweenQuestionsSec}s", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = draft.thinkingTimerSec.toFloat(),
                onValueChange = { t -> onUpdateDraft { it.copy(thinkingTimerSec = t.toInt()) } },
                valueRange = 3f..5f
            )
            OutlinedButton(
                onClick = { if (isSpeakingPreview) onStopVoice() else onPreviewVoice() },
                modifier = Modifier.testTag("voice_preview_button")
            ) {
                Icon(
                    imageVector = if (isSpeakingPreview) Icons.Default.Stop else Icons.Default.RecordVoiceOver,
                    contentDescription = null
                )
                Spacer(Modifier.width(8.dp))
                Text(if (isSpeakingPreview) "Stop Voice Preview" else "Preview AI Voice")
            }
        }

        // Video Settings
        item {
            SectionTitle("4. Video Settings (Duration, Format & Quality)")
            Text("Target Duration", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DURATION_OPTIONS_SEC.forEach { (sec, label) ->
                    FilterChip(
                        selected = draft.targetDurationSec == sec,
                        onClick = { onUpdateDraft { it.copy(targetDurationSec = sec) } },
                        label = { Text(label) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text("Video Format", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AspectRatioOption.entries.forEach { ratio ->
                    FilterChip(
                        selected = draft.aspectRatio == ratio,
                        onClick = { onSelectAspectRatio(ratio) },
                        label = { Text("${ratio.label} (${ratio.description.substringBefore(" ")})") }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text("Codec-Verified Quality", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoQuality.entries.forEach { q ->
                    val supported = q in draft.supportedQualities
                    FilterChip(
                        selected = draft.quality == q,
                        enabled = supported,
                        onClick = { onUpdateDraft { it.copy(quality = q) } },
                        label = { Text(if (supported) q.label else "${q.label} (N/A)") }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text("Slide Background Theme", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackgroundTheme.entries.filter { it != BackgroundTheme.CUSTOM_IMAGE }.forEach { theme ->
                    FilterChip(
                        selected = draft.backgroundTheme == theme,
                        onClick = { onUpdateDraft { it.copy(backgroundTheme = theme) } },
                        label = { Text(theme.label) }
                    )
                }
            }
        }

        // AI Thumbnail Generator (Nano Banana 2.1)
        item {
            SectionTitle("5. AI Thumbnail Generator (Nano Banana 2.1)")
            OutlinedTextField(
                value = draft.thumbnailPrompt,
                onValueChange = { p -> onUpdateDraft { it.copy(thumbnailPrompt = p) } },
                label = { Text("Thumbnail Visual Prompt") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { onGenerateThumbnail(draft.thumbnailPrompt, draft.aspectRatio) },
                enabled = thumbnailState !is ThumbnailState.Loading && adminConfig.aiImageGenEnabled
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (adminConfig.aiImageGenEnabled) "Generate AI Thumbnail" else "Thumbnail Gen Disabled by Admin")
            }
            Spacer(Modifier.height(10.dp))
            when (thumbnailState) {
                is ThumbnailState.Loading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Generating thumbnail with Gemini (30–60s)...")
                    }
                }
                is ThumbnailState.Success -> {
                    Image(
                        bitmap = thumbnailState.bitmap.asImageBitmap(),
                        contentDescription = "Generated AI Thumbnail",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                }
                is ThumbnailState.Error -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = StatusError)
                        Spacer(Modifier.width(6.dp))
                        Text(thumbnailState.message, color = StatusError, style = MaterialTheme.typography.bodySmall)
                    }
                }
                ThumbnailState.Idle -> {}
            }
        }

        // Pre-Generation Cost & Duration Summary + Generate CTA
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BrandNavy),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text("Pre-Generation Estimate", style = MaterialTheme.typography.titleMedium, color = BrandGold, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Estimated Duration: ${estimatedDurationSec / 60}m ${estimatedDurationSec % 60}s",
                        color = BrandWhite,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Estimated Cost: $estimatedCredits credits (Your balance: ${userProfile?.credits ?: 0} cr)",
                        color = BrandWhite.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onCreateProject,
                        enabled = actionState !is ActionState.Loading,
                        colors = ButtonDefaults.buttonColors(containerColor = BrandOrange, contentColor = BrandWhite),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("create_generate_project_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Create Project & Open Editor", fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    editingParsedSlidePair?.let { (idx, slide) ->
        EditQuestionDialog(
            slide = slide,
            onDismiss = { editingParsedSlidePair = null },
            onSave = { updated ->
                onUpdateParsedSlide(idx, updated)
                editingParsedSlidePair = null
            }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun StatusPill(label: String, color: androidx.compose.ui.graphics.Color) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun EditQuestionDialog(
    slide: VideoSlide,
    onDismiss: () -> Unit,
    onSave: (VideoSlide) -> Unit
) {
    var title by remember(slide) { mutableStateOf(slide.title) }
    var optA by remember(slide) { mutableStateOf(slide.optionA.orEmpty()) }
    var optB by remember(slide) { mutableStateOf(slide.optionB.orEmpty()) }
    var optC by remember(slide) { mutableStateOf(slide.optionC.orEmpty()) }
    var optD by remember(slide) { mutableStateOf(slide.optionD.orEmpty()) }
    var correct by remember(slide) { mutableStateOf(slide.correctOption) }
    var explanation by remember(slide) { mutableStateOf(slide.explanation.orEmpty()) }
    var subtitle by remember(slide) { mutableStateOf(slide.subtitleText.orEmpty()) }
    var duration by remember(slide) { mutableStateOf(slide.durationSec.toInt()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Slide #${slide.orderIndex + 1}") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Question / Slide Title") }, modifier = Modifier.fillMaxWidth())
                }
                if (slide.slideTypeEnum.name == "QUESTION") {
                    item { OutlinedTextField(value = optA, onValueChange = { optA = it }, label = { Text("Option A") }, modifier = Modifier.fillMaxWidth()) }
                    item { OutlinedTextField(value = optB, onValueChange = { optB = it }, label = { Text("Option B") }, modifier = Modifier.fillMaxWidth()) }
                    item { OutlinedTextField(value = optC, onValueChange = { optC = it }, label = { Text("Option C") }, modifier = Modifier.fillMaxWidth()) }
                    item { OutlinedTextField(value = optD, onValueChange = { optD = it }, label = { Text("Option D") }, modifier = Modifier.fillMaxWidth()) }
                    item {
                        Text("Correct Answer", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("A", "B", "C", "D").forEach { letter ->
                                FilterChip(
                                    selected = correct == letter,
                                    onClick = { correct = letter },
                                    label = { Text(letter) }
                                )
                            }
                        }
                    }
                    item { OutlinedTextField(value = explanation, onValueChange = { explanation = it }, label = { Text("Explanation") }, modifier = Modifier.fillMaxWidth()) }
                }
                item { OutlinedTextField(value = subtitle, onValueChange = { subtitle = it }, label = { Text("Subtitle Text") }, modifier = Modifier.fillMaxWidth()) }
                item {
                    Text("Slide Duration: ${duration}s", style = MaterialTheme.typography.bodySmall)
                    Slider(value = duration.toFloat(), onValueChange = { duration = it.toInt() }, valueRange = 4f..45f)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    slide.copy(
                        title = title,
                        optionA = optA.ifBlank { null },
                        optionB = optB.ifBlank { null },
                        optionC = optC.ifBlank { null },
                        optionD = optD.ifBlank { null },
                        correctOption = correct,
                        explanation = explanation.ifBlank { null },
                        subtitleText = subtitle.ifBlank { title },
                        durationSec = duration.toLong()
                    )
                )
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
