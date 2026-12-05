package com.example.ui.game

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.SoundEvent
import com.example.audio.SoundManager
import com.example.audio.SoundPlayer
import com.example.data.DEFAULT_INITIAL_HINTS
import com.example.data.UnblockDatabase
import com.example.data.UnblockRepository
import com.example.data.UserPreferencesRepository
import com.example.engine.BoardSolver
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameViewModelAndTimerTest {

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var db: UnblockDatabase
  private lateinit var repository: UnblockRepository
  private lateinit var fakeSound: RecordingSoundPlayer
  private lateinit var prefsFile: File

  private class RecordingSoundPlayer : SoundPlayer {
    val events = mutableListOf<SoundEvent>()
    var isEnabledFlag = true

    override fun play(event: SoundEvent) {
      if (isEnabledFlag) events.add(event)
    }

    override fun setEnabled(enabled: Boolean) {
      isEnabledFlag = enabled
    }

    override fun release() {}
  }

  private fun awaitCondition(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      testDispatcher.scheduler.advanceUntilIdle()
      if (condition()) return
      Thread.sleep(10)
    }
    testDispatcher.scheduler.advanceUntilIdle()
  }

  @Before
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, UnblockDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor(Runnable::run)
        .setTransactionExecutor(Runnable::run)
        .build()
    prefsFile = File(context.cacheDir, "game_vm_prefs_${UUID.randomUUID()}.preferences_pb")
    val dataStore = PreferenceDataStoreFactory.create(produceFile = { prefsFile })
    repository = UnblockRepository(db.unblockDao(), UserPreferencesRepository(dataStore))
    fakeSound = RecordingSoundPlayer()
  }

  @After
  fun tearDown() {
    db.close()
    prefsFile.delete()
    Dispatchers.resetMain()
  }

  @Test
  fun `timer starts, pauses, resumes, and resets accurately with monotonic clock`() {
    var nowMs = 1000L
    val timer = LevelTimer(clockMs = { nowMs })
    assertEquals(0L, timer.currentElapsedMs())

    timer.startOrResume()
    nowMs += 4500L
    timer.tick()
    assertEquals(4500L, timer.elapsedMs.value)

    timer.pause()
    nowMs += 10_000L // backgrounded time must NOT accumulate
    timer.tick()
    assertEquals(4500L, timer.currentElapsedMs())

    timer.startOrResume()
    nowMs += 1500L
    timer.tick()
    assertEquals(6000L, timer.elapsedMs.value)
    assertEquals("0:06", LevelTimer.formatMillis(timer.elapsedMs.value))

    timer.reset(autoStart = false)
    assertEquals(0L, timer.elapsedMs.value)
    assertFalse(timer.isRunning.value)
  }

  @Test
  fun `undo is capped at 5 per stage, persistent hint balance spends once per active hint, and restart preserves balance`() =
    runTest(testDispatcher) {
      var clock = 100L
      val vm = GameViewModel(repository, fakeSound, LevelTimer { clock }, testDispatcher)
      vm.loadLevel(1)
      awaitCondition { !vm.uiState.value.isLoading && vm.uiState.value.puzzle != null }

      val initialState = vm.uiState.value
      val initialPieces = initialState.pieces
      assertNotNull(initialState.puzzle)
      assertEquals(MAX_UNDOS_PER_STAGE, initialState.undosRemaining)
      assertEquals(DEFAULT_INITIAL_HINTS, initialState.hintsRemaining)

      // Request Ghost Hint once -> spends 1 persistent hint
      vm.requestGhostHint()
      awaitCondition { !vm.uiState.value.isSolvingHint && vm.uiState.value.activeHint != null }
      val afterHint = vm.uiState.value
      assertNotNull(afterHint.activeHint)
      assertEquals(DEFAULT_INITIAL_HINTS - 1, afterHint.hintsRemaining)

      // Requesting again while hint is already displayed must NOT double-charge
      vm.requestGhostHint()
      testDispatcher.scheduler.advanceUntilIdle()
      assertEquals(DEFAULT_INITIAL_HINTS - 1, vm.uiState.value.hintsRemaining)

      // Make up to 6 distinct valid steps
      var movesMade = 0
      while (movesMade < 6 && !vm.uiState.value.isWon) {
        val hint = BoardSolver.solveFirstMove(vm.uiState.value.pieces) ?: break
        vm.commitMove(hint.pieceId, hint.toRow, hint.toCol)
        movesMade++
        if (vm.uiState.value.isWon) break
      }

      if (vm.uiState.value.isWon) {
        awaitCondition { vm.uiState.value.lastHintReward != null }
      } else {
        repeat(5) { vm.undoLastMove() }
        assertEquals(0, vm.uiState.value.undosRemaining)
        assertFalse(vm.uiState.value.canUndo)
      }

      val expectedBalanceAfter = repository.userPreferences.first().hintBalance
      vm.restartLevel()
      awaitCondition { vm.uiState.value.hintsRemaining == expectedBalanceAfter }
      val restarted = vm.uiState.value
      assertEquals(initialPieces, restarted.pieces)
      assertEquals(0, restarted.moveCount)
      assertEquals(MAX_UNDOS_PER_STAGE, restarted.undosRemaining)
      assertEquals(expectedBalanceAfter, restarted.hintsRemaining)
      assertNull(restarted.activeHint)
      assertFalse(restarted.isWon)
    }

  @Test
  fun `players earn hints via stage clear, par mastery, daily free claim, and bonus sprint`() =
    runTest(testDispatcher) {
      val vm = GameViewModel(repository, fakeSound, LevelTimer { 0L }, testDispatcher)
      vm.loadLevel(1)
      awaitCondition { !vm.uiState.value.isLoading && vm.uiState.value.puzzle != null }

      // Solve level 1 optimally at par -> +1 clear +1 3-star par = +2 hints
      var steps = 0
      while (!vm.uiState.value.isWon && steps < 30) {
        val hint = BoardSolver.solveFirstMove(vm.uiState.value.pieces) ?: break
        vm.commitMove(hint.pieceId, hint.toRow, hint.toCol)
        steps++
      }
      awaitCondition {
        vm.uiState.value.lastHintReward != null &&
          vm.uiState.value.hintsRemaining == DEFAULT_INITIAL_HINTS + 2
      }
      assertTrue(vm.uiState.value.isWon)
      assertEquals(2, vm.uiState.value.lastHintReward?.totalHintsEarned)
      assertEquals(DEFAULT_INITIAL_HINTS + 2, vm.uiState.value.hintsRemaining)

      // Daily free claim grants +2 once per calendar date
      assertTrue(repository.claimDailyFreeHints("2026-12-04"))
      assertFalse(repository.claimDailyFreeHints("2026-12-04"))
      awaitCondition { vm.uiState.value.hintsRemaining == DEFAULT_INITIAL_HINTS + 4 }
      assertEquals(DEFAULT_INITIAL_HINTS + 4, repository.userPreferences.first().hintBalance)

      // Bonus sprint disallows hints and rewards +2 on solve
      vm.loadHintSprint()
      awaitCondition { !vm.uiState.value.isLoading && vm.uiState.value.puzzle != null }
      assertTrue(vm.uiState.value.isSprintMode)
      vm.requestGhostHint()
      testDispatcher.scheduler.advanceUntilIdle()
      assertNull(vm.uiState.value.activeHint)

      var sprintSteps = 0
      while (!vm.uiState.value.isWon && sprintSteps < 40) {
        val hint = BoardSolver.solveFirstMove(vm.uiState.value.pieces) ?: break
        vm.commitMove(hint.pieceId, hint.toRow, hint.toCol)
        sprintSteps++
      }
      awaitCondition {
        vm.uiState.value.lastHintReward != null &&
          vm.uiState.value.hintsRemaining == DEFAULT_INITIAL_HINTS + 6
      }
      assertTrue(vm.uiState.value.isWon)
      assertEquals(2, vm.uiState.value.lastHintReward?.sprintBonus)
      assertEquals(DEFAULT_INITIAL_HINTS + 6, repository.userPreferences.first().hintBalance)
      assertEquals(1, repository.userPreferences.first().hintSprintsCompleted)
    }

  @Test
  fun `sound manager PCM buffers stay well under 100 KB RAM and sound triggers fire on actions`() {
    val soundManager = SoundManager()
    val totalBytes = SoundEvent.entries.sumOf { soundManager.synthesizeEventPcm(it).size }
    assertTrue("Total PCM audio size ($totalBytes bytes) must be < 100 KB", totalBytes < 100 * 1024)

    val vm = GameViewModel(repository, fakeSound, LevelTimer { 0L })
    vm.onPiecePickup()
    vm.onGridCellTick()
    vm.onBlockedBump()
    assertEquals(
      listOf(SoundEvent.PICKUP, SoundEvent.TICK, SoundEvent.BLOCKED),
      fakeSound.events,
    )
  }
}
