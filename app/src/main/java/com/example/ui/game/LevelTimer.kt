package com.example.ui.game

import android.os.SystemClock
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lifecycle-aware monotonic solve timer with injectable [clockMs] for deterministic unit testing.
 * Automatically preserves accumulated elapsed time when paused (leaving the board or app).
 */
class LevelTimer(private val clockMs: () -> Long = { SystemClock.elapsedRealtime() }) {
  private val _elapsedMs = MutableStateFlow(0L)
  val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

  private val _isRunning = MutableStateFlow(false)
  val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

  private var accumulatedMs: Long = 0L
  private var resumedAtMs: Long? = null

  fun startOrResume() {
    if (_isRunning.value) return
    resumedAtMs = clockMs()
    _isRunning.value = true
  }

  fun pause() {
    if (!_isRunning.value) return
    val start = resumedAtMs
    if (start != null) {
      accumulatedMs += (clockMs() - start).coerceAtLeast(0L)
    }
    resumedAtMs = null
    _isRunning.value = false
    _elapsedMs.value = accumulatedMs
  }

  fun tick() {
    val start = resumedAtMs ?: return
    if (_isRunning.value) {
      _elapsedMs.value = accumulatedMs + (clockMs() - start).coerceAtLeast(0L)
    }
  }

  fun reset(autoStart: Boolean = false) {
    accumulatedMs = 0L
    resumedAtMs = if (autoStart) clockMs() else null
    _isRunning.value = autoStart
    _elapsedMs.value = 0L
  }

  fun currentElapsedMs(): Long {
    val start = resumedAtMs
    return if (_isRunning.value && start != null) {
      accumulatedMs + (clockMs() - start).coerceAtLeast(0L)
    } else {
      accumulatedMs
    }
  }

  companion object {
    fun formatMillis(ms: Long): String {
      if (ms <= 0L) return "0:00"
      val totalSeconds = ms / 1000L
      val minutes = totalSeconds / 60L
      val seconds = totalSeconds % 60L
      return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
  }
}
