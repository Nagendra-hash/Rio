package com.jarvis.remote.ui.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.remote.data.model.ImageStudioMode
import com.jarvis.remote.ui.components.RioErrorBanner
import com.jarvis.remote.ui.components.RioGlassCard
import com.jarvis.remote.ui.components.RioShimmerBox
import com.jarvis.remote.ui.theme.RioBorder
import com.jarvis.remote.ui.theme.RioCyan
import com.jarvis.remote.ui.theme.RioPanel
import com.jarvis.remote.ui.theme.RioPanelElevated
import com.jarvis.remote.ui.theme.RioViolet
import com.jarvis.remote.ui.workspaces.StudioVoiceDecideViewModel

@Composable
fun StudioScreen(
    viewModel: StudioVoiceDecideViewModel,
    modifier: Modifier = Modifier
) {
    var activeSegment by remember { mutableIntStateOf(0) } // 0 = Image Studio, 1 = Document Lab

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp)
        ) {
            SegmentedButton(
                selected = activeSegment == 0,
                onClick = { activeSegment = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                icon = { Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("studio_tab_images")
            ) {
                Text("Image Studio")
            }
            SegmentedButton(
                selected = activeSegment == 1,
                onClick = { activeSegment = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                icon = { Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("studio_tab_docs")
            ) {
                Text("Document Lab")
            }
        }

        if (activeSegment == 0) {
            ImageStudioPane(viewModel = viewModel)
        } else {
            DocumentLabPane(viewModel = viewModel)
        }
    }
}

@Composable
private fun ImageStudioPane(viewModel: StudioVoiceDecideViewModel) {
    val context = LocalContext.current
    val state by viewModel.imageState.collectAsStateWithLifecycle()
    val savedImages by viewModel.savedImages.collectAsStateWithLifecycle()

    var promptText by remember { mutableStateOf("") }
    var pickedEditBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()?.let { bmp ->
                pickedEditBitmap = bmp
                viewModel.setImageMode(ImageStudioMode.EDIT)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            AnimatedVisibility(visible = state.errorMessage != null) {
                state.errorMessage?.let { msg ->
                    RioErrorBanner(message = msg, onDismiss = { viewModel.dismissImageError() })
                }
            }
        }

        item {
            RioGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Gemini Nano Banana 2.1",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("image_pick_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "Pick photo to edit",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (pickedEditBitmap != null) "Change Photo" else "Edit Photo")
                        }
                    }

                    if (pickedEditBitmap != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                bitmap = pickedEditBitmap!!.asImageBitmap(),
                                contentDescription = "Selected source image for editing",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Text(
                                text = "Edit mode active — describe how to transform this image",
                                style = MaterialTheme.typography.bodySmall,
                                color = RioCyan,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    pickedEditBitmap = null
                                    viewModel.setImageMode(ImageStudioMode.CREATE)
                                }
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear edit photo")
                            }
                        }
                    }

                    val ratios = listOf("1:1", "16:9", "9:16", "4:3")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ratios) { ratio ->
                            FilterChip(
                                selected = state.aspectRatio == ratio,
                                onClick = { viewModel.setAspectRatio(ratio) },
                                label = { Text(ratio) },
                                modifier = Modifier.testTag("aspect_ratio_$ratio")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        placeholder = {
                            Text(
                                if (pickedEditBitmap != null) "Describe edits (e.g. cybernetic twilight lighting)..."
                                else "Describe an image to create..."
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("image_prompt_input"),
                        shape = RoundedCornerShape(14.dp),
                        minLines = 2,
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = RioPanelElevated,
                            unfocusedContainerColor = RioPanel,
                            focusedBorderColor = RioViolet,
                            unfocusedBorderColor = RioBorder
                        )
                    )

                    Button(
                        onClick = { viewModel.generateImage(promptText, pickedEditBitmap) },
                        enabled = promptText.isNotBlank() && !state.isGenerating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("image_generate_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = RioViolet)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (state.isGenerating) "Synthesizing..."
                            else if (pickedEditBitmap != null) "Apply Edit"
                            else "Generate Image"
                        )
                    }
                }
            }
        }

        if (state.isGenerating) {
            item {
                RioShimmerBox(
                    label = "Rendering Canvas",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                )
            }
        } else if (state.latestBitmap != null) {
            item {
                RioGlassCard(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Image(
                            bitmap = state.latestBitmap!!.asImageBitmap(),
                            contentDescription = state.latestPrompt,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = state.latestPrompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (savedImages.isNotEmpty()) {
            item {
                Text(
                    text = "RECENT CREATIONS (${savedImages.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(savedImages, key = { it.id }) { item ->
                RioGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.loadSavedImage(item) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.mode.name} · ${item.aspectRatio}",
                                style = MaterialTheme.typography.labelSmall,
                                color = RioCyan
                            )
                        }
                        IconButton(onClick = { viewModel.deleteImage(item) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete image record")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentLabPane(viewModel: StudioVoiceDecideViewModel) {
    val context = LocalContext.current
    val state by viewModel.docState.collectAsStateWithLifecycle()
    val savedDocs by viewModel.savedDocuments.collectAsStateWithLifecycle()
    var questionText by remember { mutableStateOf("") }

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val mime = context.contentResolver.getType(uri) ?: "application/pdf"
                var displayName = "Selected File"
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && cursor.moveToFirst()) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: ByteArray(0)
                viewModel.attachDocument(displayName, mime, bytes)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            AnimatedVisibility(visible = state.errorMessage != null) {
                state.errorMessage?.let { msg ->
                    RioErrorBanner(message = msg, onDismiss = { viewModel.dismissDocError() })
                }
            }
        }

        item {
            RioGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Document & File Intelligence",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Upload PDF, Word (.docx), Excel (.xlsx), PowerPoint (.pptx), text, or images (up to 18 MB).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedButton(
                        onClick = {
                            docPicker.launch(
                                arrayOf(
                                    "application/pdf",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                    "text/plain",
                                    "image/*"
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("doc_pick_file_button")
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(state.selectedFileName ?: "Select Document or File")
                    }

                    if (state.selectedFileName != null) {
                        val kb = (state.selectedBytes?.size ?: 0) / 1024
                        Text(
                            text = "Ready: ${state.selectedFileName} (${kb} KB · ${state.selectedMimeType})",
                            style = MaterialTheme.typography.labelMedium,
                            color = RioCyan
                        )
                    }

                    OutlinedTextField(
                        value = questionText,
                        onValueChange = { questionText = it },
                        placeholder = { Text("Ask a question or leave blank for executive summary...") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("doc_question_input"),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = RioPanelElevated,
                            unfocusedContainerColor = RioPanel,
                            focusedBorderColor = RioViolet,
                            unfocusedBorderColor = RioBorder
                        )
                    )

                    Button(
                        onClick = { viewModel.analyzeAttachedDocument(questionText) },
                        enabled = state.selectedBytes != null && !state.isAnalyzing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("doc_analyze_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = RioViolet)
                    ) {
                        if (state.isAnalyzing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Analyzing File...")
                        } else {
                            Text("Analyze with Gemini 4 Hydrogen")
                        }
                    }
                }
            }
        }

        state.activeResult?.let { active ->
            item {
                RioGlassCard(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = active.fileName,
                            style = MaterialTheme.typography.titleMedium,
                            color = RioCyan
                        )
                        Text(
                            text = active.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (active.keyPoints.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "EXTRACTED KEY POINTS",
                                style = MaterialTheme.typography.labelMedium,
                                color = RioViolet
                            )
                            active.keyPoints.forEach { pt ->
                                Text(
                                    text = "• $pt",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        if (savedDocs.isNotEmpty()) {
            item {
                Text(
                    text = "ANALYZED DOCUMENTS (${savedDocs.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(savedDocs, key = { it.id }) { doc ->
                RioGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.selectDocumentRecord(doc) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = doc.fileName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = doc.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { viewModel.deleteDocument(doc.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete document analysis")
                        }
                    }
                }
            }
        }
    }
}
