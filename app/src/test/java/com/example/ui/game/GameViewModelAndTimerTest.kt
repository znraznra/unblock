package com.example.ui.game

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.SoundEvent
import com.example.audio.SoundManager
import com.example.audio.SoundPlayer
import com.example.data.UnblockDatabase
import com.example.data.UnblockRepository
import com.example.data.UserPreferencesRepository
import com.example.engine.BoardSolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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

  @Before
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, UnblockDatabase::class.java).allowMainThreadQueries().build()
    val prefs = UserPreferencesRepository(context)
    repository = UnblockRepository(db.unblockDao(), prefs)
    fakeSound = RecordingSoundPlayer()
  }

  @After
  fun tearDown() {
    db.close()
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
  fun `undo is capped at 5 per stage, restart restores exact initial board and refills undo and hint`() =
    runTest(testDispatcher) {
      var clock = 100L
      val vm = GameViewModel(repository, fakeSound, LevelTimer { clock }, testDispatcher)
      vm.loadLevel(1)
      val deadline = System.currentTimeMillis() + 5_000L
      while (vm.uiState.value.isLoading && System.currentTimeMillis() < deadline) {
        advanceUntilIdle()
        Thread.sleep(10)
      }

      val initialState = vm.uiState.value
      val initialPieces = initialState.pieces
      assertNotNull(initialState.puzzle)
      assertEquals(MAX_UNDOS_PER_STAGE, initialState.undosRemaining)
      assertEquals(MAX_HINTS_PER_STAGE, initialState.hintsRemaining)

      // Request Ghost Hint once
      vm.requestGhostHint()
      advanceUntilIdle()
      val afterHint = vm.uiState.value
      assertNotNull(afterHint.activeHint)
      assertEquals(0, afterHint.hintsRemaining)

      // Make 6 distinct valid single-step moves via BFS hints (back and forth if needed)
      var movesMade = 0
      while (movesMade < 6 && !vm.uiState.value.isWon) {
        val hint = BoardSolver.solveFirstMove(vm.uiState.value.pieces) ?: break
        vm.commitMove(hint.pieceId, hint.toRow, hint.toCol)
        movesMade++
        if (vm.uiState.value.isWon) break
      }

      // If solved early on beginner level, verify restart resets completely; otherwise test 5 undo cap
      if (!vm.uiState.value.isWon) {
        repeat(5) { vm.undoLastMove() }
        assertEquals(0, vm.uiState.value.undosRemaining)
        assertFalse(vm.uiState.value.canUndo)
      }

      vm.restartLevel()
      val restarted = vm.uiState.value
      assertEquals(initialPieces, restarted.pieces)
      assertEquals(0, restarted.moveCount)
      assertEquals(MAX_UNDOS_PER_STAGE, restarted.undosRemaining)
      assertEquals(MAX_HINTS_PER_STAGE, restarted.hintsRemaining)
      assertNull(restarted.activeHint)
      assertFalse(restarted.isWon)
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
