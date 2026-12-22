package com.custom.agent.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [AgentNoteEntity::class, AgentOcrEntity::class, AgentMemoryEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class AgentDatabase : RoomDatabase() {
    abstract fun agentDao(): AgentDao

    companion object {
        private const val DATABASE_NAME = "custom_agent.db"

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `agent_memory` (" +
                        "`id` TEXT NOT NULL, `text` TEXT NOT NULL, `kind` TEXT, `source` TEXT, " +
                        "`updatedAt` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `metadataJson` TEXT, " +
                        "PRIMARY KEY(`id`))"
                )
            }
        }

        @Volatile
        private var instance: AgentDatabase? = null

        fun get(context: Context): AgentDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AgentDatabase::class.java,
                    DATABASE_NAME,
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            }
    }
}
