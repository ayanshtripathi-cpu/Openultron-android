package com.example.ultron

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object UltronSecureStore {
    private const val KEY_ALIAS = "ultron_ai_key_v1"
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

    fun saveApiKey(context: Context, value: String) {
        if (value.isBlank()) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("api_key").apply()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("api_key", Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    fun readApiKey(context: Context): String {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("api_key", null) ?: return ""
        return try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val payload = bytes.copyOfRange(12, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(payload), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }
}

object UltronAiGateway {
    fun ask(endpoint: String, model: String, apiKey: String, prompt: String): String {
        if (endpoint.isBlank() || model.isBlank() || apiKey.isBlank()) {
            return "AI is not configured yet. Open Settings and add a compatible provider endpoint, model, and API key."
        }
        var connection: HttpURLConnection? = null
        return try {
            val base = endpoint.trim().trimEnd('/')
            val url = URL("$base/chat/completions")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            val body = JSONObject()
                .put("model", model)
                .put("temperature", 0.6)
                .put("messages", JSONArray().put(
                    JSONObject().put("role", "system")
                        .put("content", "You are ULTRON, a helpful Android voice assistant. Be concise, clear, and honest. Never claim to have performed phone actions unless the app confirms them.")
                ).put(
                    JSONObject().put("role", "user").put("content", prompt)
                ))
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = try { JSONObject(response).optString("error", response) } catch (_: Exception) { response }
                "AI provider returned HTTP $code: ${detail.take(240)}"
            } else {
                val root = JSONObject(response)
                root.getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").optString("content", "I received an empty response.")
                    .trim().ifBlank { "I received an empty response." }
            }
        } catch (e: Exception) {
            "I couldn't reach the AI provider. Check the internet connection and provider settings. (${e.javaClass.simpleName})"
        } finally {
            connection?.disconnect()
        }
    }
}
