package com.custom.agent.storage

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AgentDatabaseMigrationTest {
    @Test
    fun migratesVersion1ToVersion3WithoutLosingNotes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "agent-migration-test.db"
        context.deleteDatabase(name)
        context.getDatabasePath(name).parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `agent_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`title` TEXT NOT NULL, `content` TEXT NOT NULL, `summary` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                    "`tags` TEXT NOT NULL, `source` TEXT NOT NULL, `imagePath` TEXT, `createdAt` INTEGER NOT NULL, " +
                    "`durationMs` INTEGER)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `agent_ocr` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`imagePath` TEXT NOT NULL, `text` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `noteId` INTEGER)"
            )
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '9d39af4d68773afd25054227bbd672cd')")
            db.execSQL("INSERT INTO agent_notes (title, content, summary, type, tags, source, createdAt) VALUES ('Note v1', 'contenu', 'resume', 'NOTE', '', 'test', 1)")
            db.version = 1
        }
        val db = Room.databaseBuilder(context, AgentDatabase::class.java, name)
            .addMigrations(AgentDatabase.MIGRATION_1_2, AgentDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        try {
            val open = db.openHelper.writableDatabase
            assertEquals(3, open.version)
            open.query("SELECT name FROM sqlite_master WHERE type='table' AND name='agent_memory'").use { cursor ->
                assertTrue(cursor.moveToFirst())
            }
            open.query("SELECT name FROM sqlite_master WHERE type='table' AND name='agent_chat'").use { cursor ->
                assertTrue(cursor.moveToFirst())
            }
            open.query("SELECT title FROM agent_notes").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Note v1", cursor.getString(0))
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
