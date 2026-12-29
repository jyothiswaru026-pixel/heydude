package com.example.data.supabase

import com.example.data.config.SupabaseConfig
import com.example.data.model.AppResult
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class SupabaseStorageRepository(private val client: SupabaseClient) {

    suspend fun uploadBytes(
        bucket: String,
        objectPath: String,
        bytes: ByteArray,
        mimeType: String,
        upsert: Boolean = true
    ): AppResult<String> {
        val maxBytes = when (bucket) {
            "avatars" -> 5L * 1024 * 1024
            "voice-messages" -> 20L * 1024 * 1024
            "status-media" -> 30L * 1024 * 1024
            else -> 50L * 1024 * 1024
        }
        if (bytes.size > maxBytes) {
            return AppResult.Error("File exceeds the ${maxBytes / (1024 * 1024)} MB upload limit.")
        }
        val body = bytes.toRequestBody(mimeType.toMediaTypeOrNull())
        val headers = mapOf(
            "Content-Type" to mimeType,
            "x-upsert" to upsert.toString()
        )
        return when (val res = client.request(
            method = "POST",
            path = "/storage/v1/object/$bucket/$objectPath",
            rawBody = body,
            extraHeaders = headers,
            requireAuth = true
        )) {
            is AppResult.Success -> AppResult.Success(objectPath)
            is AppResult.Error -> res
        }
    }

    suspend fun createSignedUrl(
        bucket: String,
        objectPath: String,
        expiresInSeconds: Int = 3600
    ): AppResult<String> {
        if (objectPath.isBlank()) return AppResult.Error("Missing storage path")
        val payload = JSONObject().put("expiresIn", expiresInSeconds).toString()
        return when (val res = client.request(
            method = "POST",
            path = "/storage/v1/object/sign/$bucket/$objectPath",
            bodyJson = payload,
            requireAuth = true
        )) {
            is AppResult.Success -> {
                val signed = client.parseJsonObject(res.data)?.optString("signedURL", "").orEmpty()
                if (signed.isNotBlank()) {
                    val fullUrl = if (signed.startsWith("http")) signed else "${SupabaseConfig.url}/storage/v1$signed"
                    AppResult.Success(fullUrl)
                } else {
                    AppResult.Error("Could not generate signed URL")
                }
            }
            is AppResult.Error -> res
        }
    }
}
