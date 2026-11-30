package com.example.data.remote

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class WorkspaceCalendarEvent(
    val id: String,
    val summary: String,
    val startTime: String,
    val location: String
)

data class WorkspaceEmailSummary(
    val id: String,
    val subject: String,
    val from: String,
    val snippet: String
)

data class WorkspaceTaskItem(
    val id: String,
    val title: String,
    val notes: String,
    val completed: Boolean
)

data class WorkspaceContactItem(
    val name: String,
    val phoneOrEmail: String
)

data class DriveSnapshotFile(
    val id: String,
    val name: String,
    val modifiedTime: String,
    val sizeBytes: Long
)

data class DriveBackupResult(
    val success: Boolean,
    val fileId: String? = null,
    val fileName: String = "",
    val errorMessage: String? = null
)

data class WorkspaceSnapshot(
    val connected: Boolean = false,
    val events: List<WorkspaceCalendarEvent> = emptyList(),
    val emails: List<WorkspaceEmailSummary> = emptyList(),
    val tasks: List<WorkspaceTaskItem> = emptyList(),
    val contacts: List<WorkspaceContactItem> = emptyList(),
    val driveSnapshots: List<DriveSnapshotFile> = emptyList(),
    val lastError: String? = null
)

/**
 * Integrates Google Calendar, Gmail, Google Tasks, Google People (Contacts),
 * and Google Drive (Notes backup) REST APIs using OAuth 2.0 Bearer access tokens
 * issued by Google Identity AuthorizationClient.
 */
class GoogleWorkspaceRepository {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchWorkspaceSnapshot(accessToken: String): WorkspaceSnapshot =
        withContext(Dispatchers.IO) {
            try {
                val events = fetchUpcomingEvents(accessToken)
                val emails = fetchRecentEmails(accessToken)
                val tasks = fetchTasks(accessToken)
                val contacts = fetchGoogleContacts(accessToken)
                val driveSnapshots = listDriveSnapshots(accessToken)
                WorkspaceSnapshot(
                    connected = true,
                    events = events,
                    emails = emails,
                    tasks = tasks,
                    contacts = contacts,
                    driveSnapshots = driveSnapshots,
                    lastError = null
                )
            } catch (e: Exception) {
                WorkspaceSnapshot(
                    connected = false,
                    lastError = e.localizedMessage ?: "Failed to sync Google Workspace."
                )
            }
        }

    private fun fetchUpcomingEvents(token: String): List<WorkspaceCalendarEvent> {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val url = "https://www.googleapis.com/calendar/v3/calendars/primary/events?timeMin=$iso&maxResults=8&singleEvents=true&orderBy=startTime"
        val json = executeGet(url, token) ?: return emptyList()
        val items = json.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val obj = items.optJSONObject(i) ?: return@mapNotNull null
            val start = obj.optJSONObject("start")?.let {
                it.optString("dateTime").ifBlank { it.optString("date") }
            }.orEmpty()
            WorkspaceCalendarEvent(
                id = obj.optString("id"),
                summary = obj.optString("summary", "Untitled Event"),
                startTime = start,
                location = obj.optString("location", "")
            )
        }
    }

    private fun fetchRecentEmails(token: String): List<WorkspaceEmailSummary> {
        val listJson = executeGet(
            "https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=5",
            token
        ) ?: return emptyList()
        val msgs = listJson.optJSONArray("messages") ?: return emptyList()
        return (0 until msgs.length()).mapNotNull { i ->
            val id = msgs.optJSONObject(i)?.optString("id").orEmpty()
            if (id.isBlank()) return@mapNotNull null
            val detail = executeGet(
                "https://gmail.googleapis.com/gmail/v1/users/me/messages/$id?format=metadata&metadataHeaders=Subject&metadataHeaders=From",
                token
            ) ?: return@mapNotNull null
            val headers = detail.optJSONObject("payload")?.optJSONArray("headers") ?: JSONArray()
            var subject = "(No Subject)"
            var from = "Unknown"
            for (h in 0 until headers.length()) {
                val hdr = headers.optJSONObject(h) ?: continue
                when (hdr.optString("name")) {
                    "Subject" -> subject = hdr.optString("value", subject)
                    "From" -> from = hdr.optString("value", from)
                }
            }
            WorkspaceEmailSummary(
                id = id,
                subject = subject,
                from = from,
                snippet = detail.optString("snippet", "")
            )
        }
    }

    private fun fetchTasks(token: String): List<WorkspaceTaskItem> {
        val json = executeGet(
            "https://tasks.googleapis.com/tasks/v1/lists/@default/tasks?maxResults=10",
            token
        ) ?: return emptyList()
        val items = json.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val obj = items.optJSONObject(i) ?: return@mapNotNull null
            WorkspaceTaskItem(
                id = obj.optString("id"),
                title = obj.optString("title", "Task"),
                notes = obj.optString("notes", ""),
                completed = obj.optString("status") == "completed"
            )
        }
    }

    private fun fetchGoogleContacts(token: String): List<WorkspaceContactItem> {
        val json = executeGet(
            "https://people.googleapis.com/v1/people/me/connections?personFields=names,phoneNumbers,emailAddresses&pageSize=12",
            token
        ) ?: return emptyList()
        val conns = json.optJSONArray("connections") ?: return emptyList()
        return (0 until conns.length()).mapNotNull { i ->
            val obj = conns.optJSONObject(i) ?: return@mapNotNull null
            val name = obj.optJSONArray("names")?.optJSONObject(0)?.optString("displayName").orEmpty()
            val phone = obj.optJSONArray("phoneNumbers")?.optJSONObject(0)?.optString("value").orEmpty()
            val email = obj.optJSONArray("emailAddresses")?.optJSONObject(0)?.optString("value").orEmpty()
            if (name.isBlank()) return@mapNotNull null
            WorkspaceContactItem(name = name, phoneOrEmail = phone.ifBlank { email })
        }
    }

    suspend fun createCalendarEvent(
        token: String,
        summary: String,
        description: String
    ): Boolean = withContext(Dispatchers.IO) {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val start = Date(System.currentTimeMillis() + 3_600_000L)
        val end = Date(start.time + 3_600_000L)
        val body = JSONObject().apply {
            put("summary", summary)
            put("description", description)
            put("start", JSONObject().put("dateTime", fmt.format(start)))
            put("end", JSONObject().put("dateTime", fmt.format(end)))
        }
        executePost(
            "https://www.googleapis.com/calendar/v3/calendars/primary/events",
            token,
            body.toString()
        )
    }

    suspend fun createGoogleTask(
        token: String,
        title: String,
        notes: String
    ): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("title", title)
            put("notes", notes)
        }
        executePost(
            "https://tasks.googleapis.com/tasks/v1/lists/@default/tasks",
            token,
            body.toString()
        )
    }

    suspend fun sendGmailMessage(
        token: String,
        to: String,
        subject: String,
        bodyText: String
    ): Boolean = withContext(Dispatchers.IO) {
        val rawMime = "To: $to\r\nSubject: $subject\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n$bodyText"
        val encoded = Base64.encodeToString(
            rawMime.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val body = JSONObject().put("raw", encoded)
        executePost(
            "https://gmail.googleapis.com/gmail/v1/users/me/messages/send",
            token,
            body.toString()
        )
    }

    suspend fun listDriveSnapshots(token: String): List<DriveSnapshotFile> =
        withContext(Dispatchers.IO) {
            try {
                val query = java.net.URLEncoder.encode(
                    "(name contains 'maya_backup' or name contains 'aether_vault_snapshot') and trashed = false",
                    "UTF-8"
                )
                val fields = java.net.URLEncoder.encode(
                    "files(id,name,modifiedTime,size)",
                    "UTF-8"
                )
                val url = "https://www.googleapis.com/drive/v3/files?q=$query&fields=$fields&orderBy=modifiedTime+desc&pageSize=10"
                val json = executeGet(url, token) ?: return@withContext emptyList()
                val files = json.optJSONArray("files") ?: return@withContext emptyList()
                (0 until files.length()).mapNotNull { i ->
                    val obj = files.optJSONObject(i) ?: return@mapNotNull null
                    val id = obj.optString("id")
                    if (id.isBlank()) return@mapNotNull null
                    DriveSnapshotFile(
                        id = id,
                        name = obj.optString("name", "maya_backup.json"),
                        modifiedTime = obj.optString("modifiedTime", ""),
                        sizeBytes = obj.optString("size", "0").toLongOrNull() ?: 0L
                    )
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

    suspend fun uploadDriveEncryptedSnapshot(
        token: String,
        fileName: String,
        encryptedJsonContent: String
    ): DriveBackupResult = withContext(Dispatchers.IO) {
        try {
            val boundary = "maya_drive_boundary_${System.currentTimeMillis()}"
            val metadata = JSONObject().apply {
                put("name", fileName)
                put("mimeType", "application/json")
                put("description", "Maya Private Encrypted Backup")
            }.toString()

            val multipartBody = buildString {
                append("--$boundary\r\n")
                append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                append(metadata)
                append("\r\n--$boundary\r\n")
                append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                append(encryptedJsonContent)
                append("\r\n--$boundary--")
            }

            val req = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name")
                .addHeader("Authorization", "Bearer $token")
                .post(multipartBody.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext DriveBackupResult(
                        success = false,
                        fileName = fileName,
                        errorMessage = "Drive upload failed (${resp.code})"
                    )
                }
                val json = if (raw.isNotBlank()) JSONObject(raw) else JSONObject()
                DriveBackupResult(
                    success = true,
                    fileId = json.optString("id").takeIf { it.isNotBlank() },
                    fileName = json.optString("name", fileName)
                )
            }
        } catch (e: Exception) {
            DriveBackupResult(
                success = false,
                fileName = fileName,
                errorMessage = e.localizedMessage ?: "Failed to upload Drive snapshot."
            )
        }
    }

    suspend fun downloadDriveEncryptedSnapshot(
        token: String,
        fileId: String
    ): String? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun executeGet(url: String, token: String): JSONObject? {
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            return if (body.isNotBlank()) JSONObject(body) else null
        }
    }

    private fun executePost(url: String, token: String, jsonBody: String): Boolean {
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            return resp.isSuccessful
        }
    }

    companion object {
        val WORKSPACE_SCOPES = listOf(
            "https://www.googleapis.com/auth/calendar",
            "https://www.googleapis.com/auth/gmail.readonly",
            "https://www.googleapis.com/auth/gmail.send",
            "https://www.googleapis.com/auth/contacts.readonly",
            "https://www.googleapis.com/auth/tasks",
            "https://www.googleapis.com/auth/drive.file"
        )
    }
}
