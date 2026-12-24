package com.custom.agent.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AgentDao {
    @Query("SELECT * FROM agent_notes ORDER BY createdAt DESC")
    fun notes(): Flow<List<AgentNoteEntity>>

    @Query("SELECT * FROM agent_ocr ORDER BY createdAt DESC")
    fun ocr(): Flow<List<AgentOcrEntity>>

    @Insert
    suspend fun insertNote(note: AgentNoteEntity): Long

    @Insert
    suspend fun insertOcr(ocr: AgentOcrEntity): Long

    @Query("UPDATE agent_ocr SET noteId = :noteId WHERE id = :ocrId")
    suspend fun linkOcrToNote(ocrId: Long, noteId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemories(items: List<AgentMemoryEntity>)

    @Query("SELECT * FROM agent_memory WHERE text LIKE '%' || :query || '%' OR kind LIKE '%' || :query || '%' ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun searchMemories(query: String, limit: Int): List<AgentMemoryEntity>

    @Query("SELECT COUNT(*) FROM agent_memory")
    suspend fun memoryCount(): Int

    @Query("DELETE FROM agent_memory")
    suspend fun clearMemories()

    @Query("SELECT * FROM agent_notes ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recentNotes(limit: Int): List<AgentNoteEntity>

    @Query("SELECT * FROM agent_notes WHERE type = 'JOURNAL' AND createdAt >= :since AND createdAt < :until ORDER BY createdAt ASC")
    suspend fun journalBetween(since: Long, until: Long): List<AgentNoteEntity>

    @Query("DELETE FROM agent_notes")
    suspend fun clearNotes()

    @Query("DELETE FROM agent_ocr")
    suspend fun clearOcr()

    @Query("SELECT * FROM agent_chat ORDER BY id DESC LIMIT :limit")
    fun recentChat(limit: Int = 100): Flow<List<AgentChatEntity>>

    @Insert
    suspend fun insertChat(message: AgentChatEntity): Long

    @Query("DELETE FROM agent_chat")
    suspend fun clearChat()
}
