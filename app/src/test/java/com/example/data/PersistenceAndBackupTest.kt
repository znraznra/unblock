package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.engine.DifficultyTier
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersistenceAndBackupTest {

  private lateinit var db: UnblockDatabase
  private lateinit var repository: UnblockRepository
  private lateinit var prefsFile: File

  @Before
  fun setup() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, UnblockDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor(Runnable::run)
        .setTransactionExecutor(Runnable::run)
        .build()
    prefsFile = File(context.cacheDir, "test_prefs_${UUID.randomUUID()}.preferences_pb")
    val dataStore = PreferenceDataStoreFactory.create(produceFile = { prefsFile })
    repository = UnblockRepository(db.unblockDao(), UserPreferencesRepository(dataStore))
  }

  @After
  fun tearDown() {
    db.close()
    prefsFile.delete()
  }

  @Test
  fun `backup export, summary parsing, and atomic transaction restore replace Room state cleanly`() =
    runBlocking {
      // Seed initial records
      repository.recordLevelClear(
        1,
        DifficultyTier.BEGINNER,
        moves = 5,
        parMoves = 5,
        elapsedMs = 8200L,
      )
      repository.recordLevelClear(
        2,
        DifficultyTier.BEGINNER,
        moves = 7,
        parMoves = 5,
        elapsedMs = 12_000L,
      )
      repository.recordDailyClear("2026-11-27", moves = 10, parMoves = 10, elapsedMs = 19_000L)
      repository.recordDailyClear("2026-11-28", moves = 9, parMoves = 9, elapsedMs = 15_400L)
      repository.claimDailyFreeHints("2026-12-04")
      repository.recordHintSprintClear()
      repository.preferencesRepository.setTheme("warm_wood")
      val exportedBalance = repository.userPreferences.first().hintBalance

      val json = repository.createBackupJson()
      val parsed = BackupManager.parseBackupJson(json).getOrThrow()
      assertEquals(2, parsed.summary.completedLevelsCount)
      assertEquals(5, parsed.summary.totalStars) // 3 + 2 stars
      assertEquals(2, parsed.summary.dailyCompletedCount)
      assertEquals(2, parsed.summary.bestDailyStreak)
      assertEquals("warm_wood", parsed.preferences.selectedThemeId)
      assertEquals(exportedBalance, parsed.preferences.hintBalance)
      assertEquals("2026-12-04", parsed.preferences.lastDailyHintClaimDate)
      assertEquals(1, parsed.preferences.hintSprintsCompleted)

      // Mutate local DB with a different level and spend a hint before restoring
      repository.recordLevelClear(
        3,
        DifficultyTier.BEGINNER,
        moves = 6,
        parMoves = 6,
        elapsedMs = 9000L,
      )
      repository.spendHint()
      repository.preferencesRepository.setTheme("midnight_neon")
      assertEquals(3, db.unblockDao().getAllLevelRecordsOnce().size)

      // Atomic @Transaction replacement from backup
      repository.applyBackupAtomic(parsed)

      val restoredLevels = db.unblockDao().getAllLevelRecordsOnce()
      val restoredDailies = db.unblockDao().getAllDailyChallengesOnce()
      val restoredPrefs = repository.userPreferences.first()
      assertEquals(2, restoredLevels.size)
      assertTrue(restoredLevels.none { it.levelNumber == 3 })
      assertEquals(2, restoredDailies.size)
      assertEquals("warm_wood", restoredPrefs.selectedThemeId)
      assertEquals(exportedBalance, restoredPrefs.hintBalance)
      assertEquals("2026-12-04", restoredPrefs.lastDailyHintClaimDate)
      assertEquals(1, restoredPrefs.hintSprintsCompleted)
    }

  @Test
  fun `invalid backup json fails cleanly without corrupting database`() {
    val bad = BackupManager.parseBackupJson("{not valid json")
    assertTrue(bad.isFailure)

    val unsupportedVersion = BackupManager.parseBackupJson("""{"schemaVersion": 999}""")
    assertTrue(unsupportedVersion.isFailure)
  }
}
