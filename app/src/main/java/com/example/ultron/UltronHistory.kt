package com.example.ultron

/** Keeps previews explicitly marked local-only out of saved chat and cloud AI context. */
internal fun shouldPersistChatMessage(message: String): Boolean = !isLocalOnlyPreview(message)

internal fun shouldIncludeInAiHistory(message: String): Boolean = !isLocalOnlyPreview(message)

private fun isLocalOnlyPreview(message: String): Boolean =
    message.startsWith("ULTRON: File preview (local only; not sent to AI):") ||
        message.startsWith("ULTRON: Clipboard preview (local only; not saved or sent to AI):")
