package com.example.util

import android.content.Context
import android.provider.ContactsContract
import com.example.data.security.KeystoreManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object ContactUtils {
    fun normalizeToE164(raw: String, defaultDialCode: String = "+91"): String {
        val trimmed = raw.trim()
        val digitsOnly = trimmed.filter { it.isDigit() }
        if (digitsOnly.isEmpty()) return ""
        return when {
            trimmed.startsWith("+") -> "+$digitsOnly"
            digitsOnly.length == 10 && defaultDialCode == "+91" -> "+91$digitsOnly"
            digitsOnly.startsWith("0") && digitsOnly.length == 11 -> "$defaultDialCode${digitsOnly.drop(1)}"
            else -> "$defaultDialCode$digitsOnly"
        }
    }

    /**
     * Reads device phone numbers ONLY after explicit user consent & READ_CONTACTS permission.
     * Immediately SHA-256 hashes each normalized E.164 number so raw phone numbers never leave the device.
     */
    fun readHashedPhoneNumbers(context: Context, defaultDialCode: String = "+91"): List<String> {
        val hashes = mutableSetOf<String>()
        runCatching {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,
                null,
                null
            )
            cursor?.use { c ->
                val idx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (c.moveToNext() && hashes.size < 500) {
                    if (idx >= 0) {
                        val raw = c.getString(idx) ?: continue
                        val e164 = normalizeToE164(raw, defaultDialCode)
                        if (e164.length >= 8) {
                            hashes.add(KeystoreManager.sha256Hex(e164))
                        }
                    }
                }
            }
        }
        return hashes.toList()
    }
}

object TimeUtils {
    fun isoNow(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun parseIso(iso: String): Date? {
        val cleaned = iso.replace(Regex("\\.(\\d{3})\\d+"), ".$1")
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(cleaned)
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    fun formatShortTime(iso: String): String {
        val date = parseIso(iso) ?: return ""
        val cal = Calendar.getInstance().apply { time = date }
        val now = Calendar.getInstance()
        val sameDay = cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val isYesterday = cal.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR)
        return when {
            sameDay -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
            isYesterday -> "Yesterday"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(date)
        }
    }

    fun formatClockOnly(iso: String): String {
        val date = parseIso(iso) ?: return ""
        return SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
    }

    fun formatRelative(iso: String): String {
        val date = parseIso(iso) ?: return ""
        val diffMs = (System.currentTimeMillis() - date.time).coerceAtLeast(0L)
        val mins = diffMs / 60_000L
        val hours = mins / 60L
        val days = hours / 24L
        return when {
            mins < 1 -> "Just now"
            mins < 60 -> "${mins}m ago"
            hours < 24 -> "${hours}h ago"
            else -> "${days}d ago"
        }
    }

    fun formatDuration(seconds: Int): String {
        val m = seconds / 60
        val s = seconds % 60
        return "%d:%02d".format(m, s)
    }

    fun formatDurationMs(ms: Int?): String {
        if (ms == null || ms <= 0) return "0:00"
        return formatDuration(ms / 1000)
    }
}
