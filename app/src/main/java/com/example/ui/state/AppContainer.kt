package com.example.ui.state

import android.content.Context
import com.example.data.preferences.AppPreferences
import com.example.data.security.SessionStore
import com.example.data.supabase.MessagingRepository
import com.example.data.supabase.SupabaseAuthRepository
import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseRealtimeClient
import com.example.data.supabase.SupabaseStorageRepository
import com.example.util.NotificationHelper

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    init {
        NotificationHelper.ensureChannels(appContext)
    }

    val sessionStore = SessionStore(appContext)
    val preferences = AppPreferences(appContext)
    val supabaseClient = SupabaseClient(sessionStore)
    val authRepository = SupabaseAuthRepository(supabaseClient)
    val storageRepository = SupabaseStorageRepository(supabaseClient)
    val realtimeClient = SupabaseRealtimeClient(supabaseClient)
    val messagingRepository = MessagingRepository(supabaseClient, storageRepository)
}
