package com.example.data.repository

import com.example.data.model.EmailCategory
import com.example.data.model.EmailPriority
import com.example.data.model.EmailRecord
import com.example.data.model.EmailSource
import com.example.data.model.FollowUpRecord
import com.example.data.model.FollowUpStatus
import com.example.data.model.TaskItem

object DemoInboxSeeder {
    fun buildDemoEmails(userId: String, userEmail: String, nowMillis: Long): List<EmailRecord> {
        val hour = 3_600_000L
        val day = 86_400_000L
        return listOf(
            EmailRecord(
                id = "demo_email_1",
                userId = userId,
                source = EmailSource.DEMO.name,
                threadId = "thread_q4_board",
                senderName = "Maya Lin",
                senderEmail = "maya.lin@meridianhq.io",
                recipientEmail = userEmail,
                subject = "URGENT: Q4 Board Deck Sign-off Due Tomorrow 3 PM",
                snippet = "Need final confirmation on slides 6-11 and SaaS ARR table before the partner call.",
                body = """
                    Hi there,

                    Finance finished updating the Q4 SaaS ARR cohort metrics on slides 6-11. Before we lock the PDF for the board packet tomorrow at 3:00 PM PST, could you:
                    1. Verify the Q4 net dollar retention figure (118.4%) on slide 8.
                    2. Approve the FY27 hiring runway scenario on slide 11.
                    3. Send back any redlines before 1:00 PM tomorrow so Design has a 2-hour buffer.

                    Thanks,
                    Maya
                """.trimIndent(),
                threadMessages = listOf(
                    "Maya Lin (2 days ago): Initial board deck outline shared for departmental review.",
                    "Alex Rivera (Yesterday): Marketing funnel slides 3-5 are finalized and locked."
                ),
                priority = EmailPriority.URGENT.name,
                category = EmailCategory.WORK.name,
                read = false,
                archived = false,
                starred = true,
                awaitingReply = true,
                aiSummary = "Maya requests final review of slides 6-11 (NDR 118.4% & FY27 hiring runway) with redlines due tomorrow by 1:00 PM PST ahead of the 3:00 PM board lock.",
                aiConfidence = 96L,
                suggestedReplies = listOf(
                    "I'll verify slides 6-11 and send any redlines by 11:00 AM tomorrow.",
                    "Slides 8 and 11 look aligned on my end—approved to lock for the board packet.",
                    "Reviewing the NDR cohort numbers now; will confirm within the hour."
                ),
                receivedAtMillis = nowMillis - (2 * hour)
            ),
            EmailRecord(
                id = "demo_email_2",
                userId = userId,
                source = EmailSource.DEMO.name,
                threadId = "thread_northstar_msa",
                senderName = "Daniel Park",
                senderEmail = "dpark@northstarventures.com",
                recipientEmail = userEmail,
                subject = "Re: Northstar Enterprise MSA Redlines & Security Addendum",
                snippet = "Legal signed off on Section 9.2; waiting on your signature to kick off onboarding.",
                body = """
                    Hi,

                    Great news — our general counsel approved the revised indemnity cap in Section 9.2 and the SOC2 Type II security addendum.

                    Please confirm you received the DocuSign envelope and let us know if Friday morning works for the 45-minute technical kickoff with your solutions engineer.

                    Best regards,
                    Daniel Park
                    VP of Operations, Northstar
                """.trimIndent(),
                threadMessages = listOf(
                    "You (4 days ago): Shared redlined MSA Section 9.2 and SOC2 compliance summary.",
                    "Daniel Park (2 days ago): Forwarding to Northstar Legal for expedited review."
                ),
                priority = EmailPriority.URGENT.name,
                category = EmailCategory.CLIENT.name,
                read = false,
                archived = false,
                starred = true,
                awaitingReply = true,
                aiSummary = "Northstar legal approved MSA Section 9.2 and the SOC2 addendum; Daniel awaits DocuSign confirmation and Friday kickoff availability.",
                aiConfidence = 94L,
                suggestedReplies = listOf(
                    "DocuSign received—signing today and Friday at 10:00 AM works for kickoff.",
                    "Thanks Daniel! Confirmed receipt; looping in our solutions engineer for Friday.",
                    "Could we shift kickoff to Friday 1:00 PM? I'll sign the MSA this afternoon."
                ),
                receivedAtMillis = nowMillis - (5 * hour)
            ),
            EmailRecord(
                id = "demo_email_3",
                userId = userId,
                source = EmailSource.DEMO.name,
                threadId = "thread_aws_invoice",
                senderName = "Cloud Billing Alerts",
                senderEmail = "billing@cloudstack-ops.io",
                recipientEmail = userEmail,
                subject = "Action Required: December Cloud Invoice #INV-4092 & Budget Spike",
                snippet = "Monthly statement ready ($4,280.40). Auto-pay scheduled for Dec 21.",
                body = """
                    Hello Finance & Engineering,

                    Your December infrastructure statement (#INV-4092) is ready for review.
                    Total Due: $4,280.40 (up 14% due to staging GPU inference cluster).
                    Auto-pay date: December 21, 2026.

                    Please review cost-allocation tags and confirm whether to keep the staging cluster scaled up over the holiday week.
                """.trimIndent(),
                threadMessages = emptyList(),
                priority = EmailPriority.IMPORTANT.name,
                category = EmailCategory.FINANCE.name,
                read = false,
                archived = false,
                starred = false,
                awaitingReply = false,
                aiSummary = "December cloud invoice #INV-4092 is $4,280.40 (+14% from staging GPU cluster) with auto-pay on Dec 21; review staging scale-down.",
                aiConfidence = 92L,
                suggestedReplies = listOf(
                    "Confirmed—please scale down the staging GPU cluster for the holiday break.",
                    "Invoice reviewed and approved for the December 21 auto-pay."
                ),
                receivedAtMillis = nowMillis - (14 * hour)
            ),
            EmailRecord(
                id = "demo_email_4",
                userId = userId,
                source = EmailSource.DEMO.name,
                threadId = "thread_design_sprint",
                senderName = "Elena Rostova",
                senderEmail = "elena@studioforma.design",
                recipientEmail = userEmail,
                subject = "Follow-up: Mobile Checkout Prototype Feedback?",
                snippet = "Checking back on the 3 interactive Figma flows we sent earlier this week.",
                body = """
                    Hey!

                    Wanted to bump this to the top of your inbox — our sprint window closes on Dec 20 and we haven't heard back on Flow B vs Flow C for the one-tap checkout screen.

                    Let us know which direction gets the green light so we can finalize the handoff specs.

                    Cheers,
                    Elena
                """.trimIndent(),
                threadMessages = listOf(
                    "Elena Rostova (4 days ago): Shared interactive Figma links for Flows A, B, and C."
                ),
                priority = EmailPriority.IMPORTANT.name,
                category = EmailCategory.FOLLOW_UP.name,
                read = true,
                archived = false,
                starred = false,
                awaitingReply = true,
                aiSummary = "Elena is following up on Figma checkout Flows B vs C ahead of their Dec 20 sprint cutoff.",
                aiConfidence = 90L,
                suggestedReplies = listOf(
                    "Let's proceed with Flow B—cleanest hierarchy for mobile checkout.",
                    "Reviewing both flows this afternoon and will share final notes before EOD."
                ),
                receivedAtMillis = nowMillis - day
            ),
            EmailRecord(
                id = "demo_email_5",
                userId = userId,
                source = EmailSource.DEMO.name,
                threadId = "thread_vendor_quote",
                senderName = "Marcus Vance",
                senderEmail = "mvance@apexsecurity.co",
                recipientEmail = userEmail,
                subject = "Pending Your Confirmation: Annual Pen-Test Schedule (Jan 11-15)",
                snippet = "Awaiting signed SOW scope sheet to lock the January testing window.",
                body = """
                    Hi,

                    Just a quick reminder that our January penetration testing window (Jan 11-15) holds until December 22. Please send back the signed SOW scope sheet if you'd like to lock those dates.

                    Best,
                    Marcus
                """.trimIndent(),
                threadMessages = emptyList(),
                priority = EmailPriority.NORMAL.name,
                category = EmailCategory.CLIENT.name,
                read = true,
                archived = false,
                starred = false,
                awaitingReply = true,
                aiSummary = "Apex Security is holding the Jan 11-15 pen-test slot until Dec 22 pending the signed SOW scope sheet.",
                aiConfidence = 88L,
                suggestedReplies = listOf(
                    "Signing the SOW scope sheet by Dec 20 to lock Jan 11-15.",
                    "Thanks Marcus, let's confirm the scope endpoints on Monday."
                ),
                receivedAtMillis = nowMillis - (2 * day)
            ),
            EmailRecord(
                id = "demo_email_6",
                userId = userId,
                source = EmailSource.DEMO.name,
                threadId = "thread_digest",
                senderName = "Product Weekly Digest",
                senderEmail = "digest@productcraft.io",
                recipientEmail = userEmail,
                subject = "Issue #148: Designing Zero-Friction AI Workflows in 2027",
                snippet = "Curated essays on calm notifications, human-in-the-loop approvals, and triage.",
                body = """
                    Welcome to Issue #148 of Product Craft.
                    This week's highlights:
                    - Why human confirmation gates build lasting trust in AI agents
                    - Benchmarks for mobile triage latency under 400ms
                    - Case study: Reducing inbox overload by 62%
                """.trimIndent(),
                threadMessages = emptyList(),
                priority = EmailPriority.LOW.name,
                category = EmailCategory.NEWSLETTER.name,
                read = true,
                archived = false,
                starred = false,
                awaitingReply = false,
                aiSummary = "Weekly product newsletter covering human-in-the-loop AI trust patterns and mobile triage UX.",
                aiConfidence = 95L,
                suggestedReplies = emptyList(),
                receivedAtMillis = nowMillis - (3 * day)
            )
        )
    }

    fun buildDemoTasks(userId: String): List<TaskItem> = listOf(
        TaskItem(
            id = "demo_task_1",
            userId = userId,
            emailId = "demo_email_1",
            emailSubject = "URGENT: Q4 Board Deck Sign-off Due Tomorrow 3 PM",
            title = "Verify slides 6-11 NDR (118.4%) & send redlines",
            details = "Send redlines to Maya Lin by 1:00 PM PST before board packet locks at 3:00 PM.",
            dueDateIso = "2026-12-18",
            dueLabel = "Tomorrow, 1:00 PM",
            priority = EmailPriority.URGENT.name,
            completed = false,
            reminderEnabled = true
        ),
        TaskItem(
            id = "demo_task_2",
            userId = userId,
            emailId = "demo_email_2",
            emailSubject = "Re: Northstar Enterprise MSA Redlines & Security Addendum",
            title = "Sign Northstar DocuSign MSA & confirm Friday kickoff",
            details = "Confirm technical kickoff slot with Daniel Park and loop in solutions engineering.",
            dueDateIso = "2026-12-18",
            dueLabel = "Tomorrow, 5:00 PM",
            priority = EmailPriority.URGENT.name,
            completed = false,
            reminderEnabled = true
        ),
        TaskItem(
            id = "demo_task_3",
            userId = userId,
            emailId = "demo_email_4",
            emailSubject = "Follow-up: Mobile Checkout Prototype Feedback?",
            title = "Approve Checkout Flow B vs C for Studio Forma",
            details = "Reply to Elena Rostova before the Dec 20 sprint cutoff.",
            dueDateIso = "2026-12-20",
            dueLabel = "Dec 20, 2026",
            priority = EmailPriority.IMPORTANT.name,
            completed = false,
            reminderEnabled = true
        ),
        TaskItem(
            id = "demo_task_4",
            userId = userId,
            emailId = "demo_email_3",
            emailSubject = "Action Required: December Cloud Invoice #INV-4092 & Budget Spike",
            title = "Audit staging GPU cluster before Dec 21 auto-pay",
            details = "Verify $4,280.40 statement #INV-4092 and scale down unused staging nodes.",
            dueDateIso = "2026-12-21",
            dueLabel = "Dec 21, 2026",
            priority = EmailPriority.IMPORTANT.name,
            completed = false,
            reminderEnabled = true
        ),
        TaskItem(
            id = "demo_task_5",
            userId = userId,
            emailId = "demo_email_5",
            emailSubject = "Pending Your Confirmation: Annual Pen-Test Schedule (Jan 11-15)",
            title = "Return signed Apex Security SOW scope sheet",
            details = "Lock January 11-15 testing dates before Dec 22 hold expires.",
            dueDateIso = "2026-12-22",
            dueLabel = "Dec 22, 2026",
            priority = EmailPriority.NORMAL.name,
            completed = false,
            reminderEnabled = false
        )
    )

    fun buildDemoFollowUps(userId: String): List<FollowUpRecord> = listOf(
        FollowUpRecord(
            id = "demo_fu_1",
            userId = userId,
            emailId = "demo_email_4",
            contactName = "Elena Rostova",
            contactEmail = "elena@studioforma.design",
            subject = "Mobile Checkout Prototype Feedback?",
            status = FollowUpStatus.OVERDUE.name,
            daysWaiting = 4L,
            followUpDateIso = "2026-12-17",
            notes = "Waiting on final selection between Figma Flow B and Flow C.",
            draftNudge = "Hi Elena, thanks for your patience—we reviewed the prototypes and are ready to move forward with Flow B. Sending final copy notes today."
        ),
        FollowUpRecord(
            id = "demo_fu_2",
            userId = userId,
            emailId = "demo_email_2",
            contactName = "Daniel Park",
            contactEmail = "dpark@northstarventures.com",
            subject = "Northstar Enterprise MSA & Kickoff",
            status = FollowUpStatus.WAITING.name,
            daysWaiting = 1L,
            followUpDateIso = "2026-12-18",
            notes = "Need to confirm DocuSign completion and Friday kickoff time.",
            draftNudge = "Hi Daniel, confirming I've completed the DocuSign MSA—looking forward to our Friday 10:00 AM technical kickoff!"
        ),
        FollowUpRecord(
            id = "demo_fu_3",
            userId = userId,
            emailId = "demo_email_5",
            contactName = "Marcus Vance",
            contactEmail = "mvance@apexsecurity.co",
            subject = "Annual Pen-Test Schedule (Jan 11-15)",
            status = FollowUpStatus.WAITING.name,
            daysWaiting = 2L,
            followUpDateIso = "2026-12-20",
            notes = "Hold expires Dec 22; confirm staging endpoint scope.",
            draftNudge = "Hi Marcus, quick update—we're finalizing the endpoint list internally and will return the signed SOW by December 20."
        )
    )
}
