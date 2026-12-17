package com.example.data.remote

import com.squareup.moshi.JsonClass
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class GmailMessageListResponse(
    val messages: List<GmailMessageRef>? = null,
    val nextPageToken: String? = null
)

@JsonClass(generateAdapter = true)
data class GmailMessageRef(
    val id: String,
    val threadId: String? = null
)

@JsonClass(generateAdapter = true)
data class GmailMessageDetail(
    val id: String,
    val threadId: String? = null,
    val labelIds: List<String>? = null,
    val snippet: String? = null,
    val internalDate: String? = null,
    val payload: GmailPayload? = null
)

@JsonClass(generateAdapter = true)
data class GmailPayload(
    val mimeType: String? = null,
    val headers: List<GmailHeader>? = null,
    val body: GmailBody? = null,
    val parts: List<GmailPayload>? = null
)

@JsonClass(generateAdapter = true)
data class GmailHeader(
    val name: String,
    val value: String
)

@JsonClass(generateAdapter = true)
data class GmailBody(
    val size: Int? = null,
    val data: String? = null
)

@JsonClass(generateAdapter = true)
data class GmailSendRequest(
    val raw: String,
    val threadId: String? = null
)

@JsonClass(generateAdapter = true)
data class GmailModifyRequest(
    val addLabelIds: List<String>? = null,
    val removeLabelIds: List<String>? = null
)

interface GmailApiService {
    @GET("gmail/v1/users/me/messages")
    suspend fun listMessages(
        @Header("Authorization") authHeader: String,
        @Query("maxResults") maxResults: Int = 12,
        @Query("q") query: String? = null
    ): GmailMessageListResponse

    @GET("gmail/v1/users/me/messages/{id}")
    suspend fun getMessage(
        @Header("Authorization") authHeader: String,
        @Path("id") messageId: String,
        @Query("format") format: String = "full"
    ): GmailMessageDetail

    @POST("gmail/v1/users/me/messages/send")
    suspend fun sendMessage(
        @Header("Authorization") authHeader: String,
        @Body request: GmailSendRequest
    ): GmailMessageRef

    @POST("gmail/v1/users/me/messages/{id}/modify")
    suspend fun modifyLabels(
        @Header("Authorization") authHeader: String,
        @Path("id") messageId: String,
        @Body request: GmailModifyRequest
    ): GmailMessageDetail
}
