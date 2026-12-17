package com.example.ui

import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.ScheduleSend
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.ScheduleSend
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.ai.InboxAiService
import com.example.data.model.EmailRecord
import com.example.data.remote.GmailRepository
import com.example.data.repository.InboxRepository
import com.example.ui.auth.GMAIL_MODIFY_SCOPE
import com.example.ui.auth.GMAIL_READONLY_SCOPE
import com.example.ui.auth.GMAIL_SEND_SCOPE
import com.example.ui.auth.requestGmailAuthorization
import com.example.ui.auth.signOut
import com.example.ui.components.ComposeEmailBottomSheet
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EmailDetailScreen
import com.example.ui.screens.FollowUpsScreen
import com.example.ui.screens.InboxListScreen
import com.example.ui.screens.TasksCalendarScreen
import com.example.ui.viewmodel.InboxViewModel
import com.example.ui.viewmodel.UiState
import com.google.android.gms.auth.api.identity.Identity
import com.google.firebase.firestore.FirebaseFirestore

enum class InboxTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD("Dashboard", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    INBOX("Inbox", Icons.Rounded.Inbox, Icons.Outlined.Inbox, "nav_inbox"),
    TASKS("Deadlines", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth, "nav_tasks"),
    FOLLOW_UPS("Follow-Ups", Icons.Rounded.ScheduleSend, Icons.Outlined.ScheduleSend, "nav_followups")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxIQApp(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: InboxViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                InboxViewModel(
                    repository = InboxRepository(db),
                    aiService = InboxAiService(),
                    gmailRepository = GmailRepository(),
                    currentUserId = currentUserId,
                    currentUserEmail = userEmail
                )
            }
        }
    )

    val emailsUi by viewModel.emailsState.collectAsStateWithLifecycle()
    val tasksUi by viewModel.tasksState.collectAsStateWithLifecycle()
    val followUpsUi by viewModel.followUpsState.collectAsStateWithLifecycle()
    val sentLogsUi by viewModel.sentLogsState.collectAsStateWithLifecycle()

    val stats by viewModel.dashboardStats.collectAsStateWithLifecycle()
    val filteredEmails by viewModel.filteredEmails.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedPriority by viewModel.selectedPriority.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val showArchived by viewModel.showArchived.collectAsStateWithLifecycle()
    val sourceFilter by viewModel.sourceFilter.collectAsStateWithLifecycle()
    val selectedEmailId by viewModel.selectedEmailId.collectAsStateWithLifecycle()
    val analyzingEmailId by viewModel.analyzingEmailId.collectAsStateWithLifecycle()
    val extractedTasksByEmail by viewModel.extractedTasksByEmail.collectAsStateWithLifecycle()
    val draftingFollowUpId by viewModel.draftingFollowUpId.collectAsStateWithLifecycle()
    val isPolishingReply by viewModel.isPolishingReply.collectAsStateWithLifecycle()
    val composeDraft by viewModel.composeDraft.collectAsStateWithLifecycle()
    val isGmailConnected by viewModel.isGmailConnected.collectAsStateWithLifecycle()
    val isSyncingGmail by viewModel.isSyncingGmail.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(InboxTab.DASHBOARD) }
    var showGmailDialog by remember { mutableStateOf(false) }
    var gmailAuthError by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val gmailAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        try {
            val authResult = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(activityResult.data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                gmailAuthError = null
                showGmailDialog = false
                viewModel.onGmailTokenGranted(token)
            } else {
                gmailAuthError = "No access token was returned by Google."
            }
        } catch (e: Exception) {
            Log.w("GmailOAuth", "Authorization intent failed or cancelled", e)
            gmailAuthError = e.localizedMessage ?: "Gmail authorization was cancelled."
        }
    }

    val startGmailOAuth: (Boolean) -> Unit = { includeWriteScopes ->
        gmailAuthError = null
        val scopes = if (includeWriteScopes) {
            listOf(GMAIL_READONLY_SCOPE, GMAIL_SEND_SCOPE, GMAIL_MODIFY_SCOPE)
        } else {
            listOf(GMAIL_READONLY_SCOPE)
        }
        requestGmailAuthorization(
            context = context,
            scopes = scopes,
            launcher = gmailAuthLauncher,
            onTokenGranted = { token ->
                showGmailDialog = false
                viewModel.onGmailTokenGranted(token)
            },
            onError = { err ->
                gmailAuthError = err
            }
        )
    }

    val allEmails = (emailsUi as? UiState.Success)?.data.orEmpty()
    val allTasks = (tasksUi as? UiState.Success)?.data.orEmpty()
    val allFollowUps = (followUpsUi as? UiState.Success)?.data.orEmpty()
    val allSentLogs = (sentLogsUi as? UiState.Success)?.data.orEmpty()

    val selectedEmail: EmailRecord? = remember(allEmails, selectedEmailId) {
        selectedEmailId?.let { id -> allEmails.firstOrNull { it.id == id } }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp
        val useSplitDetail = maxWidth >= 840.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = MaterialTheme.shapes.extraSmall
                            ) {
                                Text(
                                    text = currentTab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showGmailDialog = true },
                            modifier = Modifier.testTag("topbar_gmail_button")
                        ) {
                            Icon(
                                imageVector = if (isGmailConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                                contentDescription = if (isGmailConnected) "Gmail connected" else "Connect Gmail",
                                tint = if (isGmailConnected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.disconnectGmail()
                                signOut(credentialManager, scope)
                            },
                            modifier = Modifier.testTag("topbar_sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "Sign out"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!useNavigationRail && (currentTab != InboxTab.INBOX || selectedEmail == null)) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        InboxTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            val badgeCount = when (tab) {
                                InboxTab.INBOX -> stats.unreadEmails
                                InboxTab.TASKS -> stats.openTasks
                                InboxTab.FOLLOW_UPS -> stats.pendingFollowUps
                                InboxTab.DASHBOARD -> 0
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    currentTab = tab
                                    if (tab != InboxTab.INBOX) viewModel.selectEmail(null)
                                },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (badgeCount > 0) {
                                                Badge { Text(badgeCount.toString()) }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (currentTab != InboxTab.TASKS) {
                    FloatingActionButton(
                        onClick = { viewModel.openComposeDraft() },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("compose_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Compose email"
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Spacer(Modifier.size(12.dp))
                        InboxTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            val badgeCount = when (tab) {
                                InboxTab.INBOX -> stats.unreadEmails
                                InboxTab.TASKS -> stats.openTasks
                                InboxTab.FOLLOW_UPS -> stats.pendingFollowUps
                                InboxTab.DASHBOARD -> 0
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    currentTab = tab
                                    if (tab != InboxTab.INBOX) viewModel.selectEmail(null)
                                },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (badgeCount > 0) {
                                                Badge { Text(badgeCount.toString()) }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                    VerticalDivider()
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    // Surface active Firestore or AI errors transparently
                    val streamError = (emailsUi as? UiState.Error)?.message
                        ?: (tasksUi as? UiState.Error)?.message
                        ?: (followUpsUi as? UiState.Error)?.message
                        ?: errorBanner

                    if (!streamError.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = streamError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                if (errorBanner != null) {
                                    TextButton(onClick = { viewModel.clearErrorBanner() }) {
                                        Text("Dismiss")
                                    }
                                }
                            }
                        }
                    }

                    if (emailsUi is UiState.Loading && allEmails.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Loading InboxIQ workspace...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            when (currentTab) {
                                InboxTab.DASHBOARD -> {
                                    DashboardScreen(
                                        userName = userDisplayName,
                                        stats = stats,
                                        emails = allEmails,
                                        tasks = allTasks,
                                        followUps = allFollowUps,
                                        isGmailConnected = isGmailConnected,
                                        isSyncingGmail = isSyncingGmail,
                                        onConnectGmail = { showGmailDialog = true },
                                        onSyncGmail = { viewModel.syncGmailInbox() },
                                        onOpenEmail = { email ->
                                            viewModel.selectEmail(email.id)
                                            currentTab = InboxTab.INBOX
                                        },
                                        onNavigateInbox = { priority ->
                                            if (priority != null) {
                                                viewModel.selectPriorityFilter(priority)
                                            }
                                            currentTab = InboxTab.INBOX
                                        },
                                        onNavigateTasks = { currentTab = InboxTab.TASKS },
                                        onNavigateFollowUps = { currentTab = InboxTab.FOLLOW_UPS },
                                        modifier = Modifier.widthIn(max = 900.dp)
                                    )
                                }

                                InboxTab.INBOX -> {
                                    if (useSplitDetail) {
                                        Row(modifier = Modifier.fillMaxSize()) {
                                            InboxListScreen(
                                                emails = filteredEmails,
                                                selectedEmailId = selectedEmailId,
                                                searchQuery = searchQuery,
                                                selectedPriority = selectedPriority,
                                                selectedCategory = selectedCategory,
                                                showArchived = showArchived,
                                                sourceFilter = sourceFilter,
                                                onSearchChange = viewModel::updateSearchQuery,
                                                onSelectPriority = viewModel::selectPriorityFilter,
                                                onSelectCategory = viewModel::selectCategoryFilter,
                                                onToggleArchived = viewModel::toggleShowArchived,
                                                onSelectSource = viewModel::setSourceFilter,
                                                onSelectEmail = { viewModel.selectEmail(it.id) },
                                                onToggleStar = viewModel::toggleEmailStarred,
                                                onConfirmArchive = viewModel::archiveEmailConfirmed,
                                                modifier = Modifier.weight(0.45f)
                                            )
                                            VerticalDivider()
                                            Box(modifier = Modifier.weight(0.55f)) {
                                                val detailEmail = selectedEmail ?: filteredEmails.firstOrNull()
                                                if (detailEmail != null) {
                                                    EmailDetailScreen(
                                                        email = detailEmail,
                                                        isAnalyzing = analyzingEmailId == detailEmail.id,
                                                        extractedTasks = extractedTasksByEmail[detailEmail.id].orEmpty(),
                                                        showBackNavigation = false,
                                                        onBack = { viewModel.selectEmail(null) },
                                                        onAnalyzeWithAi = { viewModel.analyzeEmailWithAi(detailEmail) },
                                                        onSaveExtractedTask = { viewModel.saveExtractedTask(detailEmail, it) },
                                                        onReplyWithSuggestion = { suggestion ->
                                                            viewModel.openComposeDraft(
                                                                toEmail = detailEmail.senderEmail,
                                                                subject = if (detailEmail.subject.startsWith("Re:", ignoreCase = true)) {
                                                                    detailEmail.subject
                                                                } else {
                                                                    "Re: ${detailEmail.subject}"
                                                                },
                                                                body = suggestion,
                                                                inReplyToEmail = detailEmail
                                                            )
                                                        },
                                                        onMarkUnread = { viewModel.markEmailRead(detailEmail, false) },
                                                        onTrackFollowUp = { viewModel.createFollowUpFromEmail(detailEmail) },
                                                        onConfirmArchive = { archive -> viewModel.archiveEmailConfirmed(detailEmail, archive) },
                                                        onConfirmDelete = { viewModel.deleteEmailConfirmed(detailEmail) }
                                                    )
                                                } else {
                                                    Box(
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = "Select an email to view thread details & AI insights.",
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else if (selectedEmail != null) {
                                        EmailDetailScreen(
                                            email = selectedEmail,
                                            isAnalyzing = analyzingEmailId == selectedEmail.id,
                                            extractedTasks = extractedTasksByEmail[selectedEmail.id].orEmpty(),
                                            showBackNavigation = true,
                                            onBack = { viewModel.selectEmail(null) },
                                            onAnalyzeWithAi = { viewModel.analyzeEmailWithAi(selectedEmail) },
                                            onSaveExtractedTask = { viewModel.saveExtractedTask(selectedEmail, it) },
                                            onReplyWithSuggestion = { suggestion ->
                                                viewModel.openComposeDraft(
                                                    toEmail = selectedEmail.senderEmail,
                                                    subject = if (selectedEmail.subject.startsWith("Re:", ignoreCase = true)) {
                                                        selectedEmail.subject
                                                    } else {
                                                        "Re: ${selectedEmail.subject}"
                                                    },
                                                    body = suggestion,
                                                    inReplyToEmail = selectedEmail
                                                )
                                            },
                                            onMarkUnread = { viewModel.markEmailRead(selectedEmail, false) },
                                            onTrackFollowUp = { viewModel.createFollowUpFromEmail(selectedEmail) },
                                            onConfirmArchive = { archive -> viewModel.archiveEmailConfirmed(selectedEmail, archive) },
                                            onConfirmDelete = { viewModel.deleteEmailConfirmed(selectedEmail) }
                                        )
                                    } else {
                                        InboxListScreen(
                                            emails = filteredEmails,
                                            selectedEmailId = selectedEmailId,
                                            searchQuery = searchQuery,
                                            selectedPriority = selectedPriority,
                                            selectedCategory = selectedCategory,
                                            showArchived = showArchived,
                                            sourceFilter = sourceFilter,
                                            onSearchChange = viewModel::updateSearchQuery,
                                            onSelectPriority = viewModel::selectPriorityFilter,
                                            onSelectCategory = viewModel::selectCategoryFilter,
                                            onToggleArchived = viewModel::toggleShowArchived,
                                            onSelectSource = viewModel::setSourceFilter,
                                            onSelectEmail = { viewModel.selectEmail(it.id) },
                                            onToggleStar = viewModel::toggleEmailStarred,
                                            onConfirmArchive = viewModel::archiveEmailConfirmed
                                        )
                                    }
                                }

                                InboxTab.TASKS -> {
                                    TasksCalendarScreen(
                                        tasks = allTasks,
                                        onToggleCompleted = viewModel::toggleTaskCompleted,
                                        onToggleReminder = viewModel::toggleTaskReminder,
                                        onDeleteTask = viewModel::deleteTask,
                                        onAddManualTask = viewModel::addManualTask,
                                        modifier = Modifier.widthIn(max = 820.dp)
                                    )
                                }

                                InboxTab.FOLLOW_UPS -> {
                                    FollowUpsScreen(
                                        followUps = allFollowUps,
                                        sentLogs = allSentLogs,
                                        draftingFollowUpId = draftingFollowUpId,
                                        onDraftNudge = viewModel::generateFollowUpNudgeWithAi,
                                        onReviewAndSendNudge = { fu ->
                                            viewModel.openComposeDraft(
                                                toEmail = fu.contactEmail,
                                                subject = if (fu.subject.startsWith("Re:", ignoreCase = true)) fu.subject else "Re: ${fu.subject}",
                                                body = fu.draftNudge.orEmpty()
                                            )
                                        },
                                        onMarkResolved = viewModel::resolveFollowUp,
                                        modifier = Modifier.widthIn(max = 820.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    composeDraft?.let { draft ->
        ComposeEmailBottomSheet(
            draft = draft,
            isGmailConnected = isGmailConnected,
            isPolishing = isPolishingReply,
            onUpdateDraft = viewModel::updateComposeDraft,
            onPolishWithAi = viewModel::polishComposeDraftWithAi,
            onConfirmSend = { useGmail -> viewModel.sendConfirmedEmail(draft, useGmail) },
            onDismiss = viewModel::closeComposeDraft
        )
    }

    if (showGmailDialog) {
        AlertDialog(
            onDismissRequest = { showGmailDialog = false },
            title = { Text("Gmail OAuth Integration") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isGmailConnected) {
                            "Gmail is connected in memory for this session. You can sync inbox messages or disconnect."
                        } else {
                            "Connect your Google Gmail account via OAuth. Start with read-only sync, or grant send/archive scopes so confirmed actions apply to Gmail."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (!gmailAuthError.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = gmailAuthError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (isGmailConnected) {
                    Button(onClick = {
                        showGmailDialog = false
                        viewModel.syncGmailInbox()
                    }) {
                        Text("Sync Now")
                    }
                } else {
                    Button(
                        onClick = { startGmailOAuth(false) },
                        modifier = Modifier.testTag("connect_gmail_readonly_button")
                    ) {
                        Text("Connect Read-Only")
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isGmailConnected) {
                        TextButton(onClick = {
                            viewModel.disconnectGmail()
                            showGmailDialog = false
                        }) {
                            Text("Disconnect")
                        }
                    } else {
                        TextButton(onClick = { startGmailOAuth(true) }) {
                            Text("Read + Send")
                        }
                    }
                    TextButton(onClick = { showGmailDialog = false }) {
                        Text("Close")
                    }
                }
            }
        )
    }
}
