package com.jarvis.remote.ui.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.remote.ai.VoiceRecorderHelper
import com.jarvis.remote.ai.VoiceSpeakerHelper
import com.jarvis.remote.data.model.VoiceMode
import com.jarvis.remote.ui.components.RioErrorBanner
import com.jarvis.remote.ui.components.RioGlassCard
import com.jarvis.remote.ui.theme.RioCyan
import com.jarvis.remote.ui.theme.RioIndigo
import com.jarvis.remote.ui.theme.RioRose
import com.jarvis.remote.ui.theme.RioViolet
import com.jarvis.remote.ui.theme.RioVoid
import com.jarvis.remote.ui.workspaces.StudioVoiceDecideViewModel
import kotlinx.coroutines.delay

@Composable
fun VoiceScreen(
    viewModel: StudioVoiceDecideViewModel,
    ttsEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.voiceState.collectAsStateWithLifecycle()
    val savedVoices by viewModel.savedVoices.collectAsStateWithLifecycle()

    val recorder = remember { VoiceRecorderHelper(context) }
    val speaker = remember { VoiceSpeakerHelper(context) }
    var isRecording by remember { mutableStateOf(false) }
    var amplitude by remember { mutableFloatStateOf(0.08f) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            recorder.stopAndRelease()
            speaker.shutdown()
        }
    }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            amplitude = recorder.currentAmplitudeNormalized()
            delay(80L)
        }
        amplitude = 0.08f
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionMessage = null
            runCatching {
                recorder.startRecording()
                isRecording = true
            }.onFailure { err ->
                permissionMessage = err.localizedMessage ?: "Unable to start microphone recording."
            }
        } else {
            permissionMessage = "Microphone permission is required for live recording. You can still upload an audio file below."
        }
    }

    val audioFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val mime = context.contentResolver.getType(uri) ?: "audio/mp4"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: ByteArray(0)
                if (bytes.isNotEmpty()) {
                    viewModel.processAudioClip(bytes, mime) { spoken, lang ->
                        if (ttsEnabled) speaker.speak(spoken, lang)
                    }
                }
            }
        }
    }

    val orbScale by animateFloatAsState(
        targetValue = if (isRecording) 1.0f + amplitude * 0.25f else 1.0f,
        animationSpec = spring(dampingRatio = 0.6f),
        label = "voice_orb_scale"
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 10.dp)
    ) {
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                VoiceMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = state.mode == mode,
                        onClick = { viewModel.setVoiceMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(idx, VoiceMode.entries.size),
                        modifier = Modifier.testTag("voice_mode_${mode.name.lowercase()}")
                    ) {
                        Text(mode.label, maxLines = 1)
                    }
                }
            }
        }

        item {
            AnimatedVisibility(visible = state.errorMessage != null || permissionMessage != null) {
                RioErrorBanner(
                    message = state.errorMessage ?: permissionMessage.orEmpty(),
                    onDismiss = {
                        viewModel.dismissVoiceError()
                        permissionMessage = null
                    }
                )
            }
        }

        if (state.mode == VoiceMode.TRANSLATE) {
            item {
                val languages = listOf("English", "Spanish", "French", "German", "Hindi", "Japanese", "Korean")
                RioGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "From: ${state.sourceLang}",
                                style = MaterialTheme.typography.labelMedium,
                                color = RioViolet
                            )
                            IconButton(
                                onClick = { viewModel.swapLanguages() },
                                modifier = Modifier.testTag("voice_swap_lang_button")
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, contentDescription = "Swap languages", tint = RioCyan)
                            }
                            Text(
                                text = "To: ${state.targetLang}",
                                style = MaterialTheme.typography.labelMedium,
                                color = RioCyan
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(languages) { lang ->
                                FilterChip(
                                    selected = state.targetLang == lang,
                                    onClick = { viewModel.setLanguages(state.sourceLang, lang) },
                                    label = { Text(lang) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Animated Voice Orb Card
        item {
            RioGlassCard(highlighted = isRecording, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .scale(orbScale)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = if (isRecording) {
                                        listOf(RioRose, RioViolet, RioVoid)
                                    } else {
                                        listOf(RioCyan, RioIndigo, RioVoid)
                                    }
                                )
                            )
                            .clickable(enabled = !state.isProcessing) {
                                if (isRecording) {
                                    isRecording = false
                                    val bytes = recorder.stopAndReadBytes()
                                    if (bytes != null && bytes.isNotEmpty()) {
                                        viewModel.processAudioClip(bytes, "audio/mp4") { spoken, lang ->
                                            if (ttsEnabled) speaker.speak(spoken, lang)
                                        }
                                    }
                                } else {
                                    speaker.stop()
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        runCatching {
                                            recorder.startRecording()
                                            isRecording = true
                                        }.onFailure { err ->
                                            permissionMessage = err.localizedMessage ?: "Recording failed."
                                        }
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            }
                            .testTag("voice_record_orb"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isProcessing) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurface)
                        } else {
                            Icon(
                                imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (isRecording) "Stop recording" else "Start voice recording",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }

                    Text(
                        text = when {
                            state.isProcessing -> "Processing audio with Gemini..."
                            isRecording -> "Listening... Tap orb to stop and process"
                            state.mode == VoiceMode.ASSISTANT -> "Tap orb to speak with RIO"
                            state.mode == VoiceMode.TRANSCRIBE -> "Tap orb to record & transcribe"
                            else -> "Tap orb to speak & translate to ${state.targetLang}"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    OutlinedButton(
                        onClick = { audioFilePicker.launch(arrayOf("audio/*")) },
                        enabled = !isRecording && !state.isProcessing,
                        modifier = Modifier.testTag("voice_upload_audio_button")
                    ) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Upload Audio File")
                    }
                }
            }
        }

        state.latestRecord?.let { latest ->
            item {
                RioGlassCard(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = latest.mode.label.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = RioCyan
                            )
                            IconButton(
                                onClick = {
                                    val lang = if (latest.mode == VoiceMode.TRANSLATE) latest.targetLang else "English"
                                    speaker.speak(latest.outputText, lang)
                                },
                                modifier = Modifier.testTag("voice_replay_tts_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Play spoken output", tint = RioViolet)
                            }
                        }
                        if (latest.inputTranscript.isNotBlank()) {
                            Text(
                                text = "HEARD: ${latest.inputTranscript}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = latest.outputText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        if (savedVoices.isNotEmpty()) {
            item {
                Text(
                    text = "VOICE LOGS (${savedVoices.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(savedVoices, key = { it.id }) { rec ->
                RioGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${rec.mode.label} · ${rec.targetLang}",
                                style = MaterialTheme.typography.labelMedium,
                                color = RioCyan
                            )
                            Text(
                                text = rec.outputText,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { viewModel.deleteVoice(rec.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete voice record")
                        }
                    }
                }
            }
        }
    }
}
