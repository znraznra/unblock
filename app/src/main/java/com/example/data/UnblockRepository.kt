package com.example.data

import com.example.engine.BoardRules
import com.example.engine.CalendarUtils
import com.example.engine.DifficultyTier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

data class DailyStreakStats(
  val currentStreak: Int,
  val bestStreak: Int,
  val totalCompleted: Int,
  val todayCompleted: Boolean,
  val todayRecord: DailyChallengeEntity?,
)

class UnblockRepository(
  private val dao: UnblockDao,
  val preferencesRepository: UserPreferencesRepository,
) {
  val allLevelRecords: Flow<List<LevelRecordEntity>> = dao.observeAllLevelRecords()

  val levelRecordMap: Flow<Map<Int, LevelRecordEntity>> =
    allLevelRecords.map { list -> list.associateBy { it.levelNumber } }

  val tierBestTimes: Flow<Map<DifficultyTier, Long>> =
    dao.observeTierBestTimes().map { rows ->
      rows.associate { DifficultyTier.fromId(it.tierName) to it.bestTimeMs }
    }

  val allDailyChallenges: Flow<List<DailyChallengeEntity>> = dao.observeAllDailyChallenges()

  val dailyStreakStats: Flow<DailyStreakStats> =
    allDailyChallenges.map { records ->
      val today = CalendarUtils.todayIso()
      val completedDates = records.filter { it.completed }.map { it.dateIso }
      DailyStreakStats(
        currentStreak = CalendarUtils.calculateCurrentStreak(completedDates, today),
        bestStreak = CalendarUtils.calculateBestStreak(completedDates),
        totalCompleted = completedDates.size,
        todayCompleted = completedDates.contains(today),
        todayRecord = records.firstOrNull { it.dateIso == today },
      )
    }

  val userPreferences: Flow<UserPreferences> = preferencesRepository.preferences

  val overallStats: Flow<Triple<Int, Int, Int>> =
    combine(allLevelRecords, dailyStreakStats) { levels, daily ->
      val completedCount = levels.count { it.completed }
      val totalStars = levels.sumOf { it.stars }
      Triple(completedCount, totalStars, daily.currentStreak)
    }

  suspend fun getLevelRecord(levelNumber: Int): LevelRecordEntity? =
    dao.getLevelRecordOnce(levelNumber)

  suspend fun getDailyRecord(dateIso: String): DailyChallengeEntity? =
    dao.getDailyChallengeOnce(dateIso)

  suspend fun recordLevelClear(
    levelNumber: Int,
    tier: DifficultyTier,
    moves: Int,
    parMoves: Int,
    elapsedMs: Long,
  ) {
    val stars = BoardRules.calculateStars(moves, parMoves)
    val existing = dao.getLevelRecordOnce(levelNumber)
    val bestMoves =
      if (existing != null && existing.bestMoves > 0) minOf(existing.bestMoves, moves) else moves
    val bestTime =
      if (existing != null && existing.bestTimeMs > 0L) {
        if (elapsedMs > 0L) minOf(existing.bestTimeMs, elapsedMs) else existing.bestTimeMs
      } else {
        elapsedMs
      }
    val bestStars = maxOf(existing?.stars ?: 0, stars)

    dao.upsertLevelRecord(
      LevelRecordEntity(
        levelNumber = levelNumber,
        tierName = tier.id,
        completed = true,
        stars = bestStars,
        bestMoves = bestMoves,
        bestTimeMs = bestTime,
        parMoves = parMoves,
        updatedAtMs = System.currentTimeMillis(),
      )
    )
    preferencesRepository.unlockUpToLevel(levelNumber + 1)
  }

  suspend fun recordDailyClear(
    dateIso: String,
    moves: Int,
    parMoves: Int,
    elapsedMs: Long,
  ) {
    val stars = BoardRules.calculateStars(moves, parMoves)
    val existing = dao.getDailyChallengeOnce(dateIso)
    val bestMoves =
      if (existing != null && existing.moves > 0) minOf(existing.moves, moves) else moves
    val bestTime =
      if (existing != null && existing.timeMs > 0L) {
        if (elapsedMs > 0L) minOf(existing.timeMs, elapsedMs) else existing.timeMs
      } else {
        elapsedMs
      }
    val bestStars = maxOf(existing?.stars ?: 0, stars)

    dao.upsertDailyChallenge(
      DailyChallengeEntity(
        dateIso = dateIso,
        completed = true,
        moves = bestMoves,
        parMoves = parMoves,
        timeMs = bestTime,
        stars = bestStars,
        completedAtMs = System.currentTimeMillis(),
      )
    )
  }

  suspend fun createBackupJson(): String {
    val levels = dao.getAllLevelRecordsOnce()
    val dailies = dao.getAllDailyChallengesOnce()
    val prefs = preferencesRepository.getSnapshot()
    return BackupManager.exportToJsonString(
      levelRecords = levels,
      dailyChallenges = dailies,
      preferences = prefs,
    )
  }

  suspend fun applyBackupAtomic(payload: BackupPayload) {
    dao.replaceAllFromBackup(
      levelRecords = payload.levelRecords,
      dailyChallenges = payload.dailyChallenges,
    )
    preferencesRepository.restoreFromBackup(payload.preferences)
  }
}
