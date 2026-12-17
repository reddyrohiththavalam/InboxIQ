package com.example.data.ai

import android.util.Log
import com.example.data.model.AiEmailAnalysisResult
import com.example.data.model.EmailCategory
import com.example.data.model.EmailPriority
import com.example.data.model.EmailRecord
import com.example.data.model.ExtractedTaskSuggestion
import com.example.data.model.FollowUpRecord
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "InboxAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class InboxAiService {

    private val analysisSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "priority" to Schema.enumeration(
                    values = listOf("URGENT", "IMPORTANT", "NORMAL", "LOW"),
                    description = "Email urgency level"
                ),
                "category" to Schema.enumeration(
                    values = listOf("WORK", "FINANCE", "CLIENT", "FOLLOW_UP", "NEWSLETTER"),
                    description = "Primary inbox category"
                ),
                "confidence" to Schema.integer(description = "Classification confidence 0-100"),
                "summary" to Schema.string(description = "Concise 1-2 sentence summary of the conversation and key ask"),
                "suggestedReplies" to Schema.array(
                    items = Schema.string(),
                    description = "Up to 3 concise, natural smart reply options"
                ),
                "extractedTasks" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "title" to Schema.string(description = "Short actionable task title"),
                            "details" to Schema.string(description = "Context or owner details"),
                            "dueDateIso" to Schema.string(description = "YYYY-MM-DD deadline if mentioned or empty string"),
                            "dueLabel" to Schema.string(description = "Human readable due time e.g. Tomorrow, 3:00 PM"),
                            "priority" to Schema.enumeration(
                                values = listOf("URGENT", "IMPORTANT", "NORMAL", "LOW"),
                                description = "Task priority"
                            )
                        )
                    ),
                    description = "Actionable tasks and deadlines extracted from the email"
                ),
                "needsFollowUp" to Schema.boolean(description = "True if the email requires a tracked follow-up or reply"),
                "followUpReason" to Schema.string(description = "Short reason why follow-up is needed or empty string")
            )
        )
    }

    private fun analysisConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = analysisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun textConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = analysisConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = analysisConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryTextModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = textConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackTextModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = textConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeEmail(email: EmailRecord, todayIso: String = "2026-12-17"): AiEmailAnalysisResult {
        val threadContext = if (email.threadMessages.isNotEmpty()) {
            "\nPrior Thread Messages:\n" + email.threadMessages.joinToString("\n- ", prefix = "- ")
        } else {
            ""
        }
        val prompt = """
            You are InboxIQ, an executive email triage assistant. Today's date is $todayIso.
            Analyze the following email and return structured JSON matching the schema:
            - Classify priority accurately (URGENT only for immediate deadlines/blockers, IMPORTANT for key business/finance/client items, NORMAL for routine work, LOW for newsletters/digests).
            - Summarize the full conversation concisely in 1-2 sentences.
            - Extract concrete action items and deadlines (resolve relative dates like "tomorrow" relative to $todayIso as YYYY-MM-DD).
            - Provide up to 3 natural, ready-to-review smart replies (empty list for newsletters/no-reply alerts).

            From: ${email.senderName} <${email.senderEmail}>
            Subject: ${email.subject}
            Body:
            ${email.body}$threadContext
        """.trimIndent()

        val jsonText = runWithFallback(primaryAnalysisModel, fallbackAnalysisModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            error("Gemini returned an empty analysis response.")
        }

        val json = JSONObject(jsonText)
        val priority = EmailPriority.fromString(json.optString("priority"))
        val category = EmailCategory.fromString(json.optString("category"))
        val confidence = json.optInt("confidence", 85).coerceIn(0, 100)
        val summary = json.optString("summary").ifBlank { email.snippet }

        val repliesArray = json.optJSONArray("suggestedReplies")
        val replies = buildList {
            if (repliesArray != null) {
                for (i in 0 until repliesArray.length()) {
                    val item = repliesArray.optString(i).trim()
                    if (item.isNotBlank()) add(item)
                }
            }
        }.take(3)

        val tasksArray = json.optJSONArray("extractedTasks")
        val tasks = buildList {
            if (tasksArray != null) {
                for (i in 0 until tasksArray.length()) {
                    val obj = tasksArray.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    if (title.isBlank()) continue
                    add(
                        ExtractedTaskSuggestion(
                            title = title,
                            details = obj.optString("details").trim(),
                            dueDateIso = obj.optString("dueDateIso").trim(),
                            dueLabel = obj.optString("dueLabel").trim(),
                            priority = EmailPriority.fromString(obj.optString("priority"))
                        )
                    )
                }
            }
        }

        val needsFollowUp = json.optBoolean("needsFollowUp", false)
        val followUpReason = json.optString("followUpReason").trim().takeIf { it.isNotBlank() }

        return AiEmailAnalysisResult(
            priority = priority,
            category = category,
            confidence = confidence,
            summary = summary,
            suggestedReplies = replies,
            extractedTasks = tasks,
            needsFollowUp = needsFollowUp,
            followUpReason = followUpReason
        )
    }

    suspend fun draftFollowUpNudge(followUp: FollowUpRecord): String {
        val prompt = """
            Draft a polite, concise follow-up email nudge (3-4 sentences max, plain text, no subject line).
            Contact: ${followUp.contactName} (${followUp.contactEmail})
            Subject: ${followUp.subject}
            Days waiting: ${followUp.daysWaiting}
            Context: ${followUp.notes ?: "Checking in on unanswered thread."}
        """.trimIndent()

        val result = runWithFallback(primaryTextModel, fallbackTextModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString().trim()
        }
        if (result.isBlank()) {
            error("Gemini returned an empty follow-up draft.")
        }
        return result
    }

    suspend fun polishReplyDraft(originalEmail: EmailRecord, userIntent: String): String {
        val prompt = """
            Write a clear, professional email reply (plain text, concise, ready for human review before sending).
            Replying to: ${originalEmail.senderName} <${originalEmail.senderEmail}>
            Original subject: ${originalEmail.subject}
            Original message summary: ${originalEmail.aiSummary ?: originalEmail.snippet}
            User's reply intent / draft notes: ${userIntent.ifBlank { "Acknowledge receipt and confirm next steps." }}
        """.trimIndent()

        val result = runWithFallback(primaryTextModel, fallbackTextModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString().trim()
        }
        if (result.isBlank()) {
            error("Gemini returned an empty reply draft.")
        }
        return result
    }
}
