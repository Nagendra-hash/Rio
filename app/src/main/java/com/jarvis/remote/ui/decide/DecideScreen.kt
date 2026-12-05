package com.jarvis.remote.ui.decide

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.remote.data.model.DecisionRecordItem
import com.jarvis.remote.data.model.DecisionVerdict
import com.jarvis.remote.ui.components.RioErrorBanner
import com.jarvis.remote.ui.components.RioGlassCard
import com.jarvis.remote.ui.theme.RioAmber
import com.jarvis.remote.ui.theme.RioBorder
import com.jarvis.remote.ui.theme.RioCyan
import com.jarvis.remote.ui.theme.RioEmerald
import com.jarvis.remote.ui.theme.RioPanel
import com.jarvis.remote.ui.theme.RioPanelElevated
import com.jarvis.remote.ui.theme.RioRose
import com.jarvis.remote.ui.theme.RioViolet
import com.jarvis.remote.ui.workspaces.StudioVoiceDecideViewModel

private data class RubricPreset(
    val name: String,
    val criteriaCsv: String
)

private val PRESETS = listOf(
    RubricPreset("Yes/No Gate", "Strategic Fit, Technical Feasibility, Risk Level"),
    RubricPreset("Priority Triage", "Urgency, User Impact, Effort Efficiency"),
    RubricPreset("Proposal Rubric", "Clarity, ROI Potential, Execution Plan, Scalability"),
    RubricPreset("Custom Criteria", "Feasibility, Impact, Risk")
)

@Composable
fun DecideScreen(
    viewModel: StudioVoiceDecideViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.decideState.collectAsStateWithLifecycle()
    val savedDecisions by viewModel.savedDecisions.collectAsStateWithLifecycle()

    var selectedPreset by remember { mutableStateOf(PRESETS.first()) }
    var criteriaInput by remember { mutableStateOf(PRESETS.first().criteriaCsv) }
    var subjectInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 10.dp)
    ) {
        item {
            AnimatedVisibility(visible = state.errorMessage != null) {
                state.errorMessage?.let { msg ->
                    RioErrorBanner(message = msg, onDismiss = { viewModel.dismissDecideError() })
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
                        text = "Structured Rubric Scoring",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Evaluate proposals, PRs, or quick decisions using deterministic JSON rubric inference.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PRESETS) { preset ->
                            FilterChip(
                                selected = selectedPreset.name == preset.name,
                                onClick = {
                                    selectedPreset = preset
                                    criteriaInput = preset.criteriaCsv
                                },
                                label = { Text(preset.name) },
                                modifier = Modifier.testTag("decide_preset_${preset.name.lowercase().replace(" ", "_")}")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = criteriaInput,
                        onValueChange = { criteriaInput = it },
                        label = { Text("Criteria (comma-separated)") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("decide_criteria_input"),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = RioPanelElevated,
                            unfocusedContainerColor = RioPanel,
                            focusedBorderColor = RioCyan,
                            unfocusedBorderColor = RioBorder
                        )
                    )

                    OutlinedTextField(
                        value = subjectInput,
                        onValueChange = { subjectInput = it },
                        label = { Text("Proposal, idea, or decision to score") },
                        placeholder = { Text("e.g., Ship offline Room cache before v1 launch...") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("decide_subject_input"),
                        shape = RoundedCornerShape(14.dp),
                        minLines = 3,
                        maxLines = 6,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = RioPanelElevated,
                            unfocusedContainerColor = RioPanel,
                            focusedBorderColor = RioViolet,
                            unfocusedBorderColor = RioBorder
                        )
                    )

                    Button(
                        onClick = {
                            val criteriaList = criteriaInput.split(",")
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                            viewModel.runDecisionEvaluation(
                                rubricName = selectedPreset.name,
                                criteria = criteriaList,
                                subject = subjectInput
                            )
                        },
                        enabled = subjectInput.isNotBlank() && !state.isEvaluating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("decide_evaluate_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = RioViolet)
                    ) {
                        if (state.isEvaluating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Evaluating Rubric...")
                        } else {
                            Icon(Icons.Rounded.Gavel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Run Verdict Engine")
                        }
                    }
                }
            }
        }

        state.latestDecision?.let { decision ->
            item {
                DecisionResultCard(decision = decision)
            }
        }

        if (savedDecisions.isNotEmpty()) {
            item {
                Text(
                    text = "DECISION HISTORY (${savedDecisions.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(savedDecisions, key = { it.id }) { item ->
                RioGlassCard(
                    highlighted = state.latestDecision?.id == item.id,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.selectDecision(item) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        VerdictChip(verdict = item.verdict)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.subject,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.rubricName} · ${item.confidence}% confidence",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.deleteDecision(item.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete decision")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DecisionResultCard(decision: DecisionRecordItem) {
    val accentColor = verdictColor(decision.verdict)
    val animatedProgress by animateFloatAsState(
        targetValue = (decision.confidence.coerceIn(0, 100) / 100f),
        animationSpec = tween(durationMillis = 600),
        label = "confidence_bar"
    )

    RioGlassCard(highlighted = true, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                VerdictChip(verdict = decision.verdict)
                Text(
                    text = "CONFIDENCE ${decision.confidence}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
            }

            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = accentColor,
                trackColor = RioPanelElevated
            )

            Text(
                text = decision.rubricName,
                style = MaterialTheme.typography.labelMedium,
                color = RioCyan
            )
            Text(
                text = decision.rationale,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (decision.criteriaSummary.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(RioPanelElevated)
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "CRITERIA BREAKDOWN",
                            style = MaterialTheme.typography.labelSmall,
                            color = RioViolet
                        )
                        decision.criteriaSummary.forEach { criterionLine ->
                            Text(
                                text = "• $criterionLine",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerdictChip(verdict: DecisionVerdict) {
    val color = verdictColor(verdict)
    val icon = when (verdict) {
        DecisionVerdict.PASS -> Icons.Rounded.CheckCircle
        DecisionVerdict.REVIEW -> Icons.Rounded.WarningAmber
        DecisionVerdict.FAIL -> Icons.Rounded.ReportProblem
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = verdict.name,
                tint = color,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = verdict.name,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun verdictColor(verdict: DecisionVerdict): Color = when (verdict) {
    DecisionVerdict.PASS -> RioEmerald
    DecisionVerdict.REVIEW -> RioAmber
    DecisionVerdict.FAIL -> RioRose
}
