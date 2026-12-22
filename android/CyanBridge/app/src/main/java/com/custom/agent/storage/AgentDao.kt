package com.custom.agent.storage

import androidx.room.Dao
import androidx.room.Insert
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

    @Query("SELECT * FROM agent_notes ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recentNotes(limit: Int): List<AgentNoteEntity>

    @Query("SELECT * FROM agent_notes WHERE type = 'JOURNAL' AND createdAt >= :since AND createdAt < :until ORDER BY createdAt ASC")
    suspend fun journalBetween(since: Long, until: Long): List<AgentNoteEntity>

    @Query("DELETE FROM agent_notes")
    suspend fun clearNotes()

    @Query("DELETE FROM agent_ocr")
    suspend fun clearOcr()
}
