package com.example.ultron

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Installed-app handoff catalogue. This launches apps only; it does not imply
 * that ULTRON is signed in to, or has API access to, those services.
 */
internal data class UltronAppLink(
    val name: String,
    val packageName: String,
    val category: String
)

internal object UltronIntegrationCatalog {
    val apps = listOf(
        UltronAppLink("Canva", "com.canva.editor", "Design"),
        UltronAppLink("Figma", "com.figma.mirror", "Design"),
        UltronAppLink("CapCut", "com.lemon.lvoverseas", "Design"),
        UltronAppLink("Google Drive", "com.google.android.apps.docs", "Documents"),
        UltronAppLink("Google Docs", "com.google.android.apps.docs.editors.docs", "Documents"),
        UltronAppLink("Google Sheets", "com.google.android.apps.docs.editors.sheets", "Documents"),
        UltronAppLink("Google Slides", "com.google.android.apps.docs.editors.slides", "Documents"),
        UltronAppLink("Microsoft Word", "com.microsoft.office.word", "Documents"),
        UltronAppLink("Microsoft Excel", "com.microsoft.office.excel", "Documents"),
        UltronAppLink("Microsoft PowerPoint", "com.microsoft.office.powerpoint", "Documents"),
        UltronAppLink("OneNote", "com.microsoft.office.onenote", "Documents"),
        UltronAppLink("Notion", "com.notion.id", "Productivity"),
        UltronAppLink("Trello", "com.trello", "Productivity"),
        UltronAppLink("Google Keep", "com.google.android.keep", "Productivity"),
        UltronAppLink("GitHub", "com.github.android", "Development"),
        UltronAppLink("Slack", "com.Slack", "Communication"),
        UltronAppLink("Microsoft Teams", "com.microsoft.teams", "Communication"),
        UltronAppLink("WhatsApp", "com.whatsapp", "Communication"),
        UltronAppLink("Telegram", "org.telegram.messenger", "Communication"),
        UltronAppLink("Discord", "com.discord", "Communication"),
        UltronAppLink("Zoom", "us.zoom.videomeetings", "Communication"),
        UltronAppLink("Google Meet", "com.google.android.apps.meetings", "Communication"),
        UltronAppLink("Gmail", "com.google.android.gm", "Communication"),
        UltronAppLink("Instagram", "com.instagram.android", "Social"),
        UltronAppLink("Facebook", "com.facebook.katana", "Social"),
        UltronAppLink("Messenger", "com.facebook.orca", "Social"),
        UltronAppLink("Pinterest", "com.pinterest", "Social"),
        UltronAppLink("Reddit", "com.reddit.frontpage", "Social"),
        UltronAppLink("LinkedIn", "com.linkedin.android", "Social"),
        UltronAppLink("X", "com.twitter.android", "Social"),
        UltronAppLink("Spotify", "com.spotify.music", "Media"),
        UltronAppLink("YouTube", "com.google.android.youtube", "Media"),
        UltronAppLink("Google Photos", "com.google.android.apps.photos", "Media"),
        UltronAppLink("Dropbox", "com.dropbox.android", "Files"),
        UltronAppLink("OneDrive", "com.microsoft.skydrive", "Files"),
        UltronAppLink("Adobe Acrobat", "com.adobe.reader", "Files"),
        UltronAppLink("Files by Google", "com.google.android.apps.nbu.files", "Files"),
        UltronAppLink("Google Classroom", "com.google.android.apps.classroom", "Learning"),
        UltronAppLink("Duolingo", "com.duolingo", "Learning"),
        UltronAppLink("Khan Academy", "org.khanacademy.android", "Learning"),
        UltronAppLink("Coursera", "org.coursera.android", "Learning"),
        UltronAppLink("Google Maps", "com.google.android.apps.maps", "Utilities"),
        UltronAppLink("Google Calendar", "com.google.android.calendar", "Utilities"),
        UltronAppLink("Chrome", "com.android.chrome", "Utilities"),
        UltronAppLink("Play Store", "com.android.vending", "Utilities")
    )

    fun isInstalled(context: Context, app: UltronAppLink): Boolean =
        context.packageManager.getLaunchIntentForPackage(app.packageName) != null

    fun launch(context: Context, app: UltronAppLink): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName) ?: return false
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareText(context: Context, text: String): Boolean {
        if (text.isBlank()) return false
        return try {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(send, "Share with an app")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareDocument(context: Context, uri: Uri, title: String): Boolean {
        return try {
            val mimeType = context.contentResolver.getType(uri) ?: "*/*"
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(send, "Share $title")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            true
        } catch (_: Exception) {
            false
        }
    }
}
