package com.custom.agent.notifications

import java.util.ArrayDeque

data class AgentNotificationEntry(
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postedAt: Long,
)

/** Small in-memory ring of notifications seen by CyanBridge's existing notification listener. */
object AgentNotificationCache {
    private const val MAX = 40
    private val entries = ArrayDeque<AgentNotificationEntry>()

    @Synchronized
    fun record(packageName: String, appName: String, title: String, text: String, postedAt: Long) {
        if (title.isBlank() && text.isBlank()) return
        entries.removeAll { it.packageName == packageName && it.title == title && it.text == text }
        entries.addLast(AgentNotificationEntry(packageName, appName, title, text, postedAt))
        while (entries.size > MAX) entries.removeFirst()
    }

    /** Newest first. */
    @Synchronized
    fun recent(limit: Int = 10): List<AgentNotificationEntry> =
        entries.toList().takeLast(limit.coerceIn(1, MAX)).reversed()

    @Synchronized
    fun clear() = entries.clear()
}
