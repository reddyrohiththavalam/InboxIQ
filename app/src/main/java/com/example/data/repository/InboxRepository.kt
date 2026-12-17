package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.DeliveryChannel
import com.example.data.model.EmailCategory
import com.example.data.model.EmailPriority
import com.example.data.model.EmailRecord
import com.example.data.model.FollowUpRecord
import com.example.data.model.FollowUpStatus
import com.example.data.model.SentEmailLog
import com.example.data.model.TaskItem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class InboxRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user access." }
        return uid
    }

    private fun <T> observeUserCollection(
        userId: String,
        collectionName: String,
        queryBuilder: (Query) -> Query = { it },
        mapper: (List<DocumentSnapshot>) -> List<T>
    ): Flow<List<T>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/$collectionName"
        val baseQuery = queryBuilder(db.collection("users").document(uid).collection(collectionName))
        emitAll(
            baseQuery.snapshots()
                .map { snapshot -> mapper(snapshot.documents) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeEmails(userId: String): Flow<List<EmailRecord>> =
        observeUserCollection(
            userId = userId,
            collectionName = "emails",
            queryBuilder = { it.orderBy("receivedAtMillis", Query.Direction.DESCENDING) }
        ) { docs ->
            docs.mapNotNull { doc ->
                doc.toObject(EmailRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        }

    fun observeTasks(userId: String): Flow<List<TaskItem>> =
        observeUserCollection(
            userId = userId,
            collectionName = "tasks"
        ) { docs ->
            docs.mapNotNull { doc ->
                doc.toObject(TaskItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.sortedWith(
                compareBy<TaskItem> { it.completed }
                    .thenBy { it.dueDateIso?.takeIf { d -> d.isNotBlank() } ?: "9999-12-31" }
            )
        }

    fun observeFollowUps(userId: String): Flow<List<FollowUpRecord>> =
        observeUserCollection(
            userId = userId,
            collectionName = "followups"
        ) { docs ->
            docs.mapNotNull { doc ->
                doc.toObject(FollowUpRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.sortedWith(
                compareBy<FollowUpRecord> { it.statusEnum == FollowUpStatus.RESOLVED }
                    .thenByDescending { it.daysWaiting }
            )
        }

    fun observeSentLogs(userId: String): Flow<List<SentEmailLog>> =
        observeUserCollection(
            userId = userId,
            collectionName = "sent_logs"
        ) { docs ->
            docs.mapNotNull { doc ->
                doc.toObject(SentEmailLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    suspend fun seedDemoDataIfEmpty(userId: String, userEmail: String): Result<Unit> {
        val basePath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val emailsCol = db.collection("users").document(uid).collection("emails")
            val existingEmails = emailsCol.limit(1).get().await()
            if (!existingEmails.isEmpty) {
                return Result.success(Unit)
            }

            val now = System.currentTimeMillis()
            val batch = db.batch()

            DemoInboxSeeder.buildDemoEmails(uid, userEmail.ifBlank { "me@inboxiq.app" }, now).forEach { email ->
                val ref = emailsCol.document(email.id)
                batch.set(ref, emailToCreateMap(uid, email))
            }

            val tasksCol = db.collection("users").document(uid).collection("tasks")
            val existingTasks = tasksCol.limit(1).get().await()
            if (existingTasks.isEmpty) {
                DemoInboxSeeder.buildDemoTasks(uid).forEach { task ->
                    val ref = tasksCol.document(task.id)
                    batch.set(ref, taskToCreateMap(uid, task))
                }
            }

            val followUpsCol = db.collection("users").document(uid).collection("followups")
            val existingFollowUps = followUpsCol.limit(1).get().await()
            if (existingFollowUps.isEmpty) {
                DemoInboxSeeder.buildDemoFollowUps(uid).forEach { fu ->
                    val ref = followUpsCol.document(fu.id)
                    batch.set(ref, followUpToCreateMap(uid, fu))
                }
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun upsertGmailEmails(userId: String, emails: List<EmailRecord>): Result<Int> {
        val basePath = "users/$userId/emails"
        return try {
            val uid = requireUserId(userId)
            val col = db.collection("users").document(uid).collection("emails")
            var insertedCount = 0
            for (email in emails) {
                val safeId = sanitizeDocId(email.id)
                val docRef = col.document(safeId)
                val existing = docRef.get().await()
                if (!existing.exists()) {
                    docRef.set(emailToCreateMap(uid, email)).await()
                    insertedCount++
                }
            }
            Result.success(insertedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun setEmailRead(userId: String, emailId: String, read: Boolean): Result<Unit> =
        updateEmailFields(userId, emailId, mapOf("read" to read))

    suspend fun setEmailArchived(userId: String, emailId: String, archived: Boolean): Result<Unit> =
        updateEmailFields(userId, emailId, mapOf("archived" to archived))

    suspend fun setEmailStarred(userId: String, emailId: String, starred: Boolean): Result<Unit> =
        updateEmailFields(userId, emailId, mapOf("starred" to starred))

    suspend fun updateEmailAiAnalysis(
        userId: String,
        emailId: String,
        priority: EmailPriority,
        category: EmailCategory,
        aiSummary: String,
        aiConfidence: Int,
        suggestedReplies: List<String>,
        awaitingReply: Boolean
    ): Result<Unit> {
        val payload = mapOf(
            "priority" to priority.name,
            "category" to category.name,
            "aiSummary" to aiSummary.take(1950),
            "aiConfidence" to aiConfidence.coerceIn(0, 100),
            "suggestedReplies" to suggestedReplies.take(5).map { it.take(500) },
            "awaitingReply" to awaitingReply
        )
        return updateEmailFields(userId, emailId, payload)
    }

    private suspend fun updateEmailFields(
        userId: String,
        emailId: String,
        fields: Map<String, Any>
    ): Result<Unit> {
        val docPath = "users/$userId/emails/$emailId"
        return try {
            val uid = requireUserId(userId)
            val safeId = sanitizeDocId(emailId)
            val payload = fields.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("users").document(uid).collection("emails").document(safeId)
                .update(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteEmail(userId: String, emailId: String): Result<Unit> {
        val docPath = "users/$userId/emails/$emailId"
        return try {
            val uid = requireUserId(userId)
            val safeId = sanitizeDocId(emailId)
            db.collection("users").document(uid).collection("emails").document(safeId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addTask(userId: String, task: TaskItem): Result<String> {
        val docId = if (task.id.isNotBlank()) sanitizeDocId(task.id) else "task_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val docPath = "users/$userId/tasks/$docId"
        return try {
            val uid = requireUserId(userId)
            val payload = taskToCreateMap(uid, task)
            db.collection("users").document(uid).collection("tasks").document(docId)
                .set(payload)
                .await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleTaskCompleted(userId: String, taskId: String, completed: Boolean): Result<Unit> {
        val docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            val safeId = sanitizeDocId(taskId)
            db.collection("users").document(uid).collection("tasks").document(safeId)
                .update(mapOf("completed" to completed, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleTaskReminder(userId: String, taskId: String, enabled: Boolean): Result<Unit> {
        val docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            val safeId = sanitizeDocId(taskId)
            db.collection("users").document(uid).collection("tasks").document(safeId)
                .update(mapOf("reminderEnabled" to enabled, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(userId: String, taskId: String): Result<Unit> {
        val docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            val safeId = sanitizeDocId(taskId)
            db.collection("users").document(uid).collection("tasks").document(safeId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addFollowUp(userId: String, followUp: FollowUpRecord): Result<String> {
        val docId = if (followUp.id.isNotBlank()) sanitizeDocId(followUp.id) else "fu_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val docPath = "users/$userId/followups/$docId"
        return try {
            val uid = requireUserId(userId)
            val payload = followUpToCreateMap(uid, followUp)
            db.collection("users").document(uid).collection("followups").document(docId)
                .set(payload)
                .await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFollowUpStatus(userId: String, followUpId: String, status: FollowUpStatus): Result<Unit> {
        val docPath = "users/$userId/followups/$followUpId"
        return try {
            val uid = requireUserId(userId)
            val safeId = sanitizeDocId(followUpId)
            db.collection("users").document(uid).collection("followups").document(safeId)
                .update(mapOf("status" to status.name, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFollowUpDraftNudge(userId: String, followUpId: String, draftNudge: String): Result<Unit> {
        val docPath = "users/$userId/followups/$followUpId"
        return try {
            val uid = requireUserId(userId)
            val safeId = sanitizeDocId(followUpId)
            db.collection("users").document(uid).collection("followups").document(safeId)
                .update(mapOf("draftNudge" to draftNudge.take(3950), "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun logSentEmail(
        userId: String,
        toEmail: String,
        subject: String,
        body: String,
        inReplyToEmailId: String?,
        channel: DeliveryChannel
    ): Result<Unit> {
        val logId = "sent_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val docPath = "users/$userId/sent_logs/$logId"
        return try {
            val uid = requireUserId(userId)
            val payload = mapOf(
                "userId" to uid,
                "toEmail" to toEmail.trim().take(200),
                "subject" to subject.trim().ifBlank { "(No Subject)" }.take(300),
                "body" to body.trim().ifBlank { " " }.take(19500),
                "inReplyToEmailId" to inReplyToEmailId?.takeIf { it.isNotBlank() }?.take(128),
                "deliveryChannel" to channel.name,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("users").document(uid).collection("sent_logs").document(logId)
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    private fun emailToCreateMap(uid: String, email: EmailRecord): Map<String, Any> {
        return mapOf(
            "userId" to uid,
            "source" to email.sourceEnum.name,
            "gmailMessageId" to email.gmailMessageId?.takeIf { it.isNotBlank() }?.take(128),
            "threadId" to email.threadId.ifBlank { "thread_default" }.take(128),
            "senderName" to email.senderName.ifBlank { "Unknown Sender" }.take(120),
            "senderEmail" to email.senderEmail.ifBlank { "unknown@example.com" }.take(200),
            "recipientEmail" to email.recipientEmail.ifBlank { "me@inboxiq.app" }.take(200),
            "subject" to email.subject.ifBlank { "(No Subject)" }.take(300),
            "snippet" to email.snippet.take(500),
            "body" to email.body.ifBlank { email.snippet.ifBlank { "(Empty body)" } }.take(19500),
            "threadMessages" to email.threadMessages.take(20),
            "priority" to email.priorityEnum.name,
            "category" to email.categoryEnum.name,
            "read" to email.read,
            "archived" to email.archived,
            "starred" to email.starred,
            "awaitingReply" to email.awaitingReply,
            "aiSummary" to email.aiSummary?.takeIf { it.isNotBlank() }?.take(1950),
            "aiConfidence" to email.aiConfidence?.toInt()?.coerceIn(0, 100),
            "suggestedReplies" to email.suggestedReplies.take(5),
            "receivedAtMillis" to email.receivedAtMillis.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>
    }

    private fun taskToCreateMap(uid: String, task: TaskItem): Map<String, Any> {
        return mapOf(
            "userId" to uid,
            "emailId" to task.emailId?.takeIf { it.isNotBlank() }?.take(128),
            "emailSubject" to task.emailSubject?.takeIf { it.isNotBlank() }?.take(300),
            "title" to task.title.trim().ifBlank { "Follow up" }.take(200),
            "details" to task.details?.takeIf { it.isNotBlank() }?.take(1000),
            "dueDateIso" to task.dueDateIso?.takeIf { it.isNotBlank() }?.take(40),
            "dueLabel" to task.dueLabel?.takeIf { it.isNotBlank() }?.take(60),
            "priority" to task.priorityEnum.name,
            "completed" to task.completed,
            "reminderEnabled" to task.reminderEnabled,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>
    }

    private fun followUpToCreateMap(uid: String, followUp: FollowUpRecord): Map<String, Any> {
        return mapOf(
            "userId" to uid,
            "emailId" to followUp.emailId.ifBlank { "manual" }.take(128),
            "contactName" to followUp.contactName.ifBlank { "Contact" }.take(120),
            "contactEmail" to followUp.contactEmail.ifBlank { "contact@example.com" }.take(200),
            "subject" to followUp.subject.ifBlank { "(No Subject)" }.take(300),
            "status" to followUp.statusEnum.name,
            "daysWaiting" to followUp.daysWaiting.coerceIn(0L, 3650L).toInt(),
            "followUpDateIso" to followUp.followUpDateIso.ifBlank { "2026-12-20" }.take(40),
            "notes" to followUp.notes?.takeIf { it.isNotBlank() }?.take(1000),
            "draftNudge" to followUp.draftNudge?.takeIf { it.isNotBlank() }?.take(3950),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>
    }

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .take(120)
        return cleaned.ifBlank { "doc_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
    }
}
