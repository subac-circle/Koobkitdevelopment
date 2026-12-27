package com.egerony.app.data.report

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Duration.Companion.hours

@Serializable
data class IssueMedia(val path: String, val kind: String = "image")

@Serializable
data class IssueReport(
    val id: String,
    @SerialName("user_name") val userName: String? = null,
    val title: String = "",
    val body: String = "",
    val media: List<IssueMedia> = emptyList(),
    @SerialName("app_version") val appVersion: String? = null,
    val device: String? = null,
    val status: String = "open",
    @SerialName("created_at") val createdAt: String? = null
)

/** One file chosen by the user, already prepared (images are shrunk to JPEG first). kind = "image" | "video". */
class ReportFile(val bytes: ByteArray, val kind: String, val ext: String)

/** "Report an Issue": text + up to 2 screenshots or 1 video. Staff read the reports (private bucket `issue-reports`). */
class ReportRepository(
    private val clientProvider: () -> SupabaseClient,
    private val currentUserId: () -> String?
) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun submit(title: String, body: String, files: List<ReportFile>, version: String, device: String) {
        val uid = currentUserId() ?: throw IllegalStateException("not signed in")
        val stamp = System.currentTimeMillis()
        val uploaded = files.mapIndexed { i, f ->
            val path = "$uid/${stamp}_$i.${f.ext}"
            client.storage.from("issue-reports").upload(path, f.bytes)
            path to f.kind
        }
        client.postgrest.rpc("issue_report_submit", buildJsonObject {
            put("p_title", title)
            put("p_body", body)
            put("p_media", buildJsonArray {
                uploaded.forEach { (path, kind) -> add(buildJsonObject { put("path", path); put("kind", kind) }) }
            })
            put("p_version", version)
            put("p_device", device)
        })
    }

    /** Staff only. status = null (all), "open" or "done". */
    suspend fun list(status: String? = null): List<IssueReport> =
        client.postgrest.rpc("issue_reports_list", buildJsonObject { if (status != null) put("p_status", status) })
            .decodeAs<List<IssueReport>>()

    suspend fun setDone(id: String, done: Boolean) {
        client.postgrest.rpc("issue_report_set_status", buildJsonObject { put("p_id", id); put("p_done", done) })
    }

    suspend fun bytes(path: String): ByteArray = client.storage.from("issue-reports").downloadAuthenticated(path)

    /** A link valid for one hour (used to play a video in the phone's player). */
    suspend fun signedUrl(path: String): String = client.storage.from("issue-reports").createSignedUrl(path, 1.hours)
}
