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

data class HintRewardSummary(
  val totalHintsEarned: Int = 0,
  val stageClearBonus: Int = 0,
  val parMasteryBonus: Int = 0,
  val milestoneBonus: Int = 0,
  val sprintBonus: Int = 0,
) {
  fun breakdownLabel(): String =
    buildList {
      if (stageClearBonus > 0) add("Clear +$stageClearBonus")
      if (parMasteryBonus > 0) add("3★ Par +$parMasteryBonus")
      if (milestoneBonus > 0) add("Star Milestone +$milestoneBonus")
      if (sprintBonus > 0) add("Sprint +$sprintBonus")
    }.joinToString(" · ")
}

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

  suspend fun spendHint(): Boolean = preferencesRepository.spendHint()

  suspend fun claimDailyFreeHints(todayIso: String = CalendarUtils.todayIso()): Boolean =
    preferencesRepository.claimDailyFreeHints(todayIso = todayIso, amount = 2)

  suspend fun recordHintSprintClear(): HintRewardSummary {
    val earned = preferencesRepository.recordHintSprintClear(reward = 2)
    return HintRewardSummary(totalHintsEarned = earned, sprintBonus = earned)
  }

  suspend fun recordLevelClear(
    levelNumber: Int,
    tier: DifficultyTier,
    moves: Int,
    parMoves: Int,
    elapsedMs: Long,
  ): HintRewardSummary {
    val stars = BoardRules.calculateStars(moves, parMoves)
    val existing = dao.getLevelRecordOnce(levelNumber)
    val isFirstClear = existing == null || !existing.completed
    val isFirstThreeStar = (existing?.stars ?: 0) < 3 && stars == 3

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

    val stageClearBonus = if (isFirstClear) 1 else 0
    val parMasteryBonus = if (isFirstThreeStar) 1 else 0
    preferencesRepository.addHints(stageClearBonus + parMasteryBonus)

    val totalStars = dao.getAllLevelRecordsOnce().sumOf { it.stars }
    val milestoneBonus = preferencesRepository.tryAdvanceStarMilestones(totalStars)
    val totalEarned = stageClearBonus + parMasteryBonus + milestoneBonus
    return HintRewardSummary(
      totalHintsEarned = totalEarned,
      stageClearBonus = stageClearBonus,
      parMasteryBonus = parMasteryBonus,
      milestoneBonus = milestoneBonus,
    )
  }

  suspend fun recordDailyClear(
    dateIso: String,
    moves: Int,
    parMoves: Int,
    elapsedMs: Long,
  ): HintRewardSummary {
    val stars = BoardRules.calculateStars(moves, parMoves)
    val existing = dao.getDailyChallengeOnce(dateIso)
    val isFirstClear = existing == null || !existing.completed
    val isFirstThreeStar = (existing?.stars ?: 0) < 3 && stars == 3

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

    val stageClearBonus = if (isFirstClear) 2 else 0
    val parMasteryBonus = if (isFirstThreeStar) 1 else 0
    preferencesRepository.addHints(stageClearBonus + parMasteryBonus)
    return HintRewardSummary(
      totalHintsEarned = stageClearBonus + parMasteryBonus,
      stageClearBonus = stageClearBonus,
      parMasteryBonus = parMasteryBonus,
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
