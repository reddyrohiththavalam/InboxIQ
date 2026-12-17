package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class EmailPriority(val label: String) {
    URGENT("Urgent"),
    IMPORTANT("Important"),
    NORMAL("Normal"),
    LOW("Low");

    companion object {
        fun fromString(raw: String?): EmailPriority =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NORMAL
    }
}

enum class EmailCategory(val label: String) {
    WORK("Work"),
    FINANCE("Finance"),
    CLIENT("Client"),
    FOLLOW_UP("Follow-up"),
    NEWSLETTER("Newsletter");

    companion object {
        fun fromString(raw: String?): EmailCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WORK
    }
}

enum class EmailSource {
    DEMO,
    GMAIL;

    companion object {
        fun fromString(raw: String?): EmailSource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DEMO
    }
}

enum class FollowUpStatus(val label: String) {
    WAITING("Waiting"),
    OVERDUE("Overdue"),
    RESOLVED("Resolved");

    companion object {
        fun fromString(raw: String?): FollowUpStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WAITING
    }
}

enum class DeliveryChannel {
    GMAIL_API,
    INBOXIQ_DEMO;

    companion object {
        fun fromString(raw: String?): DeliveryChannel =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: INBOXIQ_DEMO
    }
}

@Keep
@IgnoreExtraProperties
data class EmailRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val source: String = EmailSource.DEMO.name,
    val gmailMessageId: String? = null,
    val threadId: String = "",
    val senderName: String = "",
    val senderEmail: String = "",
    val recipientEmail: String = "",
    val subject: String = "",
    val snippet: String = "",
    val body: String = "",
    val threadMessages: List<String> = emptyList(),
    val priority: String = EmailPriority.NORMAL.name,
    val category: String = EmailCategory.WORK.name,
    val read: Boolean = false,
    val archived: Boolean = false,
    val starred: Boolean = false,
    val awaitingReply: Boolean = false,
    val aiSummary: String? = null,
    val aiConfidence: Long? = null,
    val suggestedReplies: List<String> = emptyList(),
    val receivedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val priorityEnum: EmailPriority get() = EmailPriority.fromString(priority)
    val categoryEnum: EmailCategory get() = EmailCategory.fromString(category)
    val sourceEnum: EmailSource get() = EmailSource.fromString(source)
}

@Keep
@IgnoreExtraProperties
data class TaskItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val emailId: String? = null,
    val emailSubject: String? = null,
    val title: String = "",
    val details: String? = null,
    val dueDateIso: String? = null,
    val dueLabel: String? = null,
    val priority: String = EmailPriority.NORMAL.name,
    val completed: Boolean = false,
    val reminderEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val priorityEnum: EmailPriority get() = EmailPriority.fromString(priority)
}

@Keep
@IgnoreExtraProperties
data class FollowUpRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val emailId: String = "",
    val contactName: String = "",
    val contactEmail: String = "",
    val subject: String = "",
    val status: String = FollowUpStatus.WAITING.name,
    val daysWaiting: Long = 0L,
    val followUpDateIso: String = "",
    val notes: String? = null,
    val draftNudge: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val statusEnum: FollowUpStatus get() = FollowUpStatus.fromString(status)
}

@Keep
@IgnoreExtraProperties
data class SentEmailLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val toEmail: String = "",
    val subject: String = "",
    val body: String = "",
    val inReplyToEmailId: String? = null,
    val deliveryChannel: String = DeliveryChannel.INBOXIQ_DEMO.name,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class DashboardStats(
    val totalActiveEmails: Int = 0,
    val unreadEmails: Int = 0,
    val urgentEmails: Int = 0,
    val importantEmails: Int = 0,
    val archivedEmails: Int = 0,
    val openTasks: Int = 0,
    val upcomingDeadlines: Int = 0,
    val pendingFollowUps: Int = 0,
    val overdueFollowUps: Int = 0
)

data class ExtractedTaskSuggestion(
    val title: String,
    val details: String,
    val dueDateIso: String,
    val dueLabel: String,
    val priority: EmailPriority
)

data class AiEmailAnalysisResult(
    val priority: EmailPriority,
    val category: EmailCategory,
    val confidence: Int,
    val summary: String,
    val suggestedReplies: List<String>,
    val extractedTasks: List<ExtractedTaskSuggestion>,
    val needsFollowUp: Boolean,
    val followUpReason: String?
)

object DeterministicMetrics {
    fun computeDashboardStats(
        emails: List<EmailRecord>,
        tasks: List<TaskItem>,
        followUps: List<FollowUpRecord>
    ): DashboardStats {
        val activeEmails = emails.filter { !it.archived }
        val unread = activeEmails.count { !it.read }
        val urgent = activeEmails.count { it.priorityEnum == EmailPriority.URGENT }
        val important = activeEmails.count { it.priorityEnum == EmailPriority.IMPORTANT }
        val archived = emails.count { it.archived }
        val openTasks = tasks.count { !it.completed }
        val deadlines = tasks.count { !it.completed && !it.dueDateIso.isNullOrBlank() }
        val pendingFollowUps = followUps.count { it.statusEnum != FollowUpStatus.RESOLVED }
        val overdueFollowUps = followUps.count { it.statusEnum == FollowUpStatus.OVERDUE }
        return DashboardStats(
            totalActiveEmails = activeEmails.size,
            unreadEmails = unread,
            urgentEmails = urgent,
            importantEmails = important,
            archivedEmails = archived,
            openTasks = openTasks,
            upcomingDeadlines = deadlines,
            pendingFollowUps = pendingFollowUps,
            overdueFollowUps = overdueFollowUps
        )
    }
}
