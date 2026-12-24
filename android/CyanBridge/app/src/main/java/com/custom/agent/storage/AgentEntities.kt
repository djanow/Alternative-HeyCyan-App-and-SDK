package com.custom.agent.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "agent_notes")
data class AgentNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val summary: String,
    val type: String,
    val tags: String,
    val source: String,
    val imagePath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val durationMs: Long? = null,
)

@Entity(tableName = "agent_ocr")
data class AgentOcrEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val imagePath: String,
    val text: String,
    val createdAt: Long = System.currentTimeMillis(),
    val noteId: Long? = null,
)

@Entity(tableName = "agent_memory")
data class AgentMemoryEntity(
    @PrimaryKey val id: String,
    val text: String,
    val kind: String? = null,
    val source: String? = null,
    val updatedAt: Long = 0L,
    val createdAt: Long = 0L,
    val metadataJson: String? = null,
)

@Entity(tableName = "agent_chat")
data class AgentChatEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String,
    val text: String,
    val createdAt: Long = System.currentTimeMillis(),
)
