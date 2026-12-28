package com.memento.core

/**
 * Redacts sensitive metadata before any diagnostic logging.
 * Filenames, local paths, content URIs, tokens, and private keys must never appear in logs.
 */
object LogRedactor {
    fun redactToken(value: String?): String = if (value.isNullOrBlank()) "<empty>" else "<redacted:${value.length}c>"

    fun redactId(id: String?): String =
        if (id.isNullOrBlank()) "<none>" else "${id.take(8)}…"

    fun safeEventSummary(action: String, count: Int, status: String): String =
        "action=$action count=$count status=$status"
}
