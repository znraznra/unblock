package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface UnblockDao {
  @Query("SELECT * FROM level_records ORDER BY levelNumber ASC")
  fun observeAllLevelRecords(): Flow<List<LevelRecordEntity>>

  @Query("SELECT * FROM level_records WHERE levelNumber = :levelNumber LIMIT 1")
  fun observeLevelRecord(levelNumber: Int): Flow<LevelRecordEntity?>

  @Query("SELECT * FROM level_records ORDER BY levelNumber ASC")
  suspend fun getAllLevelRecordsOnce(): List<LevelRecordEntity>

  @Query("SELECT * FROM level_records WHERE levelNumber = :levelNumber LIMIT 1")
  suspend fun getLevelRecordOnce(levelNumber: Int): LevelRecordEntity?

  @Query(
    "SELECT tierName, MIN(bestTimeMs) AS bestTimeMs FROM level_records " +
      "WHERE completed = 1 AND bestTimeMs > 0 GROUP BY tierName"
  )
  fun observeTierBestTimes(): Flow<List<TierBestTime>>

  @Query("SELECT * FROM daily_challenges ORDER BY dateIso DESC")
  fun observeAllDailyChallenges(): Flow<List<DailyChallengeEntity>>

  @Query("SELECT * FROM daily_challenges ORDER BY dateIso DESC")
  suspend fun getAllDailyChallengesOnce(): List<DailyChallengeEntity>

  @Query("SELECT * FROM daily_challenges WHERE dateIso = :dateIso LIMIT 1")
  suspend fun getDailyChallengeOnce(dateIso: String): DailyChallengeEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertLevelRecord(record: LevelRecordEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDailyChallenge(record: DailyChallengeEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllLevelRecords(records: List<LevelRecordEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllDailyChallenges(records: List<DailyChallengeEntity>)

  @Query("DELETE FROM level_records")
  suspend fun clearAllLevelRecords()

  @Query("DELETE FROM daily_challenges")
  suspend fun clearAllDailyChallenges()

  @Transaction
  suspend fun replaceAllFromBackup(
    levelRecords: List<LevelRecordEntity>,
    dailyChallenges: List<DailyChallengeEntity>,
  ) {
    clearAllLevelRecords()
    clearAllDailyChallenges()
    if (levelRecords.isNotEmpty()) insertAllLevelRecords(levelRecords)
    if (dailyChallenges.isNotEmpty()) insertAllDailyChallenges(dailyChallenges)
  }
}
