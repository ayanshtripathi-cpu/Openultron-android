package com.example.ultron

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal sealed class TaskCommand {
    data class Add(val title: String) : TaskCommand()
    object List : TaskCommand()
    data class Complete(val number: Int) : TaskCommand()
    data class Delete(val number: Int) : TaskCommand()
    data class Edit(val number: Int, val title: String) : TaskCommand()
    object Briefing : TaskCommand()
    object ClearCompleted : TaskCommand()
}

internal object TaskCommandParser {
    fun parse(input: String): TaskCommand? {
        val value = input.trim()
        val lower = value.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("add task ") || lower.startsWith("create task ") ->
                value.substringAfter(' ').substringAfter(' ').trim()
                    .takeIf { it.isNotBlank() }?.let { TaskCommand.Add(it.take(180)) }
            lower in setOf("list tasks", "show tasks", "show my tasks", "my tasks", "what are my tasks") ->
                TaskCommand.List
            lower in setOf("daily briefing", "give me my briefing", "what should i do") -> TaskCommand.Briefing
            lower == "clear completed tasks" -> TaskCommand.ClearCompleted
            else -> {
                val complete = Regex("(?i)^(?:complete|finish|done with) task\\s+#?(\\d+)$").matchEntire(value)
                val delete = Regex("(?i)^(?:delete|remove) task\\s+#?(\\d+)$").matchEntire(value)
                val edit = Regex("(?i)^(?:edit|update|rename) task\\s+#?(\\d+)\\s+to\\s+(.+)$").matchEntire(value)
                when {
                    complete != null -> complete.groupValues[1].toIntOrNull()?.let { TaskCommand.Complete(it) }
                    delete != null -> delete.groupValues[1].toIntOrNull()?.let { TaskCommand.Delete(it) }
                    edit != null -> edit.groupValues[1].toIntOrNull()?.let { TaskCommand.Edit(it, edit.groupValues[2].trim().take(180)) }
                    else -> null
                }
            }
        }
    }
}

object UltronTasks {
    private const val PREFS = "ultron_tasks"
    private const val KEY = "items"
    private const val NEXT_ID = "next_id"

    private data class Item(val id: Int, val title: String, val createdAt: Long, val done: Boolean)

    fun handle(context: Context, input: String): String? {
        return when (val command = TaskCommandParser.parse(input)) {
            is TaskCommand.Add -> add(context, command.title)
            TaskCommand.List -> list(context)
            is TaskCommand.Complete -> complete(context, command.number)
            is TaskCommand.Delete -> delete(context, command.number)
            is TaskCommand.Edit -> edit(context, command.number, command.title)
            TaskCommand.Briefing -> briefing(context)
            TaskCommand.ClearCompleted -> clearCompleted(context)
            null -> null
        }
    }

    private fun read(context: Context): MutableList<Item> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            MutableList(array.length()) { i ->
                val obj = array.getJSONObject(i)
                Item(obj.optInt("id"), obj.optString("title"), obj.optLong("createdAt"), obj.optBoolean("done"))
            }
        } catch (_: Exception) { mutableListOf() }
    }

    private fun save(context: Context, items: List<Item>) {
        val array = JSONArray()
        items.takeLast(100).forEach { item ->
            array.put(JSONObject().put("id", item.id).put("title", item.title)
                .put("createdAt", item.createdAt).put("done", item.done))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, array.toString()).apply()
    }

    private fun add(context: Context, title: String): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val items = read(context)
        val id = prefs.getInt(NEXT_ID, 1)
        items.add(Item(id, title, System.currentTimeMillis(), false))
        save(context, items)
        prefs.edit().putInt(NEXT_ID, id + 1).apply()
        return "Added task #$id: $title"
    }

    private fun list(context: Context): String {
        val items = read(context)
        if (items.isEmpty()) return "You don't have any saved tasks. Say: add task revise science."
        val active = items.filterNot { it.done }
        val completed = items.count { it.done }
        val lines = active.take(25).joinToString("\\n") { "• #${it.id} ${it.title}" }
        return if (active.isEmpty()) "All ${completed} saved tasks are completed."
        else "Your pending tasks:\\n$lines" +
            if (active.size > 25) "\\n…and ${active.size - 25} more." else ""
    }

    private fun complete(context: Context, id: Int): String {
        val items = read(context)
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) return "I couldn't find task #$id."
        if (items[index].done) return "Task #$id is already completed."
        items[index] = items[index].copy(done = true)
        save(context, items)
        return "Marked task #$id as completed: ${items[index].title}"
    }

    private fun delete(context: Context, id: Int): String {
        val items = read(context)
        val removed = items.firstOrNull { it.id == id } ?: return "I couldn't find task #$id."
        save(context, items.filterNot { it.id == id })
        return "Deleted task #$id: ${removed.title}"
    }

    private fun edit(context: Context, id: Int, title: String): String {
        if (title.isBlank()) return "Give me a non-empty task name."
        val items = read(context)
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) return "I couldn't find task #$id."
        items[index] = items[index].copy(title = title)
        save(context, items)
        return "Updated task #$id: $title"
    }

    private fun briefing(context: Context): String {
        val items = read(context)
        val pending = items.filterNot { it.done }
        val completed = items.count { it.done }
        if (items.isEmpty()) return "Your task list is empty. You can add one by saying: add task revise science."
        val next = pending.take(5).joinToString("\\n") { "• #${it.id} ${it.title}" }
        return "Your ULTRON briefing: ${pending.size} pending and $completed completed task(s)." +
            if (next.isBlank()) "\\nNothing pending. Nice work." else "\\nNext tasks:\\n$next"
    }

    private fun clearCompleted(context: Context): String {
        val items = read(context)
        val count = items.count { it.done }
        save(context, items.filterNot { it.done })
        return if (count == 0) "There are no completed tasks to clear."
        else "Cleared $count completed task(s). Pending tasks were kept."
    }
}
