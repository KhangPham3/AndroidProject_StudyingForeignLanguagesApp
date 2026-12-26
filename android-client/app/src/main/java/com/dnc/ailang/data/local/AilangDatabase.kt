package com.dnc.ailang.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        LearningItemEntity::class,
        UserMemoryStateEntity::class,
        ReviewLogEntity::class,
        AssignmentEntity::class,
        SubmissionEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AilangDatabase : RoomDatabase() {
    abstract fun learningDao(): LearningDao
    abstract fun assignmentDao(): AssignmentDao

    companion object {
        @Volatile
        private var INSTANCE: AilangDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                var hasDifficulty = false
                db.query("PRAGMA table_info(learning_items)").use { cursor ->
                    val nameIdx = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIdx >= 0 && cursor.getString(nameIdx) == "difficultyLevel") {
                            hasDifficulty = true
                            break
                        }
                    }
                }
                if (!hasDifficulty) {
                    db.execSQL("ALTER TABLE learning_items ADD COLUMN difficultyLevel TEXT NOT NULL DEFAULT 'A1'")
                }
            }
        }

        fun getInstance(context: Context): AilangDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AilangDatabase::class.java,
                    "ailang_offline.db",
                ).addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
