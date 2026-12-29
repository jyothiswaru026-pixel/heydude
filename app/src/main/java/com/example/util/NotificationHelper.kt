package com.example.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object NotificationHelper {
    const val CHANNEL_MESSAGES = "heydude_messages"
    const val CHANNEL_GROUPS = "heydude_groups"
    const val CHANNEL_CALLS = "heydude_calls"
    const val CHANNEL_STATUS = "heydude_status"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = listOf(
            NotificationChannel(CHANNEL_MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Private one-to-one messages"
            },
            NotificationChannel(CHANNEL_GROUPS, "Group Messages", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Group chat messages and announcements"
            },
            NotificationChannel(CHANNEL_CALLS, "Voice & Video Calls", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Incoming voice and video calls"
            },
            NotificationChannel(CHANNEL_STATUS, "Status Updates", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Mentions and replies on 24-hour status updates"
            }
        )
        channels.forEach { mgr.createNotificationChannel(it) }
    }
}
