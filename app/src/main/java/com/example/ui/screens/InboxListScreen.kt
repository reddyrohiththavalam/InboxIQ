package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.EmailCategory
import com.example.data.model.EmailPriority
import com.example.data.model.EmailRecord
import com.example.data.model.EmailSource
import com.example.ui.components.CategoryPill
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.PriorityBadge
import com.example.ui.components.priorityColor
import com.example.ui.viewmodel.InboxSourceFilter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InboxListScreen(
    emails: List<EmailRecord>,
    selectedEmailId: String?,
    searchQuery: String,
    selectedPriority: EmailPriority?,
    selectedCategory: EmailCategory?,
    showArchived: Boolean,
    sourceFilter: InboxSourceFilter,
    onSearchChange: (String) -> Unit,
    onSelectPriority: (EmailPriority?) -> Unit,
    onSelectCategory: (EmailCategory?) -> Unit,
    onToggleArchived: () -> Unit,
    onSelectSource: (InboxSourceFilter) -> Unit,
    onSelectEmail: (EmailRecord) -> Unit,
    onToggleStar: (EmailRecord) -> Unit,
    onConfirmArchive: (EmailRecord, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingArchiveEmail by remember { mutableStateOf<EmailRecord?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search sender, subject, or AI summary...") },
                leadingIcon = {
                    Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(imageVector = Icons.Rounded.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inbox_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = showArchived,
                    onClick = onToggleArchived,
                    label = { Text(if (showArchived) "Archived" else "Active Inbox") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (showArchived) Icons.Rounded.Archive else Icons.Rounded.Inbox,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("filter_archived_chip")
                )

                EmailPriority.entries.forEach { priority ->
                    FilterChip(
                        selected = selectedPriority == priority,
                        onClick = { onSelectPriority(priority) },
                        label = { Text(priority.label) },
                        modifier = Modifier.testTag("filter_priority_${priority.name.lowercase()}")
                    )
                }

                EmailCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { onSelectCategory(category) },
                        label = { Text(category.label) },
                        modifier = Modifier.testTag("filter_category_${category.name.lowercase()}")
                    )
                }

                InboxSourceFilter.entries.forEach { source ->
                    FilterChip(
                        selected = sourceFilter == source,
                        onClick = { onSelectSource(source) },
                        label = { Text("Source: ${source.label}") }
                    )
                }
            }
        }

        if (emails.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Inbox,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (showArchived) "No archived emails" else "No matching emails",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Try adjusting your search or priority filters, or sync your Gmail inbox.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(emails, key = { it.id }) { email ->
                    val isSelected = email.id == selectedEmailId
                    EmailListCard(
                        email = email,
                        isSelected = isSelected,
                        onClick = { onSelectEmail(email) },
                        onToggleStar = { onToggleStar(email) },
                        onRequestArchive = { pendingArchiveEmail = email }
                    )
                }
            }
        }
    }

    pendingArchiveEmail?.let { target ->
        val archiving = !target.archived
        ConfirmActionDialog(
            title = if (archiving) "Archive Email?" else "Restore to Inbox?",
            message = if (archiving) {
                "Archive \"${target.subject}\" from ${target.senderName}? InboxIQ never archives without your confirmation."
            } else {
                "Move \"${target.subject}\" back to your active inbox?"
            },
            confirmLabel = if (archiving) "Archive" else "Restore",
            onConfirm = {
                pendingArchiveEmail = null
                onConfirmArchive(target, archiving)
            },
            onDismiss = { pendingArchiveEmail = null }
        )
    }
}

@Composable
private fun EmailListCard(
    email: EmailRecord,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleStar: () -> Unit,
    onRequestArchive: () -> Unit
) {
    val accent = priorityColor(email.priorityEnum)
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("email_card_${email.id}")
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(124.dp)
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (!email.read) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                            )
                        }
                        Text(
                            text = email.senderName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (!email.read) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (email.sourceEnum == EmailSource.GMAIL) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.extraSmall
                            ) {
                                Text(
                                    text = "GMAIL",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = formatEmailTime(email.receivedAtMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = email.subject,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (!email.read) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = email.aiSummary ?: email.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PriorityBadge(email.priorityEnum)
                        CategoryPill(email.categoryEnum)
                        if (!email.aiSummary.isNullOrBlank()) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "AI summary available",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onToggleStar) {
                            Icon(
                                imageVector = if (email.starred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = if (email.starred) "Remove star" else "Star email",
                                tint = if (email.starred) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(onClick = onRequestArchive) {
                            Icon(
                                imageVector = if (email.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                contentDescription = if (email.archived) "Restore email" else "Archive email",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatEmailTime(millis: Long): String {
    if (millis <= 0L) return ""
    val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
    return fmt.format(Date(millis))
}
