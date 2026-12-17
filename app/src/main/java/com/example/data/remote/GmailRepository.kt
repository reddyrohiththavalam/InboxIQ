package com.example.data.remote

import android.util.Base64
import com.example.data.model.EmailCategory
import com.example.data.model.EmailPriority
import com.example.data.model.EmailRecord
import com.example.data.model.EmailSource
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

class GmailRepository {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
                redactHeader("Authorization")
            }
        )
        .build()

    private val api: GmailApiService = Retrofit.Builder()
        .baseUrl("https://gmail.googleapis.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(GmailApiService::class.java)

    suspend fun fetchRecentInboxEmails(
        accessToken: String,
        userId: String,
        userEmail: String,
        maxResults: Int = 10
    ): Result<List<EmailRecord>> {
        return try {
            val bearer = "Bearer $accessToken"
            val listResponse = api.listMessages(
                authHeader = bearer,
                maxResults = maxResults,
                query = "in:inbox"
            )
            val refs = listResponse.messages.orEmpty()
            val mapped = refs.mapNotNull { ref ->
                val detail = api.getMessage(authHeader = bearer, messageId = ref.id)
                mapDetailToEmailRecord(detail, userId, userEmail)
            }
            Result.success(mapped)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            val msg = when (e.code()) {
                401 -> "Gmail OAuth token expired. Please reconnect Gmail."
                403 -> "Gmail API access denied or Gmail API not enabled on Google Cloud project."
                else -> "Gmail sync failed (HTTP ${e.code()})."
            }
            Result.failure(IllegalStateException(msg, e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendConfirmedEmail(
        accessToken: String,
        toEmail: String,
        subject: String,
        body: String,
        threadId: String? = null
    ): Result<String> {
        return try {
            val rawMime = buildString {
                append("To: ").append(toEmail.trim()).append("\r\n")
                append("Subject: ").append(subject.trim()).append("\r\n")
                append("Content-Type: text/plain; charset=utf-8\r\n")
                append("\r\n")
                append(body.trim())
            }
            val encoded = Base64.encodeToString(
                rawMime.toByteArray(StandardCharsets.UTF_8),
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            val response = api.sendMessage(
                authHeader = "Bearer $accessToken",
                request = GmailSendRequest(raw = encoded, threadId = threadId)
            )
            Result.success(response.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun archiveGmailMessageConfirmed(
        accessToken: String,
        gmailMessageId: String
    ): Result<Unit> {
        return try {
            api.modifyLabels(
                authHeader = "Bearer $accessToken",
                messageId = gmailMessageId,
                request = GmailModifyRequest(removeLabelIds = listOf("INBOX"))
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setGmailReadStatus(
        accessToken: String,
        gmailMessageId: String,
        read: Boolean
    ): Result<Unit> {
        return try {
            val req = if (read) {
                GmailModifyRequest(removeLabelIds = listOf("UNREAD"))
            } else {
                GmailModifyRequest(addLabelIds = listOf("UNREAD"))
            }
            api.modifyLabels("Bearer $accessToken", gmailMessageId, req)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun mapDetailToEmailRecord(
        detail: GmailMessageDetail,
        userId: String,
        userEmail: String
    ): EmailRecord {
        val headers = detail.payload?.headers.orEmpty()
        val fromHeader = headers.firstOrNull { it.name.equals("From", ignoreCase = true) }?.value.orEmpty()
        val subjectHeader = headers.firstOrNull { it.name.equals("Subject", ignoreCase = true) }?.value
            ?.ifBlank { "(No Subject)" } ?: "(No Subject)"
        val toHeader = headers.firstOrNull { it.name.equals("To", ignoreCase = true) }?.value
            ?.ifBlank { userEmail } ?: userEmail

        val (senderName, senderEmail) = parseSender(fromHeader)
        val labels = detail.labelIds.orEmpty()
        val isUnread = labels.contains("UNREAD")
        val isImportant = labels.contains("IMPORTANT")
        val isStarred = labels.contains("STARRED")
        val isArchived = !labels.contains("INBOX")

        val decodedBody = extractPlainTextBody(detail.payload)
            .ifBlank { detail.snippet.orEmpty() }
            .ifBlank { "(No text content)" }

        val receivedMillis = detail.internalDate?.toLongOrNull() ?: System.currentTimeMillis()
        val priority = if (isImportant) EmailPriority.IMPORTANT else EmailPriority.NORMAL

        return EmailRecord(
            id = "gmail_${detail.id}",
            userId = userId,
            source = EmailSource.GMAIL.name,
            gmailMessageId = detail.id,
            threadId = detail.threadId ?: detail.id,
            senderName = senderName,
            senderEmail = senderEmail,
            recipientEmail = toHeader.take(190),
            subject = subjectHeader.take(290),
            snippet = detail.snippet.orEmpty().take(480),
            body = decodedBody.take(19500),
            threadMessages = emptyList(),
            priority = priority.name,
            category = EmailCategory.WORK.name,
            read = !isUnread,
            archived = isArchived,
            starred = isStarred,
            awaitingReply = false,
            aiSummary = null,
            aiConfidence = null,
            suggestedReplies = emptyList(),
            receivedAtMillis = receivedMillis
        )
    }

    private fun parseSender(rawFrom: String): Pair<String, String> {
        val trimmed = rawFrom.trim()
        val angleStart = trimmed.indexOf('<')
        val angleEnd = trimmed.indexOf('>')
        if (angleStart >= 0 && angleEnd > angleStart) {
            val email = trimmed.substring(angleStart + 1, angleEnd).trim()
            val name = trimmed.substring(0, angleStart).trim().trim('"').ifBlank { email }
            return name.take(115) to email.take(190)
        }
        val clean = trimmed.ifBlank { "unknown@gmail.com" }
        return clean.take(115) to clean.take(190)
    }

    private fun extractPlainTextBody(payload: GmailPayload?): String {
        if (payload == null) return ""
        val data = payload.body?.data
        if (!data.isNullOrBlank() && payload.mimeType?.contains("text/plain", ignoreCase = true) == true) {
            return decodeBase64Url(data)
        }
        val parts = payload.parts.orEmpty()
        for (part in parts) {
            val nested = extractPlainTextBody(part)
            if (nested.isNotBlank()) return nested
        }
        if (!data.isNullOrBlank()) {
            return decodeBase64Url(data)
                .replace(Regex("<[^>]*>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
        return ""
    }

    private fun decodeBase64Url(encoded: String): String {
        return try {
            val bytes = Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP)
            String(bytes, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }
}
