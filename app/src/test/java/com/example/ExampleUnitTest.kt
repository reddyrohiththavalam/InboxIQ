package com.example

import com.example.data.model.DeterministicMetrics
import com.example.data.model.EmailCategory
import com.example.data.model.EmailPriority
import com.example.data.model.FollowUpStatus
import com.example.data.repository.DemoInboxSeeder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `deterministic dashboard metrics match demo data counts`() {
        val emails = DemoInboxSeeder.buildDemoEmails("uid_1", "test@inboxiq.app", 1_766_000_000_000L)
        val tasks = DemoInboxSeeder.buildDemoTasks("uid_1")
        val followUps = DemoInboxSeeder.buildDemoFollowUps("uid_1")

        val stats = DeterministicMetrics.computeDashboardStats(emails, tasks, followUps)

        assertEquals(6, stats.totalActiveEmails)
        assertEquals(3, stats.unreadEmails)
        assertEquals(2, stats.urgentEmails)
        assertEquals(2, stats.importantEmails)
        assertEquals(0, stats.archivedEmails)
        assertEquals(5, stats.openTasks)
        assertEquals(5, stats.upcomingDeadlines)
        assertEquals(3, stats.pendingFollowUps)
        assertEquals(1, stats.overdueFollowUps)
    }

    @Test
    fun `deterministic metrics exclude archived emails and completed tasks`() {
        val emails = DemoInboxSeeder.buildDemoEmails("uid_1", "test@inboxiq.app", 1_766_000_000_000L)
            .mapIndexed { idx, email -> if (idx == 0) email.copy(archived = true) else email }
        val tasks = DemoInboxSeeder.buildDemoTasks("uid_1")
            .mapIndexed { idx, task -> if (idx == 0) task.copy(completed = true) else task }
        val followUps = DemoInboxSeeder.buildDemoFollowUps("uid_1")
            .mapIndexed { idx, fu -> if (idx == 0) fu.copy(status = FollowUpStatus.RESOLVED.name) else fu }

        val stats = DeterministicMetrics.computeDashboardStats(emails, tasks, followUps)

        assertEquals(5, stats.totalActiveEmails)
        assertEquals(1, stats.archivedEmails)
        assertEquals(1, stats.urgentEmails)
        assertEquals(4, stats.openTasks)
        assertEquals(2, stats.pendingFollowUps)
        assertEquals(0, stats.overdueFollowUps)
    }

    @Test
    fun `enum parsing safely falls back on unknown values`() {
        assertEquals(EmailPriority.NORMAL, EmailPriority.fromString("UNKNOWN_VALUE"))
        assertEquals(EmailCategory.WORK, EmailCategory.fromString(null))
        assertEquals(FollowUpStatus.WAITING, FollowUpStatus.fromString("bogus"))
        assertTrue(EmailPriority.fromString("urgent") == EmailPriority.URGENT)
    }
}
