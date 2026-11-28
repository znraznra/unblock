package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [LevelRecordEntity::class, DailyChallengeEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class UnblockDatabase : RoomDatabase() {
  abstract fun unblockDao(): UnblockDao

  companion object {
    @Volatile private var INSTANCE: UnblockDatabase? = null

    fun getInstance(context: Context): UnblockDatabase =
      INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                UnblockDatabase::class.java,
                "unblock_database",
              )
              .build()
              .also { INSTANCE = it }
        }
  }
}
