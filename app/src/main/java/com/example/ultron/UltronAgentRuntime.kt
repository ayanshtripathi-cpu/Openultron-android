package com.example.ultron

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Android-safe adaptation of OpenJarvis' agent layer.
 * Traces stay on-device and contain no prompt text, credentials, or document contents.
 * This is telemetry/routing feedback, not model-weight training.
 */
enum class UltronAgent(val id: String, val label: String) {
    SIMPLE("simple", "Simple chat"),
    ORCHESTRATOR("orchestrator", "Orchestrator"),
    NATIVE_REACT("native_react", "Reason + check"),
    DEEP_RESEARCH("deep_research", "Deep research"),
    MORNING_DIGEST("morning_digest", "Morning digest"),
    MONITOR_OPERATIVE("monitor_operative", "Scheduled monitor"),
    OPERATIVE("operative", "Persistent workflow"),
    CODE_ASSISTANT("code_assistant", "Code assistant")
}

data class UltronAgentPlan(val agent: UltronAgent, val task: String, val systemGuidance: String)

object UltronAgentRuntime {
    private const val PREFS = "ultron_learning_traces"
    private const val TRACE_KEY = "traces"
    private const val MAX_TRACES = 100

    fun plan(prompt: String): UltronAgentPlan {
        val q = prompt.lowercase()
        val agent = when {
            listOf("morning briefing", "daily briefing", "summarize my day", "what do i have today").any(q::contains) -> UltronAgent.MORNING_DIGEST
            listOf("monitor", "keep track", "watch for", "check every day").any(q::contains) -> UltronAgent.MONITOR_OPERATIVE
            listOf("research", "sources", "citations", "investigate", "compare").any(q::contains) -> UltronAgent.DEEP_RESEARCH
            listOf("code", "debug", "program", "kotlin", "java", "python", "compile").any(q::contains) -> UltronAgent.CODE_ASSISTANT
            listOf("plan", "organize", "workflow", "step by step", "do these tasks").any(q::contains) -> UltronAgent.OPERATIVE
            listOf("calculate", "prove", "verify", "check this", "reason").any(q::contains) -> UltronAgent.NATIVE_REACT
            listOf("use tools", "choose tools", "multi-step", "orchestrate").any(q::contains) -> UltronAgent.ORCHESTRATOR
            else -> UltronAgent.SIMPLE
        }
        val guidance = when (agent) {
            UltronAgent.SIMPLE -> "Answer directly and concisely. Ask one clarification only when essential."
            UltronAgent.ORCHESTRATOR -> "Break the request into safe, bounded steps. Use only available tools. Never claim a tool action happened unless its result confirms it."
            UltronAgent.NATIVE_REACT -> "Identify the question, check assumptions, use available read-only tools when useful, then provide the conclusion and a brief verification."
            UltronAgent.DEEP_RESEARCH -> "Separate established facts from uncertainty. Use only available research sources and cite sources when supplied. Never invent citations or claim live research without a search result."
            UltronAgent.MORNING_DIGEST -> "Create a short, ordered briefing from information actually available. Clearly say when calendar, email, or news data is not connected."
            UltronAgent.MONITOR_OPERATIVE -> "Explain what can be checked and when. Do not imply background monitoring or scheduled execution unless an installed Android schedule confirms it."
            UltronAgent.OPERATIVE -> "Turn the request into a practical sequence. Ask for confirmation before consequential external actions; prefer Android review screens and user-approved handoffs."
            UltronAgent.CODE_ASSISTANT -> "Help inspect and write code. Do not claim code was executed or tested unless a real tool result confirms it. Treat code execution as unavailable unless a sandbox tool is explicitly provided."
        }
        return UltronAgentPlan(agent, agent.id, guidance)
    }

    fun record(context: Context, agent: UltronAgent, provider: String, outcome: String, durationMs: Long) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rows = try { JSONArray(prefs.getString(TRACE_KEY, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val next = JSONArray()
        val start = (rows.length() - (MAX_TRACES - 1)).coerceAtLeast(0)
        for (i in start until rows.length()) next.put(rows.getJSONObject(i))
        next.put(JSONObject().put("agent", agent.id).put("provider", provider)
            .put("outcome", outcome).put("duration_ms", durationMs.coerceAtLeast(0))
            .put("at", System.currentTimeMillis()))
        prefs.edit().putString(TRACE_KEY, next.toString()).apply()
    }

    fun recentTraceSummary(context: Context): String {
        val rows = try { JSONArray(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(TRACE_KEY, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        if (rows.length() == 0) return "No local AI traces yet."
        val success = (0 until rows.length()).count { rows.optJSONObject(it)?.optString("outcome") == "success" }
        val total = rows.length()
        val durations = (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.optLong("duration_ms")?.takeIf { v -> v >= 0 } }
        val average = if (durations.isEmpty()) 0L else durations.average().toLong()
        return "Local traces: $total · successful: $success · average response: ${average} ms. Metadata only; stored on this device."
    }

    fun clearTraces(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(TRACE_KEY).apply()
    }
}
