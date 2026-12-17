package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.DeterministicMetrics
import com.example.data.repository.DemoInboxSeeder
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.InboxListScreen
import com.example.ui.theme.InboxIQTheme
import com.example.ui.viewmodel.InboxSourceFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app metadata and firestore database resource are configured`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("InboxIQ", context.getString(R.string.app_name))
        assertTrue(context.getString(R.string.firestore_database_id).isNotBlank())
    }

    @Test
    fun `dashboard renders deterministic stat cards and urgent queue`() {
        val emails = DemoInboxSeeder.buildDemoEmails("uid_1", "alex@inboxiq.app", 1_766_000_000_000L)
        val tasks = DemoInboxSeeder.buildDemoTasks("uid_1")
        val followUps = DemoInboxSeeder.buildDemoFollowUps("uid_1")
        val stats = DeterministicMetrics.computeDashboardStats(emails, tasks, followUps)

        composeTestRule.setContent {
            InboxIQTheme {
                DashboardScreen(
                    userName = "Alex Mercer",
                    stats = stats,
                    emails = emails,
                    tasks = tasks,
                    followUps = followUps,
                    isGmailConnected = false,
                    isSyncingGmail = false,
                    onConnectGmail = {},
                    onSyncGmail = {},
                    onOpenEmail = {},
                    onNavigateInbox = {},
                    onNavigateTasks = {},
                    onNavigateFollowUps = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("stat_card_total").assertIsDisplayed()
        composeTestRule.onNodeWithTag("stat_card_unread").assertIsDisplayed()
        composeTestRule.onNodeWithTag("stat_card_urgent").assertIsDisplayed()
        composeTestRule.onNodeWithTag("stat_card_important").assertIsDisplayed()
        composeTestRule.onNodeWithText("Good day, Alex").assertIsDisplayed()
    }

    @Test
    fun `inbox list renders search and email cards`() {
        val emails = DemoInboxSeeder.buildDemoEmails("uid_1", "alex@inboxiq.app", 1_766_000_000_000L)
        var clickedId: String? = null

        composeTestRule.setContent {
            InboxIQTheme {
                InboxListScreen(
                    emails = emails,
                    selectedEmailId = null,
                    searchQuery = "",
                    selectedPriority = null,
                    selectedCategory = null,
                    showArchived = false,
                    sourceFilter = InboxSourceFilter.ALL,
                    onSearchChange = {},
                    onSelectPriority = {},
                    onSelectCategory = {},
                    onToggleArchived = {},
                    onSelectSource = {},
                    onSelectEmail = { clickedId = it.id },
                    onToggleStar = {},
                    onConfirmArchive = { _, _ -> }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("inbox_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("email_card_demo_email_1").performClick()
        composeTestRule.waitForIdle()
        assertEquals("demo_email_1", clickedId)
    }
}
