package com.egerony.app.data.media

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.storage.storage

/** Uploads small JPEGs to the public `user-media` bucket, inside the user's own folder. */
class MediaRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()

    /** Returns the public URL (with a cache-busting version) of the uploaded file. */
    suspend fun upload(fileName: String, bytes: ByteArray): String {
        val uid = client.auth.currentUserOrNull()?.id ?: error("Not authenticated")
        val path = "$uid/$fileName"
        val bucket = client.storage.from(BUCKET)
        bucket.upload(path, bytes) { upsert = true }
        return bucket.publicUrl(path) + "?v=" + System.currentTimeMillis()
    }

    private companion object {
        const val BUCKET = "user-media"
    }
}
