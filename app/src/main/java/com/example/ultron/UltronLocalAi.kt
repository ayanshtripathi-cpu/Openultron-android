package com.example.ultron

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Optional on-device text model. The model is downloaded only after the user
 * explicitly chooses Download in AI settings; it is never bundled in the APK.
 */
object UltronLocalAi {
    const val MODEL_SIZE_BYTES = 613722264L
    const val MODEL_SIZE_LABEL = "614 MB"
    private const val MODEL_FILE_NAME = "Qwen3-0.6B.litertlm"
    private const val MODEL_URL =
        "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
    private const val MODEL_SHA256 =
        "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108"

    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "ultron-local-ai").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var engine: Engine? = null
    @Volatile private var conversation: Conversation? = null

    fun modelFile(context: Context): File = File(context.filesDir, MODEL_FILE_NAME)

    fun isModelDownloaded(context: Context): Boolean {
        val file = modelFile(context)
        return file.isFile && file.length() == MODEL_SIZE_BYTES
    }

    fun downloadModel(
        context: Context,
        onProgress: (Int) -> Unit,
        onComplete: (File?, String?) -> Unit
    ) {
        val appContext = context.applicationContext
        worker.execute {
            val target = modelFile(appContext)
            val partial = File(appContext.filesDir, "$MODEL_FILE_NAME.part")
            var connection: HttpURLConnection? = null
            try {
                if (isModelDownloaded(appContext) && sha256(target) == MODEL_SHA256) {
                    mainHandler.post { onProgress(100); onComplete(target, null) }
                    return@execute
                }
                target.delete()
                partial.delete()
                connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 20000
                    readTimeout = 120000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "ULTRON-Android")
                }
                val responseCode = connection.responseCode
                if (responseCode !in 200..299) {
                    throw IllegalStateException("Model download failed (HTTP $responseCode).")
                }
                val advertisedLength = connection.contentLengthLong
                if (advertisedLength > 0 && advertisedLength != MODEL_SIZE_BYTES) {
                    throw IllegalStateException("The model file size did not match the verified release.")
                }
                connection.inputStream.use { input ->
                    partial.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        var lastPercent = -1
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            total += count
                            val percent = ((total * 100) / MODEL_SIZE_BYTES).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                mainHandler.post { onProgress(percent) }
                            }
                            if (total > MODEL_SIZE_BYTES) {
                                throw IllegalStateException("Downloaded file exceeded the expected size.")
                            }
                        }
                    }
                }
                if (partial.length() != MODEL_SIZE_BYTES) {
                    throw IllegalStateException("Download incomplete. Expected $MODEL_SIZE_LABEL; received ${partial.length()} bytes.")
                }
                if (sha256(partial) != MODEL_SHA256) {
                    throw IllegalStateException("Model integrity check failed. The incomplete file was discarded.")
                }
                if (!partial.renameTo(target)) {
                    throw IllegalStateException("Couldn't save the model in ULTRON storage.")
                }
                mainHandler.post { onProgress(100); onComplete(target, null) }
            } catch (error: Exception) {
                partial.delete()
                mainHandler.post { onComplete(null, error.message ?: "Model download failed.") }
            } finally {
                connection?.disconnect()
            }
        }
    }

    fun ask(context: Context, prompt: String, history: List<String> = emptyList()): String {
        val appContext = context.applicationContext
        return worker.submit<String> {
            if (!isModelDownloaded(appContext)) {
                throw IllegalStateException("Download the ULTRON local model in AI settings first.")
            }
            if (engine == null || conversation == null) {
                val candidate = Engine(
                    EngineConfig(
                        modelPath = modelFile(appContext).absolutePath,
                        backend = Backend.CPU(threadCount = 4),
                        cacheDir = appContext.cacheDir.absolutePath
                    )
                )
                // Do not retain or close an engine whose initialization failed.
                candidate.initialize()
                val newConversation = candidate.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(
                            UltronPersona.SYSTEM +
                                "\nYou are running locally on a phone. Be concise, answer directly, and do not expose private reasoning."
                        ),
                        // Qwen3 defaults to unlimited reasoning. Disable it and cap output
                        // so a small phone does not appear to think forever.
                        thinkingConfig = com.google.ai.edge.litertlm.ThinkingConfig(
                            enableThinking = false,
                            thinkingTokenBudget = 0
                        ),
                        maxOutputToken = 256
                    )
                )
                engine = candidate
                conversation = newConversation
            }
            val recentContext = history.takeLast(8).joinToString("\n") { line -> line.take(600) }
            val offlineKnowledge = UltronKnowledge.findRelevant(appContext, prompt)
            val promptParts = listOf(
                recentContext.takeIf { it.isNotBlank() }?.let { "Recent conversation context (oldest first):\n$it" },
                offlineKnowledge.takeIf { it.isNotBlank() },
                "Current user message:\n$prompt"
            ).filterNotNull()
            val fullPrompt = promptParts.joinToString("\n\n")
            val answer = checkNotNull(conversation).sendMessage(fullPrompt).toString().trim()
            answer.ifBlank { "The local model returned an empty response. Please try again." }
        }.get(150, TimeUnit.SECONDS)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
