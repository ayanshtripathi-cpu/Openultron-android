package com.example.ultron

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Small, private, on-device knowledge shelf for text the user explicitly opens.
 * It never uploads indexed text to a cloud provider.
 */
object UltronKnowledge {
    private const val PREFS = "ultron_offline_knowledge"
    private const val KEY_DOCS = "documents"
    private const val MAX_DOCUMENTS = 12
    private const val MAX_CHARS_PER_DOCUMENT = 12_000
    private const val MAX_TOTAL_CHARS = 100_000

    @Synchronized
    fun indexText(context: Context, title: String, content: String): Boolean {
        val cleaned = content.trim().take(MAX_CHARS_PER_DOCUMENT)
        if (cleaned.isBlank()) return false
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString(KEY_DOCS, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val docs = mutableListOf<JSONObject>()
        for (i in 0 until old.length()) {
            val doc = old.optJSONObject(i) ?: continue
            if (!doc.optString("title").equals(title, ignoreCase = true)) docs.add(doc)
        }
        docs.add(JSONObject().put("title", title.take(120)).put("text", cleaned))
        while (docs.size > MAX_DOCUMENTS || docs.sumOf { it.optString("text").length } > MAX_TOTAL_CHARS) {
            if (docs.size <= 1) break
            docs.removeAt(0)
        }
        val saved = JSONArray()
        docs.forEach { saved.put(it) }
        return prefs.edit().putString(KEY_DOCS, saved.toString()).commit()
    }

    fun findRelevant(context: Context, query: String, maxChars: Int = 2200): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val docs = try { JSONArray(prefs.getString(KEY_DOCS, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val terms = query.lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length > 2 }.toSet()
        if (terms.isEmpty()) return ""
        val matches = mutableListOf<Triple<String, String, Int>>()
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            val title = doc.optString("title", "Saved document")
            val paragraphs = doc.optString("text").split(Regex("\n{1,}|(?<=[.!?])\\s+"))
            for (paragraph in paragraphs) {
                val snippet = paragraph.trim()
                if (snippet.length < 25) continue
                val words = snippet.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).toSet()
                val score = terms.count { it in words }
                if (score > 0) matches.add(Triple(title, snippet.take(650), score))
            }
        }
        val selected = matches.sortedByDescending { it.third }.take(6)
        if (selected.isEmpty()) return ""
        val output = StringBuilder("Relevant excerpts from documents saved on this phone (offline source material; use only if relevant):\n")
        for ((title, snippet, _) in selected) {
            val line = "- [$title] $snippet\n"
            if (output.length + line.length > maxChars) break
            output.append(line)
        }
        return output.toString().trim()
    }

    fun listTitles(context: Context): List<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val docs = try { JSONArray(prefs.getString(KEY_DOCS, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        return (0 until docs.length()).mapNotNull { index ->
            docs.optJSONObject(index)?.optString("title")?.takeIf { it.isNotBlank() }
        }
    }

    @Synchronized
    fun removeDocument(context: Context, title: String): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString(KEY_DOCS, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val saved = JSONArray()
        var removed = false
        for (index in 0 until old.length()) {
            val doc = old.optJSONObject(index) ?: continue
            if (!removed && doc.optString("title").equals(title, ignoreCase = true)) removed = true
            else saved.put(doc)
        }
        return removed && prefs.edit().putString(KEY_DOCS, saved.toString()).commit()
    }

    @Synchronized
    fun clearDocuments(context: Context): Boolean {
        return context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_DOCS).commit()
    }

    fun documentCount(context: Context): Int {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return try { JSONArray(prefs.getString(KEY_DOCS, "[]") ?: "[]").length() } catch (_: Exception) { 0 }
    }
}
