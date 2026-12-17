package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.ScheduleSend
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.EmailRecord
import com.example.data.model.ExtractedTaskSuggestion
import com.example.ui.components.CategoryPill
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.PriorityBadge

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmailDetailScreen(
    email: EmailRecord,
    isAnalyzing: Boolean,
    extractedTasks: List<ExtractedTaskSuggestion>,
    showBackNavigation: Boolean,
    onBack: () -> Unit,
    onAnalyzeWithAi: () -> Unit,
    onSaveExtractedTask: (ExtractedTaskSuggestion) -> Unit,
    onReplyWithSuggestion: (String) -> Unit,
    onMarkUnread: () -> Unit,
    onTrackFollowUp: () -> Unit,
    onConfirmArchive: (Boolean) -> Unit,
    onConfirmDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (showBackNavigation) {
        BackHandler(onBack = onBack)
    }

    var showThreadHistory by remember(email.id) { mutableStateOf(false) }
    var showArchiveConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showBackNavigation) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Inbox"
                        )
                    }
                } else {
                    Spacer(Modifier.width(4.dp))
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onMarkUnread) {
                        Icon(
                            imageVector = Icons.Rounded.MarkEmailUnread,
                            contentDescription = "Mark as unread"
                        )
                    }
                    IconButton(onClick = onTrackFollowUp) {
                        Icon(
                            imageVector = Icons.Rounded.ScheduleSend,
                            contentDescription = "Track in Follow-Ups"
                        )
                    }
                    IconButton(
                        onClick = { showArchiveConfirm = true },
                        modifier = Modifier.testTag("detail_archive_button")
                    ) {
                        Icon(
                            imageVector = if (email.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                            contentDescription = if (email.archived) "Restore email" else "Archive email"
                        )
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("detail_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete email",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PriorityBadge(email.priorityEnum)
                    CategoryPill(email.categoryEnum)
                    if (email.aiConfidence != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.extraSmall
                        ) {
                            Text(
                                text = "${email.aiConfidence}% AI confidence",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Text(
                    text = email.subject,
                    style = MaterialTheme.typography.headlineMedium
                )

                Text(
                    text = "From: ${email.senderName} <${email.senderEmail}>",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Gemini AI Summary & Triage Card
        item {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "Gemini Thread Intelligence",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        OutlinedButton(
                            onClick = onAnalyzeWithAi,
                            enabled = !isAnalyzing,
                            modifier = Modifier.testTag("analyze_email_ai_button")
                        ) {
                            if (isAnalyzing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Analyzing...")
                            } else {
                                Text(if (email.aiSummary.isNullOrBlank()) "Analyze & Summarize" else "Refresh AI")
                            }
                        }
                    }

                    Text(
                        text = email.aiSummary ?: "Tap 'Analyze & Summarize' to classify priority, summarize this conversation, extract tasks/deadlines, and generate smart replies.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Extracted Tasks from Gemini
        if (extractedTasks.isNotEmpty()) {
            item {
                OutlinedCard(
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Extracted Action Items & Deadlines",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        extractedTasks.forEachIndexed { idx, task ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = task.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (task.dueLabel.isNotBlank() || task.dueDateIso.isNotBlank()) {
                                        Text(
                                            text = "Due: ${task.dueLabel.ifBlank { task.dueDateIso }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { onSaveExtractedTask(task) },
                                    modifier = Modifier.testTag("save_extracted_task_$idx")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AddTask,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save")
                                }
                            }
                            if (idx < extractedTasks.lastIndex) {
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }

        // Email Body & Thread History
        item {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = email.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (email.threadMessages.isNotEmpty()) {
                        HorizontalDivider()
                        TextButton(
                            onClick = { showThreadHistory = !showThreadHistory }
                        ) {
                            Icon(
                                imageVector = if (showThreadHistory) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (showThreadHistory) {
                                    "Hide ${email.threadMessages.size} earlier message(s)"
                                } else {
                                    "Show ${email.threadMessages.size} earlier message(s)"
                                }
                            )
                        }
                        if (showThreadHistory) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                email.threadMessages.forEach { msg ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = msg,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Smart Reply Suggestions + Reply Button
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (email.suggestedReplies.isNotEmpty()) {
                    Text(
                        text = "Smart Reply Suggestions (tap to draft & review)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        email.suggestedReplies.forEachIndexed { idx, suggestion ->
                            AssistChip(
                                onClick = { onReplyWithSuggestion(suggestion) },
                                label = { Text(suggestion, maxLines = 2) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("smart_reply_chip_$idx")
                            )
                        }
                    }
                }

                Button(
                    onClick = { onReplyWithSuggestion("") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("detail_reply_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Draft Reply (Review Before Send)")
                }
            }
        }
    }

    if (showArchiveConfirm) {
        val archiving = !email.archived
        ConfirmActionDialog(
            title = if (archiving) "Archive Email?" else "Restore to Inbox?",
            message = if (archiving) {
                "Archive \"${email.subject}\"? You can still find it under Archived."
            } else {
                "Restore \"${email.subject}\" to your active inbox?"
            },
            confirmLabel = if (archiving) "Archive" else "Restore",
            onConfirm = {
                showArchiveConfirm = false
                onConfirmArchive(archiving)
            },
            onDismiss = { showArchiveConfirm = false }
        )
    }

    if (showDeleteConfirm) {
        ConfirmActionDialog(
            title = "Delete Email?",
            message = "Permanently remove \"${email.subject}\" from InboxIQ? This requires your confirmation.",
            confirmLabel = "Delete",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                onConfirmDelete()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}
