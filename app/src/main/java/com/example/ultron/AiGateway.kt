package com.example.ultron

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class AiProvider(
    val id: String,
    val label: String,
    val endpoint: String,
    val model: String,
    val protocol: Protocol
) {
    OPENAI("openai", "OpenAI", "https://api.openai.com/v1", "", Protocol.OPENAI_COMPATIBLE),
    GEMINI("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "", Protocol.GEMINI),
    CLAUDE("claude", "Anthropic Claude", "https://api.anthropic.com/v1", "", Protocol.ANTHROPIC),
    GROK("grok", "xAI Grok", "https://api.x.ai/v1", "", Protocol.OPENAI_COMPATIBLE),
    DEEPSEEK("deepseek", "DeepSeek", "https://api.deepseek.com", "", Protocol.OPENAI_COMPATIBLE),
    MISTRAL("mistral", "Mistral", "https://api.mistral.ai/v1", "", Protocol.OPENAI_COMPATIBLE),
    OPENROUTER("openrouter", "OpenRouter (multi-model)", "https://openrouter.ai/api/v1", "", Protocol.OPENAI_COMPATIBLE),
    CUSTOM("custom", "Custom OpenAI-compatible", "", "", Protocol.OPENAI_COMPATIBLE)
}

enum class Protocol { OPENAI_COMPATIBLE, GEMINI, ANTHROPIC }

data class AiProfile(
    val provider: AiProvider,
    val endpoint: String,
    val model: String,
    val apiKey: String
)

object UltronSecureStore {
    private const val KEY_ALIAS = "ultron_ai_key_v2"
    private const val PREFS = "ultron_secure"

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun saveApiKey(context: Context, providerId: String, value: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val name = "api_key_$providerId"
        if (value.isBlank()) {
            prefs.edit().remove(name).apply()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(name, Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    fun readApiKey(context: Context, providerId: String): String {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("api_key_$providerId", null) ?: return ""
        return try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val payload = bytes.copyOfRange(12, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(payload), Charsets.UTF_8)
        } catch (_: Exception) { "" }
    }
}

object UltronAiGateway {
    private const val PREFS = "ultron_ai_profiles"
    private const val PROFILE_ORDER = "provider_order"

    fun saveProfile(context: Context, provider: AiProvider, endpoint: String, model: String, apiKey: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val profiles = readProfilesJson(prefs)
        profiles.put(provider.id, JSONObject()
            .put("endpoint", endpoint.trim().trimEnd('/'))
            .put("model", model.trim()))
        val order = prefs.getString(PROFILE_ORDER, "")!!.split(",").filter { it.isNotBlank() }.toMutableList()
        if (!order.contains(provider.id)) order.add(provider.id)
        prefs.edit().putString("profiles", profiles.toString())
            .putString(PROFILE_ORDER, order.joinToString(",")).apply()
        UltronSecureStore.saveApiKey(context, provider.id, apiKey.trim())
    }

    fun removeProfile(context: Context, provider: AiProvider) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val profiles = readProfilesJson(prefs)
        profiles.remove(provider.id)
        val order = prefs.getString(PROFILE_ORDER, "").orEmpty().split(",").filter { it.isNotBlank() && it != provider.id }
        prefs.edit().putString("profiles", profiles.toString()).putString(PROFILE_ORDER, order.joinToString(",")).apply()
        UltronSecureStore.saveApiKey(context, provider.id, "")
    }

    fun getProfile(context: Context, provider: AiProvider): AiProfile? {
        val obj = readProfilesJson(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)).optJSONObject(provider.id)
            ?: return null
        return AiProfile(provider, obj.optString("endpoint"), obj.optString("model"),
            UltronSecureStore.readApiKey(context, provider.id))
    }

    fun configuredProviders(context: Context): List<AiProvider> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val profiles = readProfilesJson(prefs)
        val order = prefs.getString(PROFILE_ORDER, "").orEmpty().split(",")
        return order.mapNotNull { id -> AiProvider.values().firstOrNull { it.id == id } }
            .filter { provider ->
                val p = profiles.optJSONObject(provider.id)
                p != null && p.optString("endpoint").isNotBlank() &&
                    p.optString("model").isNotBlank() &&
                    UltronSecureStore.readApiKey(context, provider.id).isNotBlank()
            }
    }

    fun askWithFallback(context: Context, prompt: String, history: List<String> = emptyList()): String {
        val configured = configuredProviders(context)
        if (configured.isEmpty()) return "AI is not configured. Open Settings, choose a provider, and add its exact model ID and API key. API access may have usage charges; check with a parent or guardian before enabling a paid service."
        val (task, preferred) = routeTask(prompt)
        val providers = (preferred + configured).distinct().filter { it in configured }
        val failures = mutableListOf<String>()
        for (provider in providers) {
            val profile = getProfile(context, provider) ?: continue
            val result = ask(profile, redactSecrets(prompt), history.map { redactSecrets(it) })
            if (result.first) return "[Auto route: $task · ${provider.label} · ${profile.model}]\n${result.second}"
            failures.add("${provider.label}: ${result.second}")
        }
        return "All configured AI providers failed. " + failures.joinToString(" | ").take(700)
    }

    fun fetchModels(profile: AiProfile): List<String> {
        require(profile.endpoint.isNotBlank() && profile.apiKey.isNotBlank()) {
            "Enter an API endpoint and key before loading models."
        }
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(profile.endpoint.trimEnd('/') + "/models")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 20000
                setRequestProperty("Accept", "application/json")
                when (profile.provider.protocol) {
                    Protocol.OPENAI_COMPATIBLE -> setRequestProperty("Authorization", "Bearer ${profile.apiKey}")
                    Protocol.ANTHROPIC -> {
                        setRequestProperty("x-api-key", profile.apiKey)
                        setRequestProperty("anthropic-version", "2023-06-01")
                    }
                    Protocol.GEMINI -> setRequestProperty("x-goog-api-key", profile.apiKey)
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("Model list request failed (HTTP $code).")
            val root = JSONObject(payload)
            val array = when {
                root.has("data") -> root.optJSONArray("data")
                root.has("models") -> root.optJSONArray("models")
                else -> null
            } ?: JSONArray()
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").ifBlank { item.optString("name") }
                    .removePrefix("models/")
                id.takeIf { it.isNotBlank() }
            }.distinct().sorted()
        } finally {
            connection?.disconnect()
        }
    }

    private fun redactSecrets(value: String): String {
        var safe = value
        safe = safe.replace(
            Regex("(?i)(api[_-]?key|password|secret|access[_-]?token)\\s*[:=]\\s*[^\\s,;]+"),
            "\\$1=[REDACTED]"
        )
        safe = safe.replace(
            Regex("\\b(?:sk-[A-Za-z0-9_-]{12,}|sk-or-v1-[A-Za-z0-9_-]{12,}|nvapi-[A-Za-z0-9_-]{12,})\\b"),
            "[REDACTED_KEY]"
        )
        safe = safe.replace(
            Regex("(?i)\\b(?:otp|verification code)\\s*[:#-]?\\s*\\d{4,8}\\b"),
            "[REDACTED_OTP]"
        )
        safe = safe.replace(
            Regex("\\b(?:\\d[ -]?){13,19}\\b"),
            "[REDACTED_CARD]"
        )
        return safe
    }

    private fun routeTask(prompt: String): Pair<String, List<AiProvider>> {
        val q = prompt.lowercase(Locale.ROOT)
        return when {
            listOf("code", "program", "debug", "kotlin", "java", "python", "compile", "error in").any { it in q } ->
                "coding" to listOf(AiProvider.DEEPSEEK, AiProvider.CLAUDE, AiProvider.OPENAI, AiProvider.GEMINI, AiProvider.MISTRAL)
            listOf("prove", "equation", "calculate", "math", "physics", "chemistry", "logic", "derive").any { it in q } ->
                "reasoning" to listOf(AiProvider.OPENAI, AiProvider.GEMINI, AiProvider.DEEPSEEK, AiProvider.CLAUDE)
            listOf("story", "write", "rewrite", "essay", "creative", "poem", "script").any { it in q } ->
                "writing" to listOf(AiProvider.CLAUDE, AiProvider.OPENAI, AiProvider.GEMINI, AiProvider.MISTRAL)
            listOf("research", "compare", "explain in detail", "analyze", "analyse").any { it in q } ->
                "analysis" to listOf(AiProvider.GEMINI, AiProvider.OPENAI, AiProvider.CLAUDE, AiProvider.DEEPSEEK)
            else -> "general" to listOf(AiProvider.OPENAI, AiProvider.GEMINI, AiProvider.CLAUDE, AiProvider.DEEPSEEK, AiProvider.GROK, AiProvider.MISTRAL, AiProvider.OPENROUTER)
        }
    }

    private fun readProfilesJson(prefs: android.content.SharedPreferences): JSONObject =
        try { JSONObject(prefs.getString("profiles", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }

    private fun ask(profile: AiProfile, prompt: String, history: List<String>): Pair<Boolean, String> {
        if (profile.endpoint.isBlank() || profile.model.isBlank() || profile.apiKey.isBlank())
            return false to "Provider settings are incomplete."
        var connection: HttpURLConnection? = null
        return try {
            val urlString = when (profile.provider.protocol) {
                Protocol.GEMINI -> "${profile.endpoint.trimEnd('/')}/models/${profile.model}:generateContent"
                Protocol.ANTHROPIC -> "${profile.endpoint.trimEnd('/')}/messages"
                Protocol.OPENAI_COMPATIBLE -> "${profile.endpoint.trimEnd('/')}/chat/completions"
            }
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 45000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                when (profile.provider.protocol) {
                    Protocol.OPENAI_COMPATIBLE -> setRequestProperty("Authorization", "Bearer ${profile.apiKey}")
                    Protocol.ANTHROPIC -> {
                        setRequestProperty("x-api-key", profile.apiKey)
                        setRequestProperty("anthropic-version", "2023-06-01")
                    }
                    Protocol.GEMINI -> setRequestProperty("x-goog-api-key", profile.apiKey)
                }
            }
            val body = when (profile.provider.protocol) {
                Protocol.OPENAI_COMPATIBLE -> {
                    val msgs = JSONArray().put(JSONObject().put("role", "system")
                        .put("content", "You are ULTRON, a helpful Android voice assistant. Be concise, clear, and honest. Never claim phone actions succeeded unless Android confirms them. Ask before consequential actions."))
                    history.takeLast(8).forEach { line ->
                        val isUser = line.startsWith("YOU: ")
                        val content = line.substringAfter(": ", line)
                        msgs.put(JSONObject().put("role", if (isUser) "user" else "assistant").put("content", content))
                    }
                    msgs.put(JSONObject().put("role", "user").put("content", prompt))
                    JSONObject().put("model", profile.model).put("temperature", 0.5).put("messages", msgs)
                }
                Protocol.GEMINI -> {
                    val contents = JSONArray()
                    history.takeLast(6).forEach { line ->
                        val isUser = line.startsWith("YOU: ")
                        val content = line.substringAfter(": ", line)
                        contents.put(JSONObject().put("role", if (isUser) "user" else "model")
                            .put("parts", JSONArray().put(JSONObject().put("text", content))))
                    }
                    contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt))))
                    JSONObject().put("systemInstruction", JSONObject().put("parts",
                        JSONArray().put(JSONObject().put("text", "You are ULTRON, a concise and honest Android voice assistant."))))
                        .put("contents", contents)
                }
                Protocol.ANTHROPIC -> {
                    val msgs = JSONArray()
                    history.takeLast(8).forEach { line ->
                        val isUser = line.startsWith("YOU: ")
                        msgs.put(JSONObject().put("role", if (isUser) "user" else "assistant")
                            .put("content", line.substringAfter(": ", line)))
                    }
                    msgs.put(JSONObject().put("role", "user").put("content", prompt))
                    JSONObject().put("model", profile.model).put("max_tokens", 1200)
                        .put("system", "You are ULTRON, a concise and honest Android voice assistant.")
                        .put("messages", msgs)
                }
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = try { JSONObject(response).optJSONObject("error")?.optString("message")
                    ?: JSONObject(response).optString("message", response) } catch (_: Exception) { response }
                false to "HTTP $code: ${detail.take(180)}"
            } else {
                val root = JSONObject(response)
                val answer = when (profile.provider.protocol) {
                    Protocol.OPENAI_COMPATIBLE -> root.getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").optString("content")
                    Protocol.GEMINI -> root.getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0).optString("text")
                    Protocol.ANTHROPIC -> root.getJSONArray("content").getJSONObject(0).optString("text")
                }
                if (answer.isBlank()) false to "Provider returned an empty response." else true to answer.trim()
            }
        } catch (e: Exception) {
            false to "Connection error (${e.javaClass.simpleName})."
        } finally {
            connection?.disconnect()
        }
    }
}
