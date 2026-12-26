package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ChatMessageEntity::class,
        TaskRecordEntity::class,
        ActionLogEntity::class,
        InstalledModelEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class OvertakeDatabase : RoomDatabase() {
    abstract fun overtakeDao(): OvertakeDao

    companion object {
        @Volatile
        private var INSTANCE: OvertakeDatabase? = null

        fun getInstance(context: Context): OvertakeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    OvertakeDatabase::class.java,
                    "overtake_ai.db",
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
