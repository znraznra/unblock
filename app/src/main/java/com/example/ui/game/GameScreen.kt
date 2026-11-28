package com.example.ui.game

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.TactileHaptics
import com.example.ui.theme.LocalUnblockPalette

@Composable
fun GameScreen(
  viewModel: GameViewModel,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val elapsedMs by viewModel.elapsedMs.collectAsStateWithLifecycle()
  val palette = LocalUnblockPalette.current
  val view = LocalView.current
  val lifecycleOwner = LocalLifecycleOwner.current

  LaunchedEffect(prefs.hapticsEnabled) {
    viewModel.hapticEvents.collect { event ->
      TactileHaptics.perform(view, event, prefs.hapticsEnabled)
    }
  }

  DisposableEffect(lifecycleOwner) {
    viewModel.onBoardVisibilityChanged(true)
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> viewModel.onBoardVisibilityChanged(true)
        Lifecycle.Event.ON_PAUSE -> viewModel.onBoardVisibilityChanged(false)
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      viewModel.onBoardVisibilityChanged(false)
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  Box(modifier = modifier.fillMaxSize().background(palette.background)) {
    if (uiState.isLoading || uiState.puzzle == null) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = palette.primary)
      }
    } else {
      val puzzle = uiState.puzzle!!
      BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        val isWideLayout = maxWidth >= 640.dp && maxWidth > maxHeight * 0.95f

        if (isWideLayout) {
          // Adaptive Two-Pane Layout for Tablets, Foldables & Landscape
          Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier.weight(1.15f).fillMaxHeight(),
              contentAlignment = Alignment.Center,
            ) {
              PuzzleBoard(
                pieces = uiState.pieces,
                boardGeneration = uiState.boardGeneration,
                isWon = uiState.isWon,
                activeHint = uiState.activeHint,
                showOnboarding = uiState.showOnboarding,
                colorblindPatternsEnabled = prefs.colorblindPatternsEnabled,
                onPiecePickup = viewModel::onPiecePickup,
                onGridCellTick = viewModel::onGridCellTick,
                onBlockedBump = viewModel::onBlockedBump,
                onCommitMove = viewModel::commitContinuousMove,
                modifier = Modifier.padding(8.dp),
              )
            }
            Column(
              modifier = Modifier.weight(0.85f).widthIn(max = 380.dp),
              verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              GameHeaderBar(
                uiState = uiState,
                elapsedMs = elapsedMs,
                timerEnabled = prefs.timerEnabled,
                onNavigateBack = onNavigateBack,
              )
              StatsStrip(
                uiState = uiState,
                elapsedMs = elapsedMs,
                timerEnabled = prefs.timerEnabled,
              )
              TacticalControlDock(
                uiState = uiState,
                onUndo = viewModel::undoLastMove,
                onRestart = viewModel::restartLevel,
                onHint = viewModel::requestGhostHint,
              )
            }
          }
        } else {
          // Portrait / Compact Handheld Layout
          Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              GameHeaderBar(
                uiState = uiState,
                elapsedMs = elapsedMs,
                timerEnabled = prefs.timerEnabled,
                onNavigateBack = onNavigateBack,
              )
              StatsStrip(
                uiState = uiState,
                elapsedMs = elapsedMs,
                timerEnabled = prefs.timerEnabled,
              )
            }

            Box(
              modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp),
              contentAlignment = Alignment.Center,
            ) {
              PuzzleBoard(
                pieces = uiState.pieces,
                boardGeneration = uiState.boardGeneration,
                isWon = uiState.isWon,
                activeHint = uiState.activeHint,
                showOnboarding = uiState.showOnboarding,
                colorblindPatternsEnabled = prefs.colorblindPatternsEnabled,
                onPiecePickup = viewModel::onPiecePickup,
                onGridCellTick = viewModel::onGridCellTick,
                onBlockedBump = viewModel::onBlockedBump,
                onCommitMove = viewModel::commitContinuousMove,
                modifier = Modifier.widthIn(max = 460.dp),
              )
            }

            TacticalControlDock(
              uiState = uiState,
              onUndo = viewModel::undoLastMove,
              onRestart = viewModel::restartLevel,
              onHint = viewModel::requestGhostHint,
              modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp).padding(bottom = 8.dp),
            )
          }
        }
      }

      // Celebratory Confetti + Victory Overlay
      ConfettiBurst(active = uiState.isWon, colors = palette.confettiColors)

      AnimatedVisibility(
        visible = uiState.isWon,
        enter = fadeIn(tween(240)) + scaleIn(initialScale = 0.92f),
        modifier = Modifier.align(Alignment.Center).padding(24.dp),
      ) {
        VictoryCard(
          uiState = uiState,
          elapsedMs = elapsedMs,
          timerEnabled = prefs.timerEnabled,
          onReplay = viewModel::restartLevel,
          onNextLevel = viewModel::nextLevel,
          onBack = onNavigateBack,
        )
      }
    }
  }
}

@Composable
private fun GameHeaderBar(
  uiState: GameUiState,
  elapsedMs: Long,
  timerEnabled: Boolean,
  onNavigateBack: () -> Unit,
) {
  val puzzle = uiState.puzzle ?: return
  val palette = LocalUnblockPalette.current

  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      IconButton(
        onClick = onNavigateBack,
        modifier = Modifier.size(48.dp).testTag("game_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = stringResource(R.string.cd_back),
          tint = palette.onBackground,
        )
      }
      Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text =
              if (uiState.isDailyMode) {
                "Daily Puzzle"
              } else {
                "Level ${puzzle.levelNumber ?: 1}"
              },
            style = MaterialTheme.typography.titleLarge,
            color = palette.onBackground,
          )
          Surface(
            color = palette.surfaceVariant,
            shape = RoundedCornerShape(8.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              if (uiState.isDailyMode) {
                Icon(
                  imageVector = Icons.Rounded.CalendarToday,
                  contentDescription = null,
                  tint = palette.primary,
                  modifier = Modifier.size(12.dp),
                )
              }
              Text(
                text = puzzle.tier.label,
                style = MaterialTheme.typography.labelSmall,
                color = palette.onSurface,
              )
            }
          }
        }
        if (uiState.isDailyMode && puzzle.dailyDateIso != null) {
          Text(
            text = puzzle.dailyDateIso,
            style = MaterialTheme.typography.labelSmall,
            color = palette.onSurfaceMuted,
          )
        }
      }
    }

    if (timerEnabled) {
      Surface(
        color = palette.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.testTag("game_timer_chip"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Timer,
            contentDescription = null,
            tint = palette.onSurfaceMuted,
            modifier = Modifier.size(15.dp),
          )
          Text(
            text = LevelTimer.formatMillis(elapsedMs),
            style = MaterialTheme.typography.labelMedium,
            color = palette.onSurface,
          )
        }
      }
    }
  }
}

@Composable
private fun StatsStrip(
  uiState: GameUiState,
  elapsedMs: Long,
  timerEnabled: Boolean,
) {
  val puzzle = uiState.puzzle ?: return
  val palette = LocalUnblockPalette.current

  Surface(
    color = palette.surface,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      StatColumn(
        label = "MOVES",
        value = "${uiState.moveCount}",
        valueColor =
          if (uiState.moveCount <= puzzle.parMoves) palette.onSurface else palette.primary,
        modifier = Modifier.testTag("moves_counter"),
      )
      StatColumn(
        label = "PAR",
        value = "${puzzle.parMoves}",
        valueColor = palette.accentSuccess,
      )
      StatColumn(
        label = "BEST",
        value =
          buildString {
            append(uiState.bestMoves?.toString() ?: "—")
            if (timerEnabled && uiState.bestTimeMs != null) {
              append(" · ${LevelTimer.formatMillis(uiState.bestTimeMs)}")
            }
          },
        valueColor = palette.onSurfaceMuted,
      )
    }
  }
}

@Composable
private fun StatColumn(
  label: String,
  value: String,
  valueColor: androidx.compose.ui.graphics.Color,
  modifier: Modifier = Modifier,
) {
  val palette = LocalUnblockPalette.current
  Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = palette.onSurfaceMuted,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      color = valueColor,
    )
  }
}

@Composable
private fun TacticalControlDock(
  uiState: GameUiState,
  onUndo: () -> Unit,
  onRestart: () -> Unit,
  onHint: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalUnblockPalette.current
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    FilledTonalButton(
      onClick = onUndo,
      enabled = uiState.canUndo && !uiState.isWon,
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.weight(1f).height(52.dp).testTag("undo_button"),
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.Undo,
        contentDescription = stringResource(R.string.cd_undo),
        modifier = Modifier.size(18.dp),
      )
      Spacer(Modifier.width(6.dp))
      Text(text = "Undo (${uiState.undosRemaining})", maxLines = 1)
    }

    OutlinedButton(
      onClick = onRestart,
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.weight(0.9f).height(52.dp).testTag("restart_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Refresh,
        contentDescription = stringResource(R.string.cd_restart),
        modifier = Modifier.size(18.dp),
      )
      Spacer(Modifier.width(6.dp))
      Text(text = "Restart", maxLines = 1)
    }

    Button(
      onClick = onHint,
      enabled = uiState.hintsRemaining > 0 && !uiState.isWon && !uiState.isSolvingHint,
      colors =
        ButtonDefaults.buttonColors(
          containerColor = palette.accentHint,
          contentColor = palette.onPrimary,
        ),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.weight(1f).height(52.dp).testTag("hint_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.AutoFixHigh,
        contentDescription = stringResource(R.string.cd_hint),
        modifier = Modifier.size(18.dp),
      )
      Spacer(Modifier.width(6.dp))
      Text(text = "Hint (${uiState.hintsRemaining})", maxLines = 1)
    }
  }
}

@Composable
private fun VictoryCard(
  uiState: GameUiState,
  elapsedMs: Long,
  timerEnabled: Boolean,
  onReplay: () -> Unit,
  onNextLevel: () -> Unit,
  onBack: () -> Unit,
) {
  val puzzle = uiState.puzzle ?: return
  val palette = LocalUnblockPalette.current
  val isPar = uiState.moveCount <= puzzle.parMoves

  Card(
    shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.cardColors(containerColor = palette.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 16.dp),
    modifier =
      Modifier.widthIn(max = 380.dp)
        .fillMaxWidth()
        .border(1.5.dp, palette.primary.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
        .testTag("victory_card"),
  ) {
    Column(
      modifier = Modifier.padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Badge(containerColor = if (isPar) palette.accentSuccess else palette.primary) {
        Text(
          text = if (isPar) "PAR EFFICIENCY" else "STAGE CLEARED",
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          color = palette.onPrimary,
        )
      }

      Text(
        text = if (uiState.isDailyMode) "Daily Complete!" else "Level ${puzzle.levelNumber} Cleared!",
        style = MaterialTheme.typography.headlineMedium,
        color = palette.onSurface,
      )

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (s in 1..3) {
          Icon(
            imageVector =
              if (s <= uiState.earnedStars) Icons.Rounded.Star else Icons.Rounded.StarOutline,
            contentDescription = null,
            tint = if (s <= uiState.earnedStars) palette.accentStar else palette.onSurfaceMuted,
            modifier = Modifier.size(34.dp),
          )
        }
      }

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceVariant)
            .padding(14.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
      ) {
        StatColumn("MOVES", "${uiState.moveCount}", palette.onSurface)
        StatColumn("PAR", "${puzzle.parMoves}", palette.accentSuccess)
        if (timerEnabled) {
          StatColumn("TIME", LevelTimer.formatMillis(elapsedMs), palette.onSurface)
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onReplay,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).height(48.dp).testTag("victory_replay_button"),
        ) {
          Text("Replay")
        }
        if (!uiState.isDailyMode) {
          Button(
            onClick = onNextLevel,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1.3f).height(48.dp).testTag("victory_next_button"),
          ) {
            Text("Next Level")
            Spacer(Modifier.width(6.dp))
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
          }
        } else {
          Button(
            onClick = onBack,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1.3f).height(48.dp),
          ) {
            Text("Done")
          }
        }
      }
    }
  }
}
