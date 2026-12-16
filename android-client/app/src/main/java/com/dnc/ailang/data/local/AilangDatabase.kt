package com.dnc.ailang.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LearningItemEntity::class,
        UserMemoryStateEntity::class,
        ReviewLogEntity::class,
        AssignmentEntity::class,
        SubmissionEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AilangDatabase : RoomDatabase() {
    abstract fun learningDao(): LearningDao
    abstract fun assignmentDao(): AssignmentDao

    companion object {
        @Volatile
        private var INSTANCE: AilangDatabase? = null

        fun getInstance(context: Context): AilangDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AilangDatabase::class.java,
                    "ailang_offline.db",
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
