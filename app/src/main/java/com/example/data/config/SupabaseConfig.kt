package com.example.data.config

import com.example.BuildConfig

object SupabaseConfig {
    val url: String
        get() = runCatching { BuildConfig.SUPABASE_URL }.getOrDefault("").trim().trimEnd('/')

    val anonKey: String
        get() = runCatching { BuildConfig.SUPABASE_ANON_KEY }.getOrDefault("").trim()

    val turnServerUrl: String
        get() = runCatching { BuildConfig.TURN_SERVER_URL }.getOrDefault("").trim()

    val isConfigured: Boolean
        get() = url.startsWith("https://") &&
            !url.contains("YOUR_PROJECT_REF") &&
            !url.contains("placeholder", ignoreCase = true) &&
            anonKey.isNotBlank() &&
            !anonKey.contains("YOUR_SUPABASE") &&
            !anonKey.startsWith("service_role", ignoreCase = true)

    val isTurnConfigured: Boolean
        get() = turnServerUrl.isNotBlank() &&
            !turnServerUrl.contains("YOUR_TURN_", ignoreCase = true) &&
            !turnServerUrl.contains("placeholder", ignoreCase = true)

    val realtimeWebSocketUrl: String
        get() {
            val base = url.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
            return "$base/realtime/v1/websocket?apikey=$anonKey&vsn=1.0.0"
        }

    val configStatusSummary: String
        get() = if (isConfigured) {
            "Connected to Supabase endpoint"
        } else {
            "Supabase credentials pending — set SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets"
        }
}
