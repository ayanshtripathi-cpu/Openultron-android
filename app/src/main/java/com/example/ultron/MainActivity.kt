package com.example.ultron

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.BroadcastReceiver
import android.media.projection.MediaProjectionManager
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.media.AudioManager
import android.content.IntentFilter
import android.provider.Settings
import android.provider.ContactsContract
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) tts?.language = Locale("en", "IN")
        }
        val sharedImage = if (intent?.action == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        } else null
        setContent { UltronScreen(
            initialPrompt = (intent?.getCharSequenceExtra(Intent.EXTRA_TEXT)
                ?: intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT))?.toString(),
            initialImageUri = sharedImage,
            onSpeak = { reply ->
            val selected = getSharedPreferences("ultron_chat", MODE_PRIVATE).getString("voice_language", "en-IN") ?: "en-IN"
            val locale = when (selected) {
                "hi-IN" -> Locale("hi", "IN")
                "en-US" -> Locale.US
                else -> Locale("en", "IN")
            }
            tts?.language = locale
            tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "ultron_reply")
        }, onStopSpeak = { tts?.stop() }) }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun UltronScreen(initialPrompt: String?, initialImageUri: Uri?, onSpeak: (String) -> Unit, onStopSpeak: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ultron_chat", Context.MODE_PRIVATE) }
    val messages = remember {
        mutableStateListOf<String>().apply {
            prefs.getString("history", "")?.lines()?.filter { it.isNotBlank() }?.forEach { add(it) }
        }
    }
    var draft by remember { mutableStateOf(initialPrompt.orEmpty()) }
    var listening by remember { mutableStateOf(false) }
    var speechCancelRequested by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(if (initialPrompt.isNullOrBlank()) "READY" else "SHARED TEXT READY — REVIEW AND SEND") }
    var showSettings by remember { mutableStateOf(false) }
    var showIntegrations by remember { mutableStateOf(false) }
    var integrationShareText by remember { mutableStateOf("") }
    var lastPickedDocumentUri by remember { mutableStateOf<Uri?>(null) }
    var lastPickedDocumentName by remember { mutableStateOf("") }
    var showOfflineDataManager by remember { mutableStateOf(false) }
    val offlineMemoryItems = remember { mutableStateListOf<String>() }
    val offlineKnowledgeItems = remember { mutableStateListOf<String>() }
    var showLocalDownloadConfirm by remember { mutableStateOf(false) }
    var localDownloadProgress by remember { mutableStateOf<Int?>(null) }
    var localModelInstalled by remember { mutableStateOf(UltronLocalAi.isModelDownloaded(context)) }
    var localDownloadMessage by remember { mutableStateOf("") }
    var pendingCallNumber by remember { mutableStateOf<String?>(null) }
    var showCallReview by remember { mutableStateOf(false) }
    var screenCapturePending by remember { mutableStateOf(false) }

    val screenCaptureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        screenCapturePending = false
        if (result.resultCode == android.app.Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(context, UltronScreenCaptureService::class.java).apply {
                action = UltronScreenCaptureService.ACTION_CAPTURE
                putExtra(UltronScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(UltronScreenCaptureService.EXTRA_RESULT_DATA, result.data)
            }
            try {
                ContextCompat.startForegroundService(context, serviceIntent)
                status = "SCREEN CAPTURE APPROVED · READING ONE SNAPSHOT"
            } catch (error: Exception) {
                status = "SCREEN CAPTURE COULD NOT START: ${error.message ?: "unknown error"}"
            }
        } else {
            status = "SCREEN CAPTURE NOT APPROVED"
            messages.add("ULTRON: I need Android's screen-capture approval before I can read the screen.")
        }
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val extracted = intent?.getStringExtra(UltronScreenCaptureService.EXTRA_TEXT).orEmpty()
                if (extracted.isBlank()) return
                messages.add("ULTRON: Screen snapshot received. Review the extracted text below, then press Send if you want an AI explanation.")
                draft = "Explain what is shown on my screen. Here is the text ULTRON could read:\\n" + extracted
                status = "SCREEN READ LOCALLY · REVIEW AND SEND"
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, android.content.IntentFilter(UltronScreenCaptureService.ACTION_RESULT),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { context.unregisterReceiver(receiver) }
    }

    LaunchedEffect(initialImageUri) {
        val imageUri = initialImageUri ?: return@LaunchedEffect
        status = "READING SHARED IMAGE LOCALLY…"
        try {
            val input = com.google.mlkit.vision.common.InputImage.fromFilePath(context, imageUri)
            val recognizer = com.google.mlkit.vision.text.TextRecognition.getClient(
                com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
            )
            recognizer.process(input)
                .addOnSuccessListener { result ->
                    val extracted = result.text.take(10000)
                    if (extracted.isBlank()) {
                        messages.add("ULTRON: No readable text was detected in that image.")
                        status = "IMAGE RECEIVED · NO TEXT DETECTED"
                    } else {
                        draft = "Read and explain this shared screenshot or image:\n" + extracted
                        messages.add("ULTRON: Image text extracted locally. Review the draft, then press Send if you want me to explain it.")
                        status = "IMAGE OCR READY · LOCAL ONLY · REVIEW AND SEND"
                    }
                    recognizer.close()
                }
                .addOnFailureListener {
                    messages.add("ULTRON: Image reading failed. Try sharing a clearer screenshot.")
                    status = "IMAGE OCR FAILED"
                    recognizer.close()
                }
        } catch (_: Exception) {
            messages.add("ULTRON: I could not open the shared image.")
            status = "IMAGE OPEN FAILED"
        }
    }

    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val contactUri = result.data?.data
            val number = contactUri?.let { uri ->
                try {
                    context.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
                } catch (_: Exception) { null }
            }
            val digits = number.orEmpty().filter { it.isDigit() }
            if (digits.length in 7..15) {
                pendingCallNumber = number!!.filter { it.isDigit() || it == '+' }
                showCallReview = true
                status = "CALL READY · REVIEW BEFORE DIALING"
            } else status = "NO VALID PHONE NUMBER FOUND FOR THAT CONTACT"
        }
    }

    val textFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            lastPickedDocumentUri = uri
            lastPickedDocumentName = uri.lastPathSegment?.substringAfterLast('/')?.take(100) ?: "Selected document"
            try {
                val preview = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                    val buffer = CharArray(12000)
                    val count = reader.read(buffer)
                    if (count > 0) String(buffer, 0, count) else ""
                }.orEmpty()
                messages.add("ULTRON: File preview (local only; not sent to AI):\n" +
                    if (preview.isBlank()) "The selected file is empty or could not be read as text."
                    else preview)
                val indexed = UltronKnowledge.indexText(
                    context,
                    uri.lastPathSegment?.substringAfterLast('/')?.take(120) ?: "Saved text",
                    preview
                )
                status = if (indexed) "FILE SAVED TO OFFLINE KNOWLEDGE · LOCAL ONLY"
                    else "FILE PREVIEW READY · NOT INDEXED"
            } catch (_: Exception) {
                messages.add("ULTRON: I couldn't read that text file.")
                status = "FILE READ FAILED"
            }
        }
    }

    fun saveHistory() {
        val persistable = messages.filter(::shouldPersistChatMessage).takeLast(80)
        prefs.edit().putString("history", persistable.joinToString("\n")).apply()
    }
    fun replyTo(text: String) {
        val lowerCommand = text.lowercase(Locale.ROOT).trim()
            .replace(Regex("[^a-z0-9 ]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val screenCommand = lowerCommand
            .removePrefix("hey ")
            .removePrefix("hi ")
            .removePrefix("okay ")
            .removePrefix("ok ")
            .removePrefix("please ")
            .removePrefix("ultron ")
            .trim()
        if (lowerCommand in setOf("stop seeing my screen", "stop screen view", "stop screen capture") ||
            screenCommand in setOf("stop seeing my screen", "stop screen view", "stop screen capture")) {
            screenCapturePending = false
            messages.add("YOU: $text")
            messages.add("ULTRON: Screen reading is one snapshot at a time. There is no ongoing screen capture to stop.")
            status = "SCREEN VIEW INACTIVE"
            return
        }
        if (screenCommand in setOf(
                "see my screen", "look at my screen", "read my screen", "read this screen",
                "what am i looking at", "what is on my screen", "explain this screen",
                "can you see my screen", "see whats on my screen", "read whats on screen",
                "look at this screen", "read the screen", "check my screen"
            )) {
            messages.add("YOU: $text")
            if (screenCapturePending) {
                messages.add("ULTRON: The Android permission prompt is already open.")
                return
            }
            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            screenCapturePending = true
            status = "WAITING FOR ANDROID SCREEN-CAPTURE APPROVAL"
            messages.add("ULTRON: Approve Android's screen-sharing prompt, then switch to the app you want me to read. I'll capture one snapshot after a short pause, then stop.")
            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
            return
        }
        val callMatch = Regex("(?i)^(?:call|dial)\\s+(.+)$").matchEntire(text.trim())
        if (callMatch != null) {
            val target = callMatch.groupValues[1].trim()
            val digits = target.filter { it.isDigit() }
            val looksLikeNumber = target.all { it.isDigit() || it in "+()- ." } && digits.length in 7..15
            messages.add("YOU: $text")
            if (looksLikeNumber) {
                pendingCallNumber = target.filter { it.isDigit() || it == '+' }
                showCallReview = true
                status = "CALL READY · REVIEW BEFORE DIALING"
                messages.add("ULTRON: I found a phone number. Review it before opening the dialler.")
            } else {
                contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                messages.add("ULTRON: Choose the contact you mean. I'll show the number for review before opening the dialler.")
                status = "CHOOSE A CONTACT"
            }
            saveHistory()
            return
        }

        val lower = text.lowercase(Locale.getDefault()).trim()
        val savedMemories = prefs.getStringSet("memories", emptySet())?.toMutableSet() ?: mutableSetOf()
        if (lower == "read clipboard" || lower == "show clipboard") {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clipText = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            messages.add("YOU: $text")
            messages.add(if (clipText.isBlank()) "ULTRON: The clipboard is empty."
                else "ULTRON: Clipboard preview (local only; not saved or sent to AI):\n" + clipText.take(4000))
            status = "CLIPBOARD PREVIEW · LOCAL ONLY"
            return
        }
        val reply = UltronAndroidTools.handle(context, text) ?: when {
            lower.startsWith("search for ") || lower.startsWith("search ") || lower.startsWith("google ") -> {
                val query = when {
                    lower.startsWith("search for ") -> text.substring(11).trim()
                    lower.startsWith("search ") -> text.substring(7).trim()
                    else -> text.substring(7).trim()
                }
                if (query.isBlank()) "Tell me what you want me to search for."
                else {
                    val url = "https://www.google.com/search?q=" + Uri.encode(query)
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Opening a web search for: $query"
                }
            }
            "weather" in lower -> {
                val query = if ("weather" in lower && lower.length > 7) text else "weather"
                val url = "https://www.google.com/search?q=" + Uri.encode(query)
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Opening the latest weather information in your browser."
            }
            lower.startsWith("open ") -> {
                val appName = lower.removePrefix("open ").trim()
                val app = when {
                    "youtube" in appName -> "com.google.android.youtube"
                    "gmail" in appName || "mail" == appName -> "com.google.android.gm"
                    "maps" in appName || "google maps" in appName -> "com.google.android.apps.maps"
                    "chrome" in appName || "browser" in appName || "internet" in appName -> "com.android.chrome"
                    "calendar" in appName -> "com.google.android.calendar"
                    "photos" in appName -> "com.google.android.apps.photos"
                    "play store" in appName -> "com.android.vending"
                    "canva" in appName -> "com.canva.editor"
                    "figma" in appName -> "com.figma.mirror"
                    "google drive" in appName || appName == "drive" -> "com.google.android.apps.docs"
                    "google docs" in appName || appName == "docs" -> "com.google.android.apps.docs.editors.docs"
                    "google sheets" in appName || appName == "sheets" -> "com.google.android.apps.docs.editors.sheets"
                    "google slides" in appName || appName == "slides" -> "com.google.android.apps.docs.editors.slides"
                    "notion" in appName -> "com.notion.id"
                    "trello" in appName -> "com.trello"
                    "slack" in appName -> "com.Slack"
                    "teams" in appName || "microsoft teams" in appName -> "com.microsoft.teams"
                    "whatsapp" in appName -> "com.whatsapp"
                    "telegram" in appName -> "org.telegram.messenger"
                    "instagram" in appName -> "com.instagram.android"
                    "facebook" in appName -> "com.facebook.katana"
                    "messenger" in appName -> "com.facebook.orca"
                    "discord" in appName -> "com.discord"
                    "spotify" in appName -> "com.spotify.music"
                    "zoom" in appName -> "us.zoom.videomeetings"
                    "google meet" in appName || appName == "meet" -> "com.google.android.apps.meetings"
                    "keep" in appName || "google keep" in appName -> "com.google.android.keep"
                    "onenote" in appName || "one note" in appName -> "com.microsoft.office.onenote"
                    "word" in appName -> "com.microsoft.office.word"
                    "excel" in appName -> "com.microsoft.office.excel"
                    "powerpoint" in appName || "power point" in appName -> "com.microsoft.office.powerpoint"
                    "github" in appName -> "com.github.android"
                    "dropbox" in appName -> "com.dropbox.android"
                    "onedrive" in appName || "one drive" in appName -> "com.microsoft.skydrive"
                    "acrobat" in appName || "adobe reader" in appName -> "com.adobe.reader"
                    "pinterest" in appName -> "com.pinterest"
                    "reddit" in appName -> "com.reddit.frontpage"
                    "linkedin" in appName -> "com.linkedin.android"
                    "x app" == appName || appName == "twitter" -> "com.twitter.android"
                    "classroom" in appName -> "com.google.android.apps.classroom"
                    "duolingo" in appName -> "com.duolingo"
                    "khan academy" in appName -> "org.khanacademy.android"
                    "coursera" in appName -> "org.coursera.android"
                    "files" in appName -> "com.google.android.apps.nbu.files"
                    "capcut" in appName -> "com.lemon.lvoverseas"
                    else -> null
                }
                when {
                    "settings" in appName -> {
                        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        "Opening Android Settings."
                    }
                    app != null -> {
                        val launch = context.packageManager.getLaunchIntentForPackage(app)
                        if (launch != null) {
                            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            "Opening $appName."
                        } else "I couldn't find $appName on this phone."
                    }
                    else -> "I don't have an app shortcut for $appName yet. Try YouTube, Gmail, Maps, Chrome, Calendar, Photos, Play Store, Canva, Figma, Drive, Docs, Sheets, Slides, Notion, Trello, Slack, Teams, WhatsApp, Telegram, Instagram, Facebook, Messenger, Discord, Spotify, Zoom, Meet, Keep, OneNote, Word, Excel, PowerPoint, GitHub, Dropbox, OneDrive, Acrobat, Pinterest, Reddit, LinkedIn, Twitter, Classroom, Duolingo, Khan Academy, Coursera, Files, or Settings."
                }
            }
            "volume up" in lower || "increase volume" in lower -> {
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                "Increasing media volume."
            }
            "volume down" in lower || "decrease volume" in lower -> {
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                "Decreasing media volume."
            }
            "mute volume" in lower || "mute audio" in lower -> {
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                "Media audio muted."
            }
            "unmute volume" in lower || "unmute audio" in lower -> {
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                "Media audio unmuted."
            }
            "battery" in lower || "battery level" in lower -> {
                val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) "Your battery is at ${(level * 100) / scale}%."
                else "I couldn't read the battery level right now."
            }
            lower.startsWith("remember ") || lower.startsWith("remember that ") -> {
                val remainder = text.dropWhile { !it.isWhitespace() }.trim()
                val item = (if (remainder.startsWith("that", ignoreCase = true)) remainder.drop(4).trim() else remainder).trimEnd('.', ' ')
                if (item.isBlank()) "Tell me what you want me to remember."
                else {
                    savedMemories.add(item)
                    prefs.edit().putStringSet("memories", savedMemories).apply()
                    "I'll remember that: $item"
                }
            }
            "what do you remember" in lower || "show my memories" in lower -> {
                if (savedMemories.isEmpty()) "I don't have any saved memories yet. Say: remember that ... "
                else "Here is what I remember:\n" + savedMemories.take(20).joinToString("\n") { "• $it" }
            }
            "forget all memories" in lower || "clear my memory" in lower -> {
                prefs.edit().remove("memories").apply()
                "Your saved local memories have been cleared."
            }
            lower == "language hindi" || lower == "switch to hindi" -> {
                prefs.edit().putString("voice_language", "hi-IN").apply()
                "Voice input and speech language set to Hindi. Speech availability depends on the voices installed on your phone."
            }
            lower == "language english" || lower == "switch to english" -> {
                prefs.edit().putString("voice_language", "en-IN").apply()
                "Voice input and speech language set to English India."
            }
            lower == "read file" || lower == "open text file" || lower == "choose text file" -> {
                textFilePicker.launch(arrayOf("text/plain", "text/markdown", "text/csv"))
                "Choose a text file. ULTRON will show a local preview and won't send its contents to AI automatically."
            }
            lower.startsWith("remind me in ") -> {
                val match = Regex("(?i)^remind me in (\\d+) (minute|minutes|hour|hours) to (.+)$").matchEntire(text.trim())
                if (match == null) {
                    "Use this format: remind me in 10 minutes to take a break."
                } else {
                    val amount = match.groupValues[1].toLongOrNull() ?: 0L
                    val unit = match.groupValues[2].lowercase(Locale.ROOT)
                    val reminderText = match.groupValues[3].trim()
                    val multiplier = if (unit.startsWith("hour")) 60L * 60L * 1000L else 60L * 1000L
                    if (amount !in 1..720 || reminderText.isBlank()) {
                        "Choose a reminder between 1 minute and 12 hours, and include what I should remind you about."
                    } else {
                        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                        val reminderIntent = Intent(context, ReminderReceiver::class.java).putExtra("message", reminderText)
                        val requestCode = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
                        val pending = PendingIntent.getBroadcast(context, requestCode, reminderIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + amount * multiplier, pending)
                        "Reminder scheduled: $reminderText. Android may deliver it a little later to save battery."
                    }
                }
            }
            "time" in lower -> "The time is " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
            "date" in lower || "today" in lower -> "Today is " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
            "hello" in lower || lower == "hi" || lower.startsWith("hey") -> "Hello. ULTRON is online and ready."
            "help" in lower -> "I can search the web, open supported apps, control media volume, check battery level, tell you the time and date, save and recall local memories, speak replies, create reminders, switch voice language, open email drafts and calendar event forms, set alarms, open map directions, read a text file locally, preview clipboard text without saving or sending it to AI, and prepare phone calls for review. Try: call +1 555 123 4567, search for space news, open YouTube, draft email to someone@example.com subject Hello body Hi there, add calendar event Science project, set alarm for 7:30 am, or directions to the library."
            else -> "__AI_REQUEST__"
        }
        if (reply == "__AI_REQUEST__") {
            messages.add("YOU: $text")
            messages.add("ULTRON: Thinking…")
            saveHistory()
            status = "THINKING…"
            val priorHistory = messages.dropLast(2).filter(::shouldIncludeInAiHistory).takeLast(10).toList()
            val includeMemories = prefs.getBoolean("share_memories_with_ai", false)
            val queryTerms = text.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+"))
                .filter { it.length > 2 }.toSet()
            val relevantMemories = if (includeMemories) {
                savedMemories.map { memory ->
                    memory to memory.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+"))
                        .count { it.length > 2 && it in queryTerms }
                }.filter { it.second > 0 }.sortedByDescending { it.second }.take(5).map { it.first }
            } else emptyList()
            val promptForAi = if (relevantMemories.isNotEmpty()) {
                "Relevant saved memories (use only when helpful):\n" +
                    relevantMemories.joinToString("\n") { "- $it" } +
                    "\n\nUser request: $text"
            } else text
            status = if (relevantMemories.isEmpty()) "THINKING…" else "THINKING · ${relevantMemories.size} MEMORIES SHARED"
            Thread {
                val answer = UltronAiGateway.askWithFallback(context, promptForAi, priorHistory)
                Handler(Looper.getMainLooper()).post {
                    messages.add("ULTRON: $answer")
                    saveHistory()
                    onSpeak(answer)
                    status = "READY"
                }
            }.start()
            return
        }
        messages.add("YOU: $text")
        messages.add("ULTRON: $reply")
        saveHistory()
        onSpeak(reply)
        status = "READY"
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) status = "MICROPHONE PERMISSION GRANTED — TAP MIC AGAIN"
        else status = "MICROPHONE PERMISSION DENIED"
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) status = "NOTIFICATIONS DISABLED — REMINDERS MAY NOT APPEAR"
    }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val speechRecognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    DisposableEffect(speechRecognizer) {
        onDispose { speechRecognizer?.destroy() }
    }

    fun startListening() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (speechRecognizer == null) { status = "SPEECH RECOGNITION UNAVAILABLE"; return }
        speechCancelRequested = false
        listening = true
        status = "LISTENING…"
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) {
                listening = false
                if (!speechCancelRequested) status = "VOICE INPUT FAILED — TRY AGAIN"
            }
            override fun onResults(results: Bundle?) {
                listening = false
                if (speechCancelRequested) return
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spoken.isNullOrBlank()) replyTo(spoken) else status = "DIDN'T CATCH THAT"
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.getString("voice_language", "en-IN") ?: "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        speechRecognizer.startListening(intent)
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFFFF4545), background = Color(0xFF090909), surface = Color(0xFF171717)
    )) {
        if (showCallReview) {
            val number = pendingCallNumber.orEmpty()
            AlertDialog(
                onDismissRequest = { showCallReview = false; pendingCallNumber = null },
                title = { Text("ULTRON CALL") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("NORMAL PHONE CALL", color = Color(0xFFFF9999), fontWeight = FontWeight.Bold)
                        Text("Number to dial: $number")
                        Text("Method: Android phone dialler. Nothing is called until you confirm in the dialler.")
                        Divider()
                        Text("AI INTERNET CALL", color = Color(0xFFFF9999), fontWeight = FontWeight.Bold)
                        Text("Not connected yet. Live AI calling needs a real-time voice service and secure backend; this option is unavailable until that connection is implemented.")
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
                        showCallReview = false
                        pendingCallNumber = null
                        try {
                            context.startActivity(dialIntent)
                            status = "ANDROID DIALLER OPENED · CONFIRM THERE"
                        } catch (_: Exception) {
                            status = "NO PHONE DIALLER AVAILABLE"
                        }
                    }) { Text("REVIEW IN DIALLER") }
                },
                dismissButton = {
                    TextButton(onClick = { showCallReview = false; pendingCallNumber = null }) { Text("CANCEL") }
                }
            )
        }
        if (showLocalDownloadConfirm) {
            AlertDialog(
                onDismissRequest = { showLocalDownloadConfirm = false },
                title = { Text("DOWNLOAD ULTRON LOCAL AI?") },
                text = { Text("ULTRON checks the existing Qwen3-0.6B model and verifies its integrity. If it is missing or damaged, it downloads a fresh copy (about 614 MB) into private app storage. Use Wi-Fi and ensure enough free storage. Speed and compatibility depend on your phone.") },
                confirmButton = {
                    TextButton(onClick = {
                        showLocalDownloadConfirm = false
                        localDownloadProgress = 0
                        localDownloadMessage = ""
                        UltronLocalAi.downloadModel(context,
                            onProgress = { localDownloadProgress = it },
                            onComplete = { file, error ->
                                localDownloadProgress = null
                                localModelInstalled = file != null
                                localDownloadMessage = if (file != null) "Local model downloaded and integrity-checked." else (error ?: "Model download failed.")
                                status = if (file != null) "LOCAL MODEL READY · AI AVAILABLE OFFLINE" else "LOCAL MODEL DOWNLOAD FAILED"
                            }
                        )
                    }) { Text("DOWNLOAD MODEL") }
                },
                dismissButton = { TextButton(onClick = { showLocalDownloadConfirm = false }) { Text("NOT NOW") } }
            )
        }

        if (showOfflineDataManager) {
            AlertDialog(
                onDismissRequest = { showOfflineDataManager = false },
                title = { Text("OFFLINE DATA MANAGER") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("Saved memories · ${offlineMemoryItems.size}", color = Color(0xFFFF9999), fontWeight = FontWeight.Bold)
                        if (offlineMemoryItems.isEmpty()) Text("No saved memories.")
                        offlineMemoryItems.take(12).forEach { item ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(item, modifier = Modifier.weight(1f), fontSize = 11.sp, color = Color.White)
                                TextButton(onClick = {
                                    val updated = prefs.getStringSet("memories", emptySet())?.toMutableSet() ?: mutableSetOf()
                                    updated.remove(item)
                                    prefs.edit().putStringSet("memories", updated).apply()
                                    offlineMemoryItems.remove(item)
                                    status = "MEMORY DELETED · LOCAL ONLY"
                                }) { Text("DELETE", color = Color(0xFFFF9999)) }
                            }
                        }
                        if (offlineMemoryItems.isNotEmpty()) {
                            TextButton(onClick = {
                                prefs.edit().remove("memories").apply()
                                offlineMemoryItems.clear()
                                status = "ALL SAVED MEMORIES CLEARED"
                            }) { Text("CLEAR ALL MEMORIES") }
                        }
                        Divider()
                        Text("Offline knowledge files · ${offlineKnowledgeItems.size}", color = Color(0xFFFF9999), fontWeight = FontWeight.Bold)
                        if (offlineKnowledgeItems.isEmpty()) Text("No text files saved.")
                        offlineKnowledgeItems.forEach { title ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(title, modifier = Modifier.weight(1f), fontSize = 11.sp, color = Color.White)
                                TextButton(onClick = {
                                    if (UltronKnowledge.removeDocument(context, title)) {
                                        offlineKnowledgeItems.remove(title)
                                        status = "OFFLINE FILE REMOVED"
                                    }
                                }) { Text("DELETE", color = Color(0xFFFF9999)) }
                            }
                        }
                        if (offlineKnowledgeItems.isNotEmpty()) {
                            TextButton(onClick = {
                                UltronKnowledge.clearDocuments(context)
                                offlineKnowledgeItems.clear()
                                status = "OFFLINE KNOWLEDGE CLEARED"
                            }) { Text("CLEAR ALL OFFLINE FILES") }
                        }
                        Text("All data shown here stays in ULTRON's private app storage.", fontSize = 10.sp, color = Color.LightGray)
                    }
                },
                confirmButton = { TextButton(onClick = { showOfflineDataManager = false }) { Text("DONE") } }
            )
        }

        if (showIntegrations) {
            AlertDialog(
                onDismissRequest = { showIntegrations = false },
                title = { Text("ULTRON · INTEGRATIONS") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Open an installed app or pass text through Android's share panel. These are app handoffs, not account/API connections.", fontSize = 11.sp, color = Color.LightGray)
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(UltronIntegrationCatalog.apps) { app ->
                                val installed = UltronIntegrationCatalog.isInstalled(context, app)
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable(enabled = installed) {
                                            val opened = UltronIntegrationCatalog.launch(context, app)
                                            status = if (opened) "OPENED ${app.name.uppercase(Locale.ROOT)}" else "COULD NOT OPEN ${app.name.uppercase(Locale.ROOT)}"
                                            if (opened) showIntegrations = false
                                        }
                                        .padding(vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(app.name, color = Color.White, fontSize = 13.sp)
                                        Text(app.category, color = Color.LightGray, fontSize = 10.sp)
                                    }
                                    Text(if (installed) "OPEN" else "NOT INSTALLED",
                                        color = if (installed) Color(0xFFFF9999) else Color.Gray, fontSize = 9.sp)
                                }
                                Divider(color = Color(0xFF333333))
                            }
                        }
                        if (lastPickedDocumentUri != null) {
                            OutlinedButton(
                                onClick = {
                                    val shared = UltronIntegrationCatalog.shareDocument(
                                        context, lastPickedDocumentUri!!, lastPickedDocumentName
                                    )
                                    status = if (shared) "DOCUMENT SHARE PANEL OPEN · REVIEW BEFORE SENDING" else "DOCUMENT SHARE FAILED"
                                    if (shared) showIntegrations = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("SHARE LAST SELECTED FILE · ${lastPickedDocumentName.take(24)}") }
                        }
                        OutlinedTextField(
                            value = integrationShareText,
                            onValueChange = { integrationShareText = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Text to share") },
                            placeholder = { Text("Write a brief or notes…") },
                            minLines = 2,
                            maxLines = 4
                        )
                        OutlinedButton(
                            onClick = {
                                val shared = UltronIntegrationCatalog.shareText(context, integrationShareText)
                                status = if (shared) "SHARE PANEL OPEN · REVIEW BEFORE SENDING" else "SHARE PANEL COULD NOT OPEN"
                                if (shared) showIntegrations = false
                            },
                            enabled = integrationShareText.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("OPEN ANDROID SHARE PANEL") }
                        Text("ULTRON will not send anything automatically. Choose the destination and confirm there.", fontSize = 10.sp, color = Color.LightGray)
                    }
                },
                confirmButton = { TextButton(onClick = { showIntegrations = false }) { Text("DONE") } }
            )
        }

        if (showSettings) {
            var selectedProvider by remember { mutableStateOf(AiProvider.OPENAI) }
            var providerMenu by remember { mutableStateOf(false) }
            var endpointDraft by remember { mutableStateOf(UltronAiGateway.getProfile(context, AiProvider.OPENAI)?.endpoint ?: AiProvider.OPENAI.endpoint) }
            var modelDraft by remember { mutableStateOf(UltronAiGateway.getProfile(context, AiProvider.OPENAI)?.model ?: AiProvider.OPENAI.model) }
            var keyDraft by remember { mutableStateOf(UltronAiGateway.getProfile(context, AiProvider.OPENAI)?.apiKey ?: "") }
            var availableModels by remember { mutableStateOf(emptyList<String>()) }
            var modelsMenuExpanded by remember { mutableStateOf(false) }
            var loadingModels by remember { mutableStateOf(false) }
            var includeMemories by remember { mutableStateOf(prefs.getBoolean("share_memories_with_ai", false)) }
            AlertDialog(
                onDismissRequest = { showSettings = false },
                title = { Text("AI BRAIN · PROVIDERS") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Choose a provider. Add its own model ID and key. ULTRON tries configured providers in order and falls back if one fails. Keys are encrypted on this phone.", fontSize = 12.sp)
                        Text("ON-DEVICE AI · NO API KEY", color = Color(0xFFFF9999), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text("Qwen3-0.6B is an optional local model. It is about 614 MB and can answer offline after download.", fontSize = 11.sp, color = Color.LightGray)
                        Button(onClick = { if (localModelInstalled) status = "LOCAL MODEL INSTALLED · SEND A MESSAGE TO USE IT" else showLocalDownloadConfirm = true }, enabled = localDownloadProgress == null, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7A2020))) {
                            Text(if (localModelInstalled) "LOCAL MODEL INSTALLED" else "DOWNLOAD LOCAL MODEL · 614 MB")
                        }
                        OutlinedButton(
                            onClick = { showLocalDownloadConfirm = true },
                            enabled = localDownloadProgress == null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("VERIFY / REPAIR LOCAL MODEL")
                        }
                        OutlinedButton(
                            onClick = {
                                if (!localModelInstalled) {
                                    localDownloadMessage = "Download and verify the 614 MB model first."
                                } else {
                                    localDownloadMessage = "Running a local inference check…"
                                    Thread {
                                        val outcome = try {
                                            UltronLocalAi.ask(context, "Reply with exactly: LOCAL MODEL READY")
                                        } catch (error: Exception) {
                                            "Local inference failed: " + (error.message ?: "unknown error")
                                        }
                                        Handler(Looper.getMainLooper()).post {
                                            localDownloadMessage = outcome.take(500)
                                            status = if (outcome.contains("LOCAL MODEL READY", ignoreCase = true))
                                                "LOCAL MODEL INFERENCE TEST PASSED"
                                            else "LOCAL MODEL TEST NEEDS ATTENTION"
                                        }
                                    }.start()
                                }
                            },
                            enabled = localDownloadProgress == null,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("TEST LOCAL MODEL NOW") }
                        localDownloadProgress?.let { percent ->
                            LinearProgressIndicator(progress = percent / 100f, modifier = Modifier.fillMaxWidth())
                            Text("Downloading local model · $percent%", fontSize = 11.sp, color = Color.LightGray)
                        }
                        if (localDownloadMessage.isNotBlank()) Text(localDownloadMessage, fontSize = 11.sp, color = Color.LightGray)
                        Box {
                            OutlinedButton(onClick = { providerMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(selectedProvider.label)
                            }
                            DropdownMenu(expanded = providerMenu, onDismissRequest = { providerMenu = false }) {
                                AiProvider.values().forEach { provider ->
                                    DropdownMenuItem(text = { Text(provider.label) }, onClick = {
                                        selectedProvider = provider
                                        val saved = UltronAiGateway.getProfile(context, provider)
                                        endpointDraft = saved?.endpoint ?: provider.endpoint
                                        modelDraft = saved?.model ?: provider.model
                                        keyDraft = saved?.apiKey ?: ""
                                        availableModels = emptyList()
                                        providerMenu = false
                                    })
                                }
                            }
                        }
                        OutlinedTextField(value = endpointDraft, onValueChange = { endpointDraft = it }, label = { Text("API base URL") }, singleLine = true)
                        OutlinedTextField(value = modelDraft, onValueChange = { modelDraft = it }, label = { Text("Exact model ID") }, singleLine = true)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(enabled = !loadingModels, onClick = {
                                loadingModels = true
                                val profile = AiProfile(selectedProvider, endpointDraft.trim(), modelDraft.trim(), keyDraft.trim())
                                Thread {
                                    try {
                                        val found = UltronAiGateway.fetchModels(profile)
                                        Handler(Looper.getMainLooper()).post {
                                            availableModels = found
                                            loadingModels = false
                                            status = if (found.isEmpty()) "NO MODELS RETURNED BY PROVIDER" else "LOADED ${found.size} MODELS"
                                            modelsMenuExpanded = found.isNotEmpty()
                                        }
                                    } catch (e: Exception) {
                                        Handler(Looper.getMainLooper()).post {
                                            loadingModels = false
                                            status = "MODEL DISCOVERY FAILED · ${e.message?.take(55) ?: "CHECK PROVIDER SETTINGS"}"
                                        }
                                    }
                                }.start()
                            }) { Text(if (loadingModels) "LOADING…" else "LOAD MODELS") }
                            Box {
                                TextButton(enabled = availableModels.isNotEmpty(), onClick = { modelsMenuExpanded = true }) {
                                    Text("CHOOSE MODEL")
                                }
                                DropdownMenu(expanded = modelsMenuExpanded, onDismissRequest = { modelsMenuExpanded = false }) {
                                    availableModels.take(30).forEach { modelId ->
                                        DropdownMenuItem(text = { Text(modelId) }, onClick = {
                                            modelDraft = modelId
                                            modelsMenuExpanded = false
                                        })
                                    }
                                }
                            }
                        }
                        OutlinedTextField(value = keyDraft, onValueChange = { keyDraft = it }, label = { Text("Provider API key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)

                        OutlinedButton(onClick = {
                            offlineMemoryItems.clear()
                            offlineMemoryItems.addAll((prefs.getStringSet("memories", emptySet()) ?: emptySet()).sorted())
                            offlineKnowledgeItems.clear()
                            offlineKnowledgeItems.addAll(UltronKnowledge.listTitles(context))
                            showSettings = false
                            showOfflineDataManager = true
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text("MANAGE OFFLINE MEMORIES & FILES")
                        }
                        Text("Configured fallback order: " + (UltronAiGateway.configuredProviders(context).joinToString(" → ") { it.label }.ifBlank { "none yet" }), fontSize = 11.sp, color = Color.LightGray)
                        Text("Agent runtime: Simple · Orchestrator · Reason + check · Deep research · Morning digest · Scheduled monitor · Persistent workflow · Code assistant", fontSize = 10.sp, color = Color.LightGray)
                        Text(UltronAgentRuntime.recentTraceSummary(context), fontSize = 10.sp, color = Color.LightGray)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Include relevant saved memories", fontSize = 12.sp, color = Color.White)
                                Text("Off by default. When enabled, matching memories are sent with AI requests.", fontSize = 10.sp, color = Color.LightGray)
                            }
                            Switch(checked = includeMemories, onCheckedChange = {
                                includeMemories = it
                                prefs.edit().putBoolean("share_memories_with_ai", it).apply()
                            })
                        }
                        Text("API usage may cost money. Check provider pricing and get a parent/guardian's help before enabling paid access. Never share keys in chat or GitHub.", fontSize = 11.sp, color = Color(0xFFFFC2A8))
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        UltronAiGateway.saveProfile(context, selectedProvider, endpointDraft, modelDraft, keyDraft)
                        showSettings = false
                        status = "${selectedProvider.label.uppercase(Locale.ROOT)} SAVED · AI FALLBACK READY"
                    }) { Text("SAVE PROVIDER") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            UltronAiGateway.removeProfile(context, selectedProvider)
                            showSettings = false
                            status = "${selectedProvider.label.uppercase(Locale.ROOT)} REMOVED"
                        }) { Text("REMOVE") }
                        TextButton(onClick = { showSettings = false }) { Text("CLOSE") }
                    }
                }
            )
        }
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF160A0A), Color(0xFF080808))))
                .padding(18.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("ULTRON", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
                    Text("PERSONAL ANDROID ASSISTANT", color = Color(0xFFFF7777), fontSize = 10.sp, letterSpacing = 2.sp)
                }
                Row {
                    TextButton(onClick = { showIntegrations = true }) {
                        Text("APPS", color = Color.White, fontSize = 10.sp)
                    }
                    TextButton(onClick = { showSettings = true }) {
                        Text("SETTINGS", color = Color.White, fontSize = 10.sp)
                    }
                    TextButton(onClick = {
                        messages.clear()
                        saveHistory()
                        status = "CHAT CLEARED"
                    }) { Text("CLEAR CHAT", color = Color(0xFFFF9999), fontSize = 10.sp) }
                }
            }
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(126.dp).background(Color(0xFF351313), CircleShape), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(92.dp).background(Color(0xFF8D2020), CircleShape), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(58.dp).background(Color(0xFFFF5252), CircleShape))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(status, color = Color(0xFFFF8585), fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(14.dp))
            Text("CONVERSATION", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
                items(messages) { line ->
                    Text(line, color = if (line.startsWith("YOU:")) Color.White else Color(0xFFFFB3B3),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp))
                }
            }
            OutlinedTextField(
                value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Message ULTRON…", color = Color.Gray) },
                shape = RoundedCornerShape(18.dp), singleLine = true
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { startListening() }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7A2020))) {
                    Icon(Icons.Default.Mic, contentDescription = "Speak")
                    Spacer(Modifier.width(6.dp))
                    Text(if (listening) "Listening" else "Voice")
                }
                Button(onClick = {
                    speechCancelRequested = true
                    speechRecognizer?.cancel()
                    listening = false
                    onStopSpeak()
                    status = "VOICE INPUT / OUTPUT STOPPED"
                }, modifier = Modifier.weight(0.8f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF424242))) {
                    Text("Stop")
                }
                Button(onClick = { if (draft.isNotBlank()) { val sent = draft.trim(); draft = ""; replyTo(sent) } },
                    modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7A2020))) {
                    Icon(Icons.Default.Send, contentDescription = "Send")
                    Spacer(Modifier.width(6.dp))
                    Text("Send")
                }
            }
            TextButton(onClick = {
                val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val intent = Intent(context, ReminderReceiver::class.java).putExtra("message", "Your ULTRON test reminder.")
                val pending = PendingIntent.getBroadcast(context, 1001, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                alarm.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 60_000L, pending)
                status = "TEST REMINDER SET FOR 1 MINUTE"
            }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Set 1-minute test reminder", color = Color(0xFFFF9999))
            }
        }
    }
}