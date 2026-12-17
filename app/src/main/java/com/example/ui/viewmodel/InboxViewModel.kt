package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.InboxAiService
import com.example.data.model.AiEmailAnalysisResult
import com.example.data.model.DashboardStats
import com.example.data.model.DeliveryChannel
import com.example.data.model.DeterministicMetrics
import com.example.data.model.EmailCategory
import com.example.data.model.EmailPriority
import com.example.data.model.EmailRecord
import com.example.data.model.EmailSource
import com.example.data.model.ExtractedTaskSuggestion
import com.example.data.model.FollowUpRecord
import com.example.data.model.FollowUpStatus
import com.example.data.model.SentEmailLog
import com.example.data.model.TaskItem
import com.example.data.remote.GmailRepository
import com.example.data.repository.InboxRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class InboxSourceFilter(val label: String) {
    ALL("All"),
    DEMO("Demo"),
    GMAIL("Gmail")
}

data class ComposeDraftState(
    val toEmail: String = "",
    val subject: String = "",
    val body: String = "",
    val inReplyToEmail: EmailRecord? = null,
    val trackFollowUp: Boolean = true
)

class InboxViewModel(
    private val repository: InboxRepository,
    private val aiService: InboxAiService,
    private val gmailRepository: GmailRepository,
    private val currentUserId: String,
    private val currentUserEmail: String
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedPriority = MutableStateFlow<EmailPriority?>(null)
    val selectedPriority: StateFlow<EmailPriority?> = _selectedPriority.asStateFlow()

    private val _selectedCategory = MutableStateFlow<EmailCategory?>(null)
    val selectedCategory: StateFlow<EmailCategory?> = _selectedCategory.asStateFlow()

    private val _showArchived = MutableStateFlow(false)
    val showArchived: StateFlow<Boolean> = _showArchived.asStateFlow()

    private val _sourceFilter = MutableStateFlow(InboxSourceFilter.ALL)
    val sourceFilter: StateFlow<InboxSourceFilter> = _sourceFilter.asStateFlow()

    private val _selectedEmailId = MutableStateFlow<String?>(null)
    val selectedEmailId: StateFlow<String?> = _selectedEmailId.asStateFlow()

    private val _analyzingEmailId = MutableStateFlow<String?>(null)
    val analyzingEmailId: StateFlow<String?> = _analyzingEmailId.asStateFlow()

    private val _extractedTasksByEmail = MutableStateFlow<Map<String, List<ExtractedTaskSuggestion>>>(emptyMap())
    val extractedTasksByEmail: StateFlow<Map<String, List<ExtractedTaskSuggestion>>> = _extractedTasksByEmail.asStateFlow()

    private val _draftingFollowUpId = MutableStateFlow<String?>(null)
    val draftingFollowUpId: StateFlow<String?> = _draftingFollowUpId.asStateFlow()

    private val _isPolishingReply = MutableStateFlow(false)
    val isPolishingReply: StateFlow<Boolean> = _isPolishingReply.asStateFlow()

    private val _composeDraft = MutableStateFlow<ComposeDraftState?>(null)
    val composeDraft: StateFlow<ComposeDraftState?> = _composeDraft.asStateFlow()

    private val _gmailAccessToken = MutableStateFlow<String?>(null)
    val isGmailConnected: StateFlow<Boolean> = _gmailAccessToken
        .map { !it.isNullOrBlank() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), false)

    private val _isSyncingGmail = MutableStateFlow(false)
    val isSyncingGmail: StateFlow<Boolean> = _isSyncingGmail.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    val emailsState: StateFlow<UiState<List<EmailRecord>>> =
        repository.observeEmails(currentUserId).toUiStateFlow("Failed to observe emails")

    val tasksState: StateFlow<UiState<List<TaskItem>>> =
        repository.observeTasks(currentUserId).toUiStateFlow("Failed to observe tasks")

    val followUpsState: StateFlow<UiState<List<FollowUpRecord>>> =
        repository.observeFollowUps(currentUserId).toUiStateFlow("Failed to observe follow-ups")

    val sentLogsState: StateFlow<UiState<List<SentEmailLog>>> =
        repository.observeSentLogs(currentUserId).toUiStateFlow("Failed to observe sent emails")

    val dashboardStats: StateFlow<DashboardStats> = combine(
        emailsState,
        tasksState,
        followUpsState
    ) { emailsUi, tasksUi, followUpsUi ->
        val emails = (emailsUi as? UiState.Success)?.data.orEmpty()
        val tasks = (tasksUi as? UiState.Success)?.data.orEmpty()
        val followUps = (followUpsUi as? UiState.Success)?.data.orEmpty()
        DeterministicMetrics.computeDashboardStats(emails, tasks, followUps)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = DashboardStats()
    )

    val filteredEmails: StateFlow<List<EmailRecord>> = combine(
        emailsState,
        _searchQuery,
        _selectedPriority,
        _selectedCategory,
        _showArchived,
        _sourceFilter
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val emailsUi = values[0] as UiState<List<EmailRecord>>
        val query = (values[1] as String).trim().lowercase()
        val priority = values[2] as EmailPriority?
        val category = values[3] as EmailCategory?
        val archived = values[4] as Boolean
        val source = values[5] as InboxSourceFilter

        val list = (emailsUi as? UiState.Success)?.data.orEmpty()
        list.filter { email ->
            val matchesArchived = email.archived == archived
            val matchesPriority = priority == null || email.priorityEnum == priority
            val matchesCategory = category == null || email.categoryEnum == category
            val matchesSource = when (source) {
                InboxSourceFilter.ALL -> true
                InboxSourceFilter.DEMO -> email.sourceEnum == EmailSource.DEMO
                InboxSourceFilter.GMAIL -> email.sourceEnum == EmailSource.GMAIL
            }
            val matchesQuery = query.isEmpty() ||
                email.subject.lowercase().contains(query) ||
                email.senderName.lowercase().contains(query) ||
                email.senderEmail.lowercase().contains(query) ||
                email.body.lowercase().contains(query) ||
                (email.aiSummary?.lowercase()?.contains(query) == true)

            matchesArchived && matchesPriority && matchesCategory && matchesSource && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    init {
        viewModelScope.launch {
            repository.seedDemoDataIfEmpty(currentUserId, currentUserEmail)
                .onFailure { e ->
                    Log.w(TAG, "Demo seeding skipped or failed", e)
                }
        }
    }

    private fun <T> Flow<T>.toUiStateFlow(fallbackError: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, fallbackError, rootError)
                emit(UiState.Error(rootError.localizedMessage ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectPriorityFilter(priority: EmailPriority?) {
        _selectedPriority.value = if (_selectedPriority.value == priority) null else priority
    }

    fun selectCategoryFilter(category: EmailCategory?) {
        _selectedCategory.value = if (_selectedCategory.value == category) null else category
    }

    fun toggleShowArchived() {
        _showArchived.value = !_showArchived.value
    }

    fun setSourceFilter(filter: InboxSourceFilter) {
        _sourceFilter.value = filter
    }

    fun selectEmail(emailId: String?) {
        _selectedEmailId.value = emailId
        if (emailId != null) {
            val email = (emailsState.value as? UiState.Success)?.data?.firstOrNull { it.id == emailId }
            if (email != null && !email.read) {
                markEmailRead(email, true)
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearErrorBanner() {
        _errorBanner.value = null
    }

    fun markEmailRead(email: EmailRecord, read: Boolean) {
        viewModelScope.launch {
            repository.setEmailRead(currentUserId, email.id, read)
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to update read status." }
            val token = _gmailAccessToken.value
            val gmailId = email.gmailMessageId
            if (!token.isNullOrBlank() && !gmailId.isNullOrBlank()) {
                gmailRepository.setGmailReadStatus(token, gmailId, read)
            }
        }
    }

    fun toggleEmailStarred(email: EmailRecord) {
        viewModelScope.launch {
            repository.setEmailStarred(currentUserId, email.id, !email.starred)
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to update star status." }
        }
    }

    fun archiveEmailConfirmed(email: EmailRecord, archive: Boolean) {
        viewModelScope.launch {
            if (archive && email.sourceEnum == EmailSource.GMAIL && !email.gmailMessageId.isNullOrBlank()) {
                val token = _gmailAccessToken.value
                if (!token.isNullOrBlank()) {
                    gmailRepository.archiveGmailMessageConfirmed(token, email.gmailMessageId)
                        .onFailure { e ->
                            _errorBanner.value = e.localizedMessage ?: "Failed to archive message in Gmail."
                        }
                }
            }
            repository.setEmailArchived(currentUserId, email.id, archive)
                .onSuccess {
                    _statusMessage.value = if (archive) "Email archived." else "Email moved back to Inbox."
                    if (archive && _selectedEmailId.value == email.id) {
                        _selectedEmailId.value = null
                    }
                }
                .onFailure {
                    _errorBanner.value = it.localizedMessage ?: "Failed to update archive status."
                }
        }
    }

    fun deleteEmailConfirmed(email: EmailRecord) {
        viewModelScope.launch {
            repository.deleteEmail(currentUserId, email.id)
                .onSuccess {
                    _statusMessage.value = "Email removed from InboxIQ."
                    if (_selectedEmailId.value == email.id) {
                        _selectedEmailId.value = null
                    }
                }
                .onFailure {
                    _errorBanner.value = it.localizedMessage ?: "Failed to delete email."
                }
        }
    }

    fun analyzeEmailWithAi(email: EmailRecord) {
        if (_analyzingEmailId.value != null) return
        viewModelScope.launch {
            _analyzingEmailId.value = email.id
            _errorBanner.value = null
            try {
                val analysis: AiEmailAnalysisResult = aiService.analyzeEmail(email)
                repository.updateEmailAiAnalysis(
                    userId = currentUserId,
                    emailId = email.id,
                    priority = analysis.priority,
                    category = analysis.category,
                    aiSummary = analysis.summary,
                    aiConfidence = analysis.confidence,
                    suggestedReplies = analysis.suggestedReplies,
                    awaitingReply = analysis.needsFollowUp
                ).onFailure { e ->
                    _errorBanner.value = e.localizedMessage ?: "Failed to save AI analysis."
                }

                if (analysis.extractedTasks.isNotEmpty()) {
                    _extractedTasksByEmail.value = _extractedTasksByEmail.value + (email.id to analysis.extractedTasks)
                }
                _statusMessage.value = "Gemini analyzed thread (${analysis.priority.label} • ${analysis.extractedTasks.size} tasks found)."
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini analysis timed out", e)
                _errorBanner.value = "Gemini analysis timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini analysis failed", e)
                _errorBanner.value = e.localizedMessage ?: "Gemini analysis failed."
            } finally {
                _analyzingEmailId.value = null
            }
        }
    }

    fun saveExtractedTask(email: EmailRecord, suggestion: ExtractedTaskSuggestion) {
        viewModelScope.launch {
            val task = TaskItem(
                userId = currentUserId,
                emailId = email.id,
                emailSubject = email.subject,
                title = suggestion.title,
                details = suggestion.details,
                dueDateIso = suggestion.dueDateIso.takeIf { it.isNotBlank() },
                dueLabel = suggestion.dueLabel.takeIf { it.isNotBlank() },
                priority = suggestion.priority.name,
                completed = false,
                reminderEnabled = true
            )
            repository.addTask(currentUserId, task)
                .onSuccess {
                    _statusMessage.value = "Task added to Deadlines & Tasks."
                }
                .onFailure {
                    _errorBanner.value = it.localizedMessage ?: "Failed to save task."
                }
        }
    }

    fun addManualTask(
        title: String,
        details: String,
        dueDateIso: String,
        dueLabel: String,
        priority: EmailPriority
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) {
            _errorBanner.value = "Task title cannot be empty."
            return
        }
        viewModelScope.launch {
            val task = TaskItem(
                userId = currentUserId,
                title = cleanTitle,
                details = details.trim().takeIf { it.isNotBlank() },
                dueDateIso = dueDateIso.trim().takeIf { it.isNotBlank() },
                dueLabel = dueLabel.trim().takeIf { it.isNotBlank() },
                priority = priority.name,
                completed = false,
                reminderEnabled = true
            )
            repository.addTask(currentUserId, task)
                .onSuccess { _statusMessage.value = "Task saved." }
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to save task." }
        }
    }

    fun toggleTaskCompleted(task: TaskItem) {
        viewModelScope.launch {
            repository.toggleTaskCompleted(currentUserId, task.id, !task.completed)
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to update task." }
        }
    }

    fun toggleTaskReminder(task: TaskItem) {
        viewModelScope.launch {
            repository.toggleTaskReminder(currentUserId, task.id, !task.reminderEnabled)
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to update reminder." }
        }
    }

    fun deleteTask(task: TaskItem) {
        viewModelScope.launch {
            repository.deleteTask(currentUserId, task.id)
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to delete task." }
        }
    }

    fun createFollowUpFromEmail(email: EmailRecord, followUpDateIso: String = "2026-12-20") {
        viewModelScope.launch {
            val record = FollowUpRecord(
                userId = currentUserId,
                emailId = email.id,
                contactName = email.senderName,
                contactEmail = email.senderEmail,
                subject = email.subject,
                status = FollowUpStatus.WAITING.name,
                daysWaiting = 0L,
                followUpDateIso = followUpDateIso,
                notes = email.aiSummary ?: email.snippet,
                draftNudge = email.suggestedReplies.firstOrNull()
            )
            repository.addFollowUp(currentUserId, record)
                .onSuccess { _statusMessage.value = "Added to Follow-Up Tracker." }
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to track follow-up." }
        }
    }

    fun generateFollowUpNudgeWithAi(followUp: FollowUpRecord) {
        if (_draftingFollowUpId.value != null) return
        viewModelScope.launch {
            _draftingFollowUpId.value = followUp.id
            _errorBanner.value = null
            try {
                val draft = aiService.draftFollowUpNudge(followUp)
                repository.updateFollowUpDraftNudge(currentUserId, followUp.id, draft)
                    .onSuccess { _statusMessage.value = "Gemini drafted follow-up nudge." }
                    .onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to save draft." }
            } catch (e: TimeoutCancellationException) {
                _errorBanner.value = "Follow-up drafting timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Follow-up draft failed", e)
                _errorBanner.value = e.localizedMessage ?: "Failed to draft follow-up nudge."
            } finally {
                _draftingFollowUpId.value = null
            }
        }
    }

    fun resolveFollowUp(followUp: FollowUpRecord) {
        viewModelScope.launch {
            repository.updateFollowUpStatus(currentUserId, followUp.id, FollowUpStatus.RESOLVED)
                .onSuccess { _statusMessage.value = "Follow-up marked resolved." }
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to resolve follow-up." }
        }
    }

    fun openComposeDraft(
        toEmail: String = "",
        subject: String = "",
        body: String = "",
        inReplyToEmail: EmailRecord? = null
    ) {
        _composeDraft.value = ComposeDraftState(
            toEmail = toEmail,
            subject = subject,
            body = body,
            inReplyToEmail = inReplyToEmail,
            trackFollowUp = true
        )
    }

    fun updateComposeDraft(update: (ComposeDraftState) -> ComposeDraftState) {
        _composeDraft.value = _composeDraft.value?.let(update)
    }

    fun closeComposeDraft() {
        _composeDraft.value = null
    }

    fun polishComposeDraftWithAi() {
        val current = _composeDraft.value ?: return
        if (_isPolishingReply.value) return
        viewModelScope.launch {
            _isPolishingReply.value = true
            _errorBanner.value = null
            try {
                val referenceEmail = current.inReplyToEmail ?: EmailRecord(
                    senderName = current.toEmail.substringBefore("@").ifBlank { "Recipient" },
                    senderEmail = current.toEmail.ifBlank { "recipient@example.com" },
                    subject = current.subject.ifBlank { "Follow-up" },
                    snippet = current.body
                )
                val polished = aiService.polishReplyDraft(referenceEmail, current.body)
                _composeDraft.value = _composeDraft.value?.copy(body = polished)
                _statusMessage.value = "Draft polished by Gemini. Review before confirming send."
            } catch (e: TimeoutCancellationException) {
                _errorBanner.value = "Draft polish timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Draft polish failed", e)
                _errorBanner.value = e.localizedMessage ?: "Failed to polish draft."
            } finally {
                _isPolishingReply.value = false
            }
        }
    }

    fun sendConfirmedEmail(draft: ComposeDraftState, useGmailChannel: Boolean) {
        val cleanTo = draft.toEmail.trim()
        val cleanSubject = draft.subject.trim().ifBlank { "(No Subject)" }
        val cleanBody = draft.body.trim()
        if (cleanTo.isBlank() || cleanBody.isBlank()) {
            _errorBanner.value = "Recipient email and message body are required."
            return
        }

        viewModelScope.launch {
            var channel = DeliveryChannel.INBOXIQ_DEMO
            val token = _gmailAccessToken.value
            if (useGmailChannel && !token.isNullOrBlank()) {
                val sendRes = gmailRepository.sendConfirmedEmail(
                    accessToken = token,
                    toEmail = cleanTo,
                    subject = cleanSubject,
                    body = cleanBody,
                    threadId = draft.inReplyToEmail?.threadId?.takeIf {
                        draft.inReplyToEmail.sourceEnum == EmailSource.GMAIL
                    }
                )
                if (sendRes.isSuccess) {
                    channel = DeliveryChannel.GMAIL_API
                } else {
                    _errorBanner.value = sendRes.exceptionOrNull()?.localizedMessage
                        ?: "Gmail send failed; verify Gmail send permission."
                    return@launch
                }
            }

            repository.logSentEmail(
                userId = currentUserId,
                toEmail = cleanTo,
                subject = cleanSubject,
                body = cleanBody,
                inReplyToEmailId = draft.inReplyToEmail?.id,
                channel = channel
            ).onSuccess {
                if (draft.trackFollowUp) {
                    repository.addFollowUp(
                        currentUserId,
                        FollowUpRecord(
                            userId = currentUserId,
                            emailId = draft.inReplyToEmail?.id ?: "outbound_${System.currentTimeMillis()}",
                            contactName = cleanTo.substringBefore("@"),
                            contactEmail = cleanTo,
                            subject = cleanSubject,
                            status = FollowUpStatus.WAITING.name,
                            daysWaiting = 0L,
                            followUpDateIso = "2026-12-20",
                            notes = "Sent via ${if (channel == DeliveryChannel.GMAIL_API) "Gmail" else "InboxIQ"}; awaiting reply."
                        )
                    )
                }
                _composeDraft.value = null
                _statusMessage.value = if (channel == DeliveryChannel.GMAIL_API) {
                    "Email sent via Gmail API."
                } else {
                    "Email sent & logged in InboxIQ."
                }
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Failed to log sent email."
            }
        }
    }

    fun onGmailTokenGranted(token: String) {
        _gmailAccessToken.value = token
        syncGmailInbox()
    }

    fun disconnectGmail() {
        _gmailAccessToken.value = null
        _statusMessage.value = "Gmail disconnected (token cleared from memory)."
    }

    fun syncGmailInbox() {
        val token = _gmailAccessToken.value ?: return
        if (_isSyncingGmail.value) return
        viewModelScope.launch {
            _isSyncingGmail.value = true
            _errorBanner.value = null
            gmailRepository.fetchRecentInboxEmails(
                accessToken = token,
                userId = currentUserId,
                userEmail = currentUserEmail,
                maxResults = 10
            ).onSuccess { fetched ->
                repository.upsertGmailEmails(currentUserId, fetched)
                    .onSuccess { count ->
                        _statusMessage.value = if (count > 0) {
                            "Synced $count new Gmail message(s)."
                        } else {
                            "Gmail inbox is up to date (${fetched.size} checked)."
                        }
                    }
                    .onFailure {
                        _errorBanner.value = it.localizedMessage ?: "Failed to save synced Gmail emails."
                    }
            }.onFailure { e ->
                _errorBanner.value = e.localizedMessage ?: "Failed to sync Gmail inbox."
            }
            _isSyncingGmail.value = false
        }
    }

    private companion object {
        const val TAG = "InboxVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
