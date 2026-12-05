package com.example.ui.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.audio.SoundEvent
import com.example.audio.SoundPlayer
import com.example.data.DEFAULT_INITIAL_HINTS
import com.example.data.HintRewardSummary
import com.example.data.UnblockRepository
import com.example.engine.BlockPiece
import com.example.engine.BoardRules
import com.example.engine.BoardSolver
import com.example.engine.CalendarUtils
import com.example.engine.HintMove
import com.example.engine.MoveRecord
import com.example.engine.PuzzleDefinition
import com.example.engine.PuzzleGenerator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val MAX_UNDOS_PER_STAGE = 5

data class GameUiState(
  val isLoading: Boolean = true,
  val puzzle: PuzzleDefinition? = null,
  val pieces: List<BlockPiece> = emptyList(),
  val moveCount: Int = 0,
  val undosRemaining: Int = MAX_UNDOS_PER_STAGE,
  val hintsRemaining: Int = DEFAULT_INITIAL_HINTS,
  val canUndo: Boolean = false,
  val activeHint: HintMove? = null,
  val isSolvingHint: Boolean = false,
  val isWon: Boolean = false,
  val earnedStars: Int = 0,
  val lastHintReward: HintRewardSummary? = null,
  val bestMoves: Int? = null,
  val bestTimeMs: Long? = null,
  val isDailyMode: Boolean = false,
  val isSprintMode: Boolean = false,
  val showOnboarding: Boolean = false,
  val boardGeneration: Int = 0,
)

class GameViewModel(
  private val repository: UnblockRepository,
  private val soundPlayer: SoundPlayer,
  private val timer: LevelTimer = LevelTimer(),
  private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

  private val _uiState = MutableStateFlow(GameUiState())
  val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

  private val _hapticEvents = MutableSharedFlow<SoundEvent>(extraBufferCapacity = 8)
  val hapticEvents: SharedFlow<SoundEvent> = _hapticEvents.asSharedFlow()

  val elapsedMs: StateFlow<Long> = timer.elapsedMs

  val preferences =
    repository.userPreferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = com.example.data.UserPreferences(),
    )

  private val moveHistory = ArrayList<MoveRecord>(32)
  private var loadJob: Job? = null
  private var hintJob: Job? = null
  private var timerJob: Job? = null
  private var isBoardVisible = false

  init {
    viewModelScope.launch {
      repository.userPreferences.collect { prefs ->
        soundPlayer.setEnabled(prefs.soundEnabled)
        _uiState.update { it.copy(hintsRemaining = prefs.hintBalance) }
      }
    }
  }

  private fun startTickerLoop() {
    if (timerJob?.isActive == true) return
    timerJob =
      viewModelScope.launch {
        while (isActive) {
          timer.tick()
          delay(250L)
        }
      }
  }

  private fun stopTickerLoop() {
    timerJob?.cancel()
    timerJob = null
  }

  fun onBoardVisibilityChanged(visible: Boolean) {
    isBoardVisible = visible
    val state = _uiState.value
    if (visible && !state.isLoading && !state.isWon && state.puzzle != null) {
      timer.startOrResume()
      startTickerLoop()
    } else {
      timer.pause()
      stopTickerLoop()
    }
  }

  fun loadLevel(levelNumber: Int) {
    loadJob?.cancel()
    hintJob?.cancel()
    moveHistory.clear()
    timer.reset(autoStart = false)
    _uiState.update {
      it.copy(
        isLoading = true,
        isWon = false,
        activeHint = null,
        lastHintReward = null,
        isSprintMode = false,
      )
    }

    loadJob =
      viewModelScope.launch {
        val puzzle = withContext(computeDispatcher) { PuzzleGenerator.generateLevel(levelNumber) }
        val prefs = repository.preferencesRepository.getSnapshot()
        val record = repository.getLevelRecord(levelNumber)
        val showOnboarding = levelNumber == 1 && !prefs.onboardingCompleted

        _uiState.update { prev ->
          GameUiState(
            isLoading = false,
            puzzle = puzzle,
            pieces = puzzle.pieces,
            moveCount = 0,
            undosRemaining = MAX_UNDOS_PER_STAGE,
            hintsRemaining = prefs.hintBalance,
            canUndo = false,
            activeHint = null,
            isSolvingHint = false,
            isWon = false,
            earnedStars = 0,
            lastHintReward = null,
            bestMoves = record?.bestMoves?.takeIf { it > 0 },
            bestTimeMs = record?.bestTimeMs?.takeIf { it > 0L },
            isDailyMode = false,
            isSprintMode = false,
            showOnboarding = showOnboarding,
            boardGeneration = prev.boardGeneration + 1,
          )
        }
        if (isBoardVisible) {
          timer.startOrResume()
          startTickerLoop()
        }
      }
  }

  fun loadDailyChallenge(dateIso: String = CalendarUtils.todayIso()) {
    loadJob?.cancel()
    hintJob?.cancel()
    moveHistory.clear()
    timer.reset(autoStart = false)
    _uiState.update {
      it.copy(
        isLoading = true,
        isWon = false,
        activeHint = null,
        lastHintReward = null,
        isSprintMode = false,
      )
    }

    loadJob =
      viewModelScope.launch {
        val puzzle = withContext(computeDispatcher) { PuzzleGenerator.generateDaily(dateIso) }
        val prefs = repository.preferencesRepository.getSnapshot()
        val existing = repository.getDailyRecord(dateIso)

        _uiState.update { prev ->
          GameUiState(
            isLoading = false,
            puzzle = puzzle,
            pieces = puzzle.pieces,
            moveCount = 0,
            undosRemaining = MAX_UNDOS_PER_STAGE,
            hintsRemaining = prefs.hintBalance,
            canUndo = false,
            activeHint = null,
            isSolvingHint = false,
            isWon = false,
            earnedStars = 0,
            lastHintReward = null,
            bestMoves = existing?.moves?.takeIf { it > 0 },
            bestTimeMs = existing?.timeMs?.takeIf { it > 0L },
            isDailyMode = true,
            isSprintMode = false,
            showOnboarding = false,
            boardGeneration = prev.boardGeneration + 1,
          )
        }
        if (isBoardVisible) {
          timer.startOrResume()
          startTickerLoop()
        }
      }
  }

  fun loadHintSprint() {
    loadJob?.cancel()
    hintJob?.cancel()
    moveHistory.clear()
    timer.reset(autoStart = false)
    _uiState.update {
      it.copy(
        isLoading = true,
        isWon = false,
        activeHint = null,
        lastHintReward = null,
        isSprintMode = true,
      )
    }

    loadJob =
      viewModelScope.launch {
        val prefs = repository.preferencesRepository.getSnapshot()
        val puzzle =
          withContext(computeDispatcher) {
            PuzzleGenerator.generateHintSprint(prefs.hintSprintsCompleted)
          }

        _uiState.update { prev ->
          GameUiState(
            isLoading = false,
            puzzle = puzzle,
            pieces = puzzle.pieces,
            moveCount = 0,
            undosRemaining = MAX_UNDOS_PER_STAGE,
            hintsRemaining = prefs.hintBalance,
            canUndo = false,
            activeHint = null,
            isSolvingHint = false,
            isWon = false,
            earnedStars = 0,
            lastHintReward = null,
            bestMoves = null,
            bestTimeMs = null,
            isDailyMode = false,
            isSprintMode = true,
            showOnboarding = false,
            boardGeneration = prev.boardGeneration + 1,
          )
        }
        if (isBoardVisible) {
          timer.startOrResume()
          startTickerLoop()
        }
      }
  }

  fun onInteractionStarted() {
    _hapticEvents.tryEmit(SoundEvent.PICKUP)
    if (_uiState.value.showOnboarding) {
      dismissOnboarding()
    }
  }

  fun onPiecePickup() {
    emitFeedback(SoundEvent.PICKUP)
    if (_uiState.value.showOnboarding) {
      dismissOnboarding()
    }
  }

  fun onGridCellTick() {
    emitFeedback(SoundEvent.TICK)
  }

  fun onBlockedBump() {
    emitFeedback(SoundEvent.BLOCKED)
  }

  fun commitMove(pieceId: Int, targetRow: Int, targetCol: Int) {
    commitContinuousMove(pieceId, targetRow.toFloat(), targetCol.toFloat(), hitObstacle = false)
  }

  fun commitContinuousMove(
    pieceId: Int,
    targetRowPos: Float,
    targetColPos: Float,
    hitObstacle: Boolean = false,
  ) {
    val state = _uiState.value
    val puzzle = state.puzzle ?: return
    if (state.isWon || state.isLoading) return

    val piece = state.pieces.firstOrNull { it.id == pieceId } ?: return
    if (
      kotlin.math.abs(piece.rowPos - targetRowPos) < 0.03f &&
        kotlin.math.abs(piece.colPos - targetColPos) < 0.03f
    ) {
      return
    }
    if (!BoardRules.isContinuousMoveValid(state.pieces, pieceId, targetRowPos, targetColPos)) {
      emitFeedback(SoundEvent.BLOCKED)
      return
    }

    val updatedPieces =
      BoardRules.applyContinuousMove(state.pieces, pieceId, targetRowPos, targetColPos)
    val movedPiece = updatedPieces.firstOrNull { it.id == pieceId } ?: return
    moveHistory.add(
      MoveRecord(
        pieceId = pieceId,
        fromRow = piece.row,
        fromCol = piece.col,
        toRow = movedPiece.row,
        toCol = movedPiece.col,
        fromRowPos = piece.rowPos,
        fromColPos = piece.colPos,
        toRowPos = movedPiece.rowPos,
        toColPos = movedPiece.colPos,
      )
    )
    val nextMoveCount = state.moveCount + 1
    val solved = BoardRules.isSolved(updatedPieces)

    if (state.showOnboarding) {
      dismissOnboarding()
    }

    if (solved) {
      timer.pause()
      stopTickerLoop()
      val finalTimeMs = timer.currentElapsedMs()
      val stars = BoardRules.calculateStars(nextMoveCount, puzzle.parMoves)
      if (nextMoveCount <= puzzle.parMoves) {
        emitFeedback(SoundEvent.PAR_CHIME)
      } else {
        emitFeedback(SoundEvent.VICTORY)
      }

      _uiState.update {
        it.copy(
          pieces = updatedPieces,
          moveCount = nextMoveCount,
          canUndo = false,
          activeHint = null,
          isWon = true,
          earnedStars = stars,
          bestMoves =
            it.bestMoves?.let { prev -> minOf(prev, nextMoveCount) } ?: nextMoveCount,
          bestTimeMs =
            it.bestTimeMs?.let { prev ->
              if (finalTimeMs > 0L) minOf(prev, finalTimeMs) else prev
            } ?: finalTimeMs,
        )
      }

      viewModelScope.launch {
        val reward =
          when {
            state.isSprintMode -> repository.recordHintSprintClear()
            state.isDailyMode && puzzle.dailyDateIso != null ->
              repository.recordDailyClear(
                dateIso = puzzle.dailyDateIso,
                moves = nextMoveCount,
                parMoves = puzzle.parMoves,
                elapsedMs = finalTimeMs,
              )
            puzzle.levelNumber != null ->
              repository.recordLevelClear(
                levelNumber = puzzle.levelNumber,
                tier = puzzle.tier,
                moves = nextMoveCount,
                parMoves = puzzle.parMoves,
                elapsedMs = finalTimeMs,
              )
            else -> HintRewardSummary()
          }
        _uiState.update { it.copy(lastHintReward = reward) }
      }
    } else {
      soundPlayer.play(SoundEvent.COMMIT)
      _hapticEvents.tryEmit(if (hitObstacle) SoundEvent.BLOCKED else SoundEvent.COMMIT)
      _uiState.update {
        it.copy(
          pieces = updatedPieces,
          moveCount = nextMoveCount,
          canUndo = moveHistory.isNotEmpty() && it.undosRemaining > 0,
          activeHint = null,
        )
      }
    }
  }

  fun undoLastMove() {
    val state = _uiState.value
    if (state.isWon || state.undosRemaining <= 0 || moveHistory.isEmpty()) return
    val last = moveHistory.removeAt(moveHistory.lastIndex)
    val reverted =
      state.pieces.map { p ->
        if (p.id == last.pieceId) {
          p.copy(
            row = last.fromRow,
            col = last.fromCol,
            rowPos = last.fromRowPos,
            colPos = last.fromColPos,
          )
        } else {
          p
        }
      }
    val nextUndos = state.undosRemaining - 1
    emitFeedback(SoundEvent.UNDO)
    _uiState.update {
      it.copy(
        pieces = reverted,
        moveCount = (it.moveCount - 1).coerceAtLeast(0),
        undosRemaining = nextUndos,
        canUndo = moveHistory.isNotEmpty() && nextUndos > 0,
        activeHint = null,
      )
    }
  }

  fun restartLevel() {
    val state = _uiState.value
    val puzzle = state.puzzle ?: return
    hintJob?.cancel()
    moveHistory.clear()
    timer.reset(autoStart = isBoardVisible)
    emitFeedback(SoundEvent.UNDO)
    _uiState.update {
      it.copy(
        pieces = puzzle.pieces,
        moveCount = 0,
        undosRemaining = MAX_UNDOS_PER_STAGE,
        canUndo = false,
        activeHint = null,
        isSolvingHint = false,
        isWon = false,
        earnedStars = 0,
        lastHintReward = null,
        boardGeneration = it.boardGeneration + 1,
      )
    }
  }

  fun requestGhostHint() {
    val state = _uiState.value
    if (state.isWon || state.isLoading || state.isSolvingHint || state.isSprintMode) return
    if (state.activeHint != null) {
      emitFeedback(SoundEvent.PICKUP)
      return
    }
    if (state.hintsRemaining <= 0) return

    hintJob?.cancel()
    _uiState.update { it.copy(isSolvingHint = true) }
    hintJob =
      viewModelScope.launch {
        val hint =
          withContext(computeDispatcher) { BoardSolver.solveFirstMoveContinuous(state.pieces) }
        if (hint != null && repository.spendHint()) {
          val updatedBalance = repository.preferencesRepository.getSnapshot().hintBalance
          emitFeedback(SoundEvent.PICKUP)
          _uiState.update {
            it.copy(
              isSolvingHint = false,
              activeHint = hint,
              hintsRemaining = updatedBalance,
            )
          }
        } else {
          _uiState.update { it.copy(isSolvingHint = false) }
        }
      }
  }

  fun nextLevel() {
    val currentLevel = _uiState.value.puzzle?.levelNumber ?: return
    loadLevel(currentLevel + 1)
  }

  private fun dismissOnboarding() {
    _uiState.update { it.copy(showOnboarding = false) }
    viewModelScope.launch { repository.preferencesRepository.markOnboardingCompleted() }
  }

  private fun emitFeedback(event: SoundEvent) {
    soundPlayer.play(event)
    _hapticEvents.tryEmit(event)
  }

  override fun onCleared() {
    timer.pause()
    timerJob?.cancel()
    loadJob?.cancel()
    hintJob?.cancel()
  }

  class Factory(
    private val repository: UnblockRepository,
    private val soundPlayer: SoundPlayer,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      GameViewModel(repository, soundPlayer) as T
  }
}
