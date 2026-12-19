package com.example.ultron

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.CalendarContract
import android.provider.AlarmClock
import java.util.Locale
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Safe Android-native equivalents for selected OpenUltron tools.
 * External actions are handed to Android's own apps for user review;
 * this class never sends email or creates events silently.
 */
object UltronAndroidTools {
    fun executeReadOnlyTool(context: Context, name: String): String {
        return when (name) {
            "get_current_time" ->
                "Current device time: " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
            "get_current_date" ->
                "Current device date: " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
            "get_battery_level" -> {
                val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) "Battery level: ${(level * 100) / scale}%"
                else "Battery level is currently unavailable."
            }
            else -> "That read-only tool is not available."
        }
    }

    fun handle(context: Context, text: String): String? {
        val trimmed = text.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        UltronTasks.handle(context, trimmed)?.let { return it }
        return try {
            when {
                lower == "show integrations" || lower == "list integrations" || lower == "what apps can you open" -> {
                    "App launch shortcuts: YouTube, Gmail, Maps, Chrome, Calendar, Photos, Play Store, Canva, Figma, Drive, Docs, Sheets, Slides, Notion, Trello, Slack, Teams, WhatsApp, Telegram, Instagram, Facebook, Messenger, Discord, Spotify, Zoom, Meet, Keep, OneNote, Word, Excel, PowerPoint, GitHub, Dropbox, OneDrive, Acrobat, Pinterest, Reddit, LinkedIn, Twitter, Classroom, Duolingo, Khan Academy, Coursera, Files, and CapCut.\nText handoff: say 'share text ...' to open Android's share panel. These are app launch/share integrations, not full account connections."
                }
                lower.startsWith("share text ") || lower.startsWith("share with apps ") || lower.startsWith("send to apps ") -> {
                    val payload = when {
                        lower.startsWith("share text ") -> trimmed.substringAfter("share text ").trim()
                        lower.startsWith("share with apps ") -> trimmed.substringAfter("share with apps ").trim()
                        else -> trimmed.substringAfter("send to apps ").trim()
                    }
                    if (payload.isBlank()) {
                        "Tell me what text you want to share. Example: share text My project brief."
                    } else {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, payload)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share with an app")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        "The Android share panel is open. Choose an app and review the content before sharing; ULTRON has not sent it."
                    }
                }
                lower.startsWith("draft email") || lower.startsWith("compose email") -> {
                    val recipient = Regex("(?i)\\bto\\s+([A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,})")
                        .find(trimmed)?.groupValues?.get(1).orEmpty()
                    val subject = Regex("(?i)\\bsubject\\s+(.+?)(?=\\s+body\\s+|$)")
                        .find(trimmed)?.groupValues?.get(1).orEmpty()
                    val body = Regex("(?i)\\bbody\\s+(.+)$")
                        .find(trimmed)?.groupValues?.get(1).orEmpty()
                    val mailUri = if (recipient.isBlank()) Uri.parse("mailto:")
                        else Uri.parse("mailto:$recipient")
                    val intent = Intent(Intent.ACTION_SENDTO, mailUri).apply {
                        if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
                        if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (intent.resolveActivity(context.packageManager) == null) {
                        "No email app is available on this phone."
                    } else {
                        context.startActivity(intent)
                        "Opened an email draft. Review the recipient and message in your email app; ULTRON has not sent anything."
                    }
                }
                lower.startsWith("add calendar event ") || lower.startsWith("create calendar event ") -> {
                    val title = trimmed.substringAfter("event", "").trim().ifBlank { "New event" }
                    val intent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                        .putExtra(CalendarContract.Events.TITLE, title)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (intent.resolveActivity(context.packageManager) == null) {
                        "No calendar app is available on this phone."
                    } else {
                        context.startActivity(intent)
                        "Opened a calendar event form for: $title. Check the date and time, then save it yourself."
                    }
                }
                lower.startsWith("set alarm for ") -> {
                    val timeText = trimmed.substringAfter("set alarm for ", "").trim()
                    val match = Regex("(?i)^(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?(?:\\s+label\\s+(.+))?$")
                        .matchEntire(timeText)
                    if (match == null) {
                        "Try: set alarm for 7:30 am label School."
                    } else {
                        var hour = match.groupValues[1].toIntOrNull() ?: -1
                        val minute = match.groupValues[2].toIntOrNull() ?: 0
                        val meridiem = match.groupValues[3].lowercase(Locale.ROOT)
                        val label = match.groupValues[4].ifBlank { "ULTRON alarm" }
                        if (minute !in 0..59 || hour !in 0..23 ||
                            (meridiem.isNotBlank() && hour !in 1..12)) {
                            "That alarm time doesn't look valid. Try: set alarm for 7:30 am."
                        } else {
                            if (meridiem == "pm" && hour < 12) hour += 12
                            if (meridiem == "am" && hour == 12) hour = 0
                            val intent = Intent(AlarmClock.ACTION_SET_ALARM)
                                .putExtra(AlarmClock.EXTRA_HOUR, hour)
                                .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                                .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                                .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            if (intent.resolveActivity(context.packageManager) == null) {
                                "No clock app that accepts alarms is available."
                            } else {
                                context.startActivity(intent)
                                "Opened the clock app to review your $label alarm."
                            }
                        }
                    }
                }
                lower.startsWith("directions to ") || lower.startsWith("navigate to ") -> {
                    val destination = trimmed.substringAfter(" to ", "").trim()
                    if (destination.isBlank()) "Tell me where you want directions to."
                    else {
                        val intent = Intent(Intent.ACTION_VIEW,
                            Uri.parse("google.navigation:q=" + Uri.encode(destination)))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        if (intent.resolveActivity(context.packageManager) == null) {
                            val web = Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(destination)))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(web)
                        } else context.startActivity(intent)
                        "Opening directions to $destination."
                    }
                }
                else -> null
            }
        } catch (_: Exception) {
            "I couldn't open that Android feature. Check that the relevant app is installed and try again."
        }
    }
}
