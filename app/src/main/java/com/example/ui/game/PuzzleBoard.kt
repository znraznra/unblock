package com.example.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationEndReason
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.BlockPiece
import com.example.engine.BoardRules
import com.example.engine.EXIT_COL
import com.example.engine.EXIT_ROW
import com.example.engine.GRID_SIZE
import com.example.engine.HintMove
import com.example.engine.Orientation
import com.example.ui.theme.LocalUnblockPalette
import com.example.ui.theme.UnblockPalette
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun PuzzleBoard(
  pieces: List<BlockPiece>,
  boardGeneration: Int,
  isWon: Boolean,
  activeHint: HintMove?,
  showOnboarding: Boolean,
  colorblindPatternsEnabled: Boolean,
  onPieceTouch: () -> Unit,
  onBlockedBump: () -> Unit,
  onCommitMove: (pieceId: Int, targetRowPos: Float, targetColPos: Float, hitObstacle: Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalUnblockPalette.current
  val currentIsWon by rememberUpdatedState(isWon)
  val currentOnTouch by rememberUpdatedState(onPieceTouch)
  val currentOnBlocked by rememberUpdatedState(onBlockedBump)
  val currentOnCommit by rememberUpdatedState(onCommitMove)
  val density = LocalDensity.current
  val glideScope = rememberCoroutineScope()

  // Local immediate board snapshot keeps rapid sequential drags/flicks 100% consistent
  var workingPieces by remember(boardGeneration) { mutableStateOf(pieces) }

  val exitSlideOut = remember(boardGeneration) { Animatable(0f) }
  LaunchedEffect(isWon, boardGeneration) {
    if (isWon) {
      exitSlideOut.animateTo(
        targetValue = 2.4f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
      )
    } else {
      exitSlideOut.snapTo(0f)
    }
  }

  // Stationary board-level continuous drag & zero-resistance inertia state (layout-phase offset)
  var activeMovingPieceId by remember(boardGeneration) { mutableStateOf<Int?>(null) }
  val activeMovingPxState = remember(boardGeneration) { mutableFloatStateOf(0f) }
  var glideJob by remember(boardGeneration) { mutableStateOf<Job?>(null) }
  val releaseSeedPx = remember(boardGeneration) { mutableStateMapOf<Int, Float>() }

  LaunchedEffect(pieces, boardGeneration) {
    if (workingPieces != pieces) {
      glideJob?.cancel()
      glideJob = null
      activeMovingPieceId = null
      workingPieces = pieces
    }
  }

  DisposableEffect(boardGeneration) {
    onDispose {
      glideJob?.cancel()
    }
  }

  BoxWithConstraints(
    modifier =
      modifier
        .aspectRatio(1f)
        .testTag("puzzle_board"),
    contentAlignment = Alignment.Center,
  ) {
    val outerSizeDp = minOf(maxWidth, maxHeight)
    val framePaddingDp = 12.dp
    val gridSizeDp = (outerSizeDp - framePaddingDp * 2).coerceAtLeast(120.dp)
    val cellSizeDp = gridSizeDp / GRID_SIZE
    val cellSizePx = with(density) { cellSizeDp.toPx() }
    val framePaddingPx = with(density) { framePaddingDp.toPx() }

    val hintPulse =
      if (activeHint != null) {
        val transition = rememberInfiniteTransition(label = "hintPulse")
        transition.animateFloat(
          initialValue = 0.45f,
          targetValue = 1.0f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(750, easing = FastOutSlowInEasing),
              repeatMode = RepeatMode.Reverse,
            ),
          label = "hintAlpha",
        ).value
      } else {
        0f
      }

    // Recessed frame + 6x6 grid sockets + Row 2 open right-edge exit notch
    Box(
      modifier =
        Modifier.size(outerSizeDp)
          .shadow(12.dp, RoundedCornerShape(22.dp))
          .clip(RoundedCornerShape(22.dp))
          .background(palette.boardFrame)
    ) {
      val exitCd = stringResource(R.string.cd_exit_notch)
      Canvas(modifier = Modifier.fillMaxSize().semantics { contentDescription = exitCd }) {
        val trayLeft = framePaddingPx
        val trayTop = framePaddingPx
        val traySize = cellSizePx * GRID_SIZE

        // Recessed inner tray
        drawRoundRect(
          color = palette.boardTray,
          topLeft = Offset(trayLeft - 3f, trayTop - 3f),
          size = Size(traySize + 6f, traySize + 6f),
          cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
        )

        // Open exit notch cut through the right frame at EXIT_ROW (row 2)
        val exitTop = trayTop + EXIT_ROW * cellSizePx
        drawRect(
          color = palette.boardTray,
          topLeft = Offset(trayLeft + traySize - 2f, exitTop + 2f),
          size = Size(framePaddingPx + 8f, cellSizePx - 4f),
        )
        drawRect(
          brush =
            Brush.horizontalGradient(
              colors = listOf(Color.Transparent, palette.boardExitGlow.copy(alpha = 0.45f)),
              startX = trayLeft + traySize - cellSizePx * 0.2f,
              endX = size.width,
            ),
          topLeft = Offset(trayLeft + traySize - cellSizePx * 0.2f, exitTop + 4f),
          size = Size(framePaddingPx + cellSizePx * 0.2f, cellSizePx - 8f),
        )

        val chevronCenterX = trayLeft + traySize + framePaddingPx * 0.5f
        val chevronCenterY = exitTop + cellSizePx * 0.5f
        val chevSize = framePaddingPx * 0.26f
        val chevPath =
          Path().apply {
            moveTo(chevronCenterX - chevSize, chevronCenterY - chevSize)
            lineTo(chevronCenterX + chevSize * 0.4f, chevronCenterY)
            lineTo(chevronCenterX - chevSize, chevronCenterY + chevSize)
          }
        drawPath(
          path = chevPath,
          color = palette.boardExitGlow,
          style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        val socketGap = 3.dp.toPx()
        val socketRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        for (r in 0 until GRID_SIZE) {
          for (c in 0 until GRID_SIZE) {
            drawRoundRect(
              color = palette.boardCellSocket,
              topLeft =
                Offset(trayLeft + c * cellSizePx + socketGap, trayTop + r * cellSizePx + socketGap),
              size = Size(cellSizePx - socketGap * 2, cellSizePx - socketGap * 2),
              cornerRadius = socketRadius,
            )
          }
        }
      }

      // Stationary inner 6x6 grid container handling zero-resistance drag + inertia + impact thud
      Box(
        modifier =
          Modifier.padding(framePaddingDp)
            .size(gridSizeDp)
            .pointerInput(boardGeneration, cellSizePx) {
              if (cellSizePx <= 0f) return@pointerInput
              val glideVelocityThreshold = cellSizePx * 0.45f

              fun finalizeMove(piece: BlockPiece, finalPx: Float, hitObstacle: Boolean) {
                val finalPos = finalPx / cellSizePx
                val isHoriz = piece.orientation == Orientation.HORIZONTAL
                val startPos = if (isHoriz) piece.colPos else piece.rowPos
                val targetRowPos = if (isHoriz) piece.rowPos else finalPos
                val targetColPos = if (isHoriz) finalPos else piece.colPos

                releaseSeedPx[piece.id] = finalPx
                if (abs(finalPos - startPos) >= 0.03f) {
                  workingPieces =
                    BoardRules.applyContinuousMove(
                      workingPieces,
                      piece.id,
                      targetRowPos,
                      targetColPos,
                    )
                  currentOnCommit(piece.id, targetRowPos, targetColPos, hitObstacle)
                }
                activeMovingPieceId = null
              }

              awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (currentIsWon) return@awaitEachGesture

                // If another piece was still gliding, stop it cleanly where it is right now
                val ongoingGlide = glideJob
                val prevId = activeMovingPieceId
                if (ongoingGlide != null && ongoingGlide.isActive && prevId != null) {
                  ongoingGlide.cancel()
                  glideJob = null
                  workingPieces.firstOrNull { it.id == prevId }?.let { prevPiece ->
                    finalizeMove(prevPiece, activeMovingPxState.floatValue, hitObstacle = false)
                  }
                }

                val hitCol = down.position.x / cellSizePx
                val hitRow = down.position.y / cellSizePx
                val piece =
                  workingPieces.firstOrNull { p ->
                    val w = if (p.orientation == Orientation.HORIZONTAL) p.length.toFloat() else 1f
                    val h = if (p.orientation == Orientation.VERTICAL) p.length.toFloat() else 1f
                    hitCol >= p.colPos - 0.1f &&
                      hitCol <= p.colPos + w + 0.1f &&
                      hitRow >= p.rowPos - 0.1f &&
                      hitRow <= p.rowPos + h + 0.1f
                  } ?: return@awaitEachGesture

                down.consume()
                // Haptic feedback once on initial tile touch/tap
                currentOnTouch()

                val isHoriz = piece.orientation == Orientation.HORIZONTAL
                val startPos = if (isHoriz) piece.colPos else piece.rowPos
                val startPx = startPos * cellSizePx
                val dragBounds = BoardRules.computeContinuousBounds(workingPieces, piece.id)
                val minPx = dragBounds.start * cellSizePx
                val maxPx = dragBounds.endInclusive * cellSizePx

                // Short-window impulse history avoids 100ms-hold velocity lag on quick flicks
                val maxSamples = 12
                val sampleTimes = LongArray(maxSamples)
                val samplePos = FloatArray(maxSamples)
                var sampleCount = 0
                fun recordSample(timeMs: Long, posPx: Float) {
                  val idx = sampleCount % maxSamples
                  sampleTimes[idx] = timeMs
                  samplePos[idx] = posPx
                  sampleCount++
                }
                recordSample(down.uptimeMillis, startPx)

                var clampedPx = startPx
                var lastMoveUptime = down.uptimeMillis
                var upUptime = down.uptimeMillis
                var pushedBlocked = false

                activeMovingPieceId = piece.id
                activeMovingPxState.floatValue = startPx

                while (true) {
                  val event = awaitPointerEvent()
                  val change =
                    event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                  if (change == null) break

                  val deltaFromDown =
                    if (isHoriz) {
                      change.position.x - down.position.x
                    } else {
                      change.position.y - down.position.y
                    }
                  val rawPx = startPx + deltaFromDown
                  if (rawPx < minPx - 6f || rawPx > maxPx + 6f) {
                    pushedBlocked = true
                  }

                  clampedPx = rawPx.coerceIn(minPx, maxPx)
                  activeMovingPxState.floatValue = clampedPx

                  val prevSamplePx = samplePos[(sampleCount - 1) % maxSamples]
                  if (change.pressed || abs(clampedPx - prevSamplePx) > 1f) {
                    recordSample(change.uptimeMillis, clampedPx)
                    lastMoveUptime = change.uptimeMillis
                  }

                  if (!change.pressed) {
                    upUptime = change.uptimeMillis
                    break
                  }
                  change.consume()

                  // Immediate exit trigger if user slides target block straight to the exit notch
                  if (piece.isTarget && (clampedPx / cellSizePx) >= EXIT_COL - 0.12f) {
                    break
                  }
                }

                // Target reached the exit notch during drag
                if (piece.isTarget && (clampedPx / cellSizePx) >= EXIT_COL - 0.12f) {
                  finalizeMove(piece, EXIT_COL * cellSizePx, hitObstacle = false)
                  return@awaitEachGesture
                }

                // Compute pure instantaneous release velocity over recent 65ms impulse window
                val axisVelocity =
                  if (sampleCount < 2 || (upUptime - lastMoveUptime) > 50L) {
                    0f
                  } else {
                    val lastIdx = (sampleCount - 1) % maxSamples
                    val tLast = sampleTimes[lastIdx]
                    val xLast = samplePos[lastIdx]
                    val oldestIdxAvailable = maxOf(0, sampleCount - maxSamples)
                    var refIdx = lastIdx
                    for (k in (sampleCount - 2) downTo oldestIdxAvailable) {
                      val idx = k % maxSamples
                      val age = tLast - sampleTimes[idx]
                      if (age <= 65L) {
                        refIdx = idx
                      } else {
                        break
                      }
                    }
                    val dtMs = (tLast - sampleTimes[refIdx]).coerceAtLeast(4L)
                    if (refIdx != lastIdx && dtMs <= 75L) {
                      ((xLast - samplePos[refIdx]) / dtMs) * 1000f
                    } else {
                      0f
                    }
                  }

                // Smooth low-friction inertia glide on flick, stopping dead on contact with a haptic thud
                val canGlide =
                  abs(axisVelocity) > glideVelocityThreshold &&
                    ((axisVelocity > 0f && clampedPx < maxPx - 0.5f) ||
                      (axisVelocity < 0f && clampedPx > minPx + 0.5f))

                if (canGlide) {
                  val initialPx = clampedPx
                  glideJob =
                    glideScope.launch {
                      val decayAnim = Animatable(initialPx)
                      decayAnim.updateBounds(lowerBound = minPx, upperBound = maxPx)
                      val endResult =
                        decayAnim.animateDecay(
                          initialVelocity = axisVelocity,
                          animationSpec =
                            exponentialDecay(
                              frictionMultiplier = 0.68f,
                              absVelocityThreshold = 12f,
                            ),
                        ) {
                          activeMovingPxState.floatValue = value
                        }
                      val settledPx = decayAnim.value.coerceIn(minPx, maxPx)
                      val hitWall = endResult.endReason == AnimationEndReason.BoundReached
                      finalizeMove(piece, settledPx, hitObstacle = hitWall)
                    }
                } else {
                  // Stop cleanly right where the finger released — play sound + thud once after motion
                  val moved = abs(clampedPx - startPx) >= 0.03f * cellSizePx
                  if (!moved && pushedBlocked) {
                    currentOnBlocked()
                  }
                  val touchedBound =
                    moved && (clampedPx <= minPx + 0.5f || clampedPx >= maxPx - 0.5f)
                  finalizeMove(piece, clampedPx, hitObstacle = pushedBlocked || touchedBound)
                }
              }
            }
      ) {
        // Ghost Hint target silhouette
        if (activeHint != null) {
          val hintedPiece = workingPieces.firstOrNull { it.id == activeHint.pieceId }
          if (hintedPiece != null) {
            val ghostPad = 3.dp
            val ghostWidth =
              cellSizeDp *
                (if (hintedPiece.orientation == Orientation.HORIZONTAL) hintedPiece.length else 1) -
                ghostPad * 2
            val ghostHeight =
              cellSizeDp *
                (if (hintedPiece.orientation == Orientation.VERTICAL) hintedPiece.length else 1) -
                ghostPad * 2

            Box(
              modifier =
                Modifier.offset(
                    x = cellSizeDp * activeHint.toCol + ghostPad,
                    y = cellSizeDp * activeHint.toRow + ghostPad,
                  )
                  .size(width = ghostWidth, height = ghostHeight)
                  .clip(RoundedCornerShape(10.dp))
                  .background(palette.accentHint.copy(alpha = 0.22f * hintPulse))
                  .border(
                    width = 2.dp,
                    color = palette.accentHint.copy(alpha = 0.85f * hintPulse),
                    shape = RoundedCornerShape(10.dp),
                  )
                  .testTag("ghost_hint_target")
            )
          }
        }

        // Sliding Pieces — read activeMovingPxState inside Modifier.offset only (zero recomposition lag)
        workingPieces.forEach { piece ->
          key(piece.id, boardGeneration) {
            val isMovingThis = activeMovingPieceId == piece.id
            val isHinted = activeHint?.pieceId == piece.id
            val extraExitOffsetPx =
              if (piece.isTarget && isWon) exitSlideOut.value * cellSizePx else 0f

            SlidingBlockView(
              piece = piece,
              cellSizePx = cellSizePx,
              palette = palette,
              isDragging = isMovingThis,
              dragOverrideProvider = {
                if (activeMovingPieceId == piece.id) activeMovingPxState.floatValue else null
              },
              releaseSeedPx = releaseSeedPx[piece.id],
              onReleaseSeedConsumed = { releaseSeedPx.remove(piece.id) },
              isHinted = isHinted,
              hintPulse = hintPulse,
              colorblindPatternsEnabled = colorblindPatternsEnabled,
              extraExitOffsetPx = extraExitOffsetPx,
            )
          }
        }

        // Directional arrow overlay for Ghost Hint
        if (activeHint != null) {
          val hintedPiece = workingPieces.firstOrNull { it.id == activeHint.pieceId }
          if (hintedPiece != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
              val halfW =
                (if (hintedPiece.orientation == Orientation.HORIZONTAL) hintedPiece.length else 1) *
                  cellSizePx *
                  0.5f
              val halfH =
                (if (hintedPiece.orientation == Orientation.VERTICAL) hintedPiece.length else 1) *
                  cellSizePx *
                  0.5f
              val start =
                Offset(
                  hintedPiece.colPos * cellSizePx + halfW,
                  hintedPiece.rowPos * cellSizePx + halfH,
                )
              val end =
                Offset(
                  activeHint.toCol * cellSizePx + halfW,
                  activeHint.toRow * cellSizePx + halfH,
                )
              val arrowColor = palette.accentHint.copy(alpha = 0.92f * hintPulse)
              drawLine(
                color = arrowColor,
                start = start,
                end = end,
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
              )
              val dx = end.x - start.x
              val dy = end.y - start.y
              val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
              val ux = dx / len
              val uy = dy / len
              val headLen = 11.dp.toPx()
              val p1 =
                Offset(
                  end.x - ux * headLen - uy * headLen * 0.55f,
                  end.y - uy * headLen + ux * headLen * 0.55f,
                )
              val p2 =
                Offset(
                  end.x - ux * headLen + uy * headLen * 0.55f,
                  end.y - uy * headLen - ux * headLen * 0.55f,
                )
              drawLine(arrowColor, end, p1, strokeWidth = 3.5.dp.toPx(), cap = StrokeCap.Round)
              drawLine(arrowColor, end, p2, strokeWidth = 3.5.dp.toPx(), cap = StrokeCap.Round)
            }
          }
        }

        // Zero-text Level 1 animated gesture tutorial overlay
        if (showOnboarding && !isWon) {
          LevelOneGestureOverlay(
            pieces = workingPieces,
            cellSizeDp = cellSizeDp,
            palette = palette,
          )
        }
      }
    }
  }
}

@Composable
private fun SlidingBlockView(
  piece: BlockPiece,
  cellSizePx: Float,
  palette: UnblockPalette,
  isDragging: Boolean,
  dragOverrideProvider: () -> Float?,
  releaseSeedPx: Float?,
  onReleaseSeedConsumed: () -> Unit,
  isHinted: Boolean,
  hintPulse: Float,
  colorblindPatternsEnabled: Boolean,
  extraExitOffsetPx: Float,
) {
  val isHorizontal = piece.orientation == Orientation.HORIZONTAL
  val widthCells = if (isHorizontal) piece.length else 1
  val heightCells = if (isHorizontal) 1 else piece.length

  val targetAxisPos = if (isHorizontal) piece.colPos else piece.rowPos
  val targetPx = targetAxisPos * cellSizePx
  val animPx = remember { Animatable(targetPx) }

  LaunchedEffect(isDragging, targetPx, cellSizePx) {
    if (!isDragging) {
      if (releaseSeedPx != null) {
        animPx.snapTo(releaseSeedPx)
        onReleaseSeedConsumed()
      }
      if (abs(animPx.value - targetPx) > 0.5f) {
        // Monotonic ease-out tween for undo/external position changes — zero overshoot/rebound
        animPx.animateTo(
          targetValue = targetPx,
          animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        )
      } else {
        animPx.snapTo(targetPx)
      }
    }
  }

  val fixedAxisPx = (if (isHorizontal) piece.rowPos else piece.colPos) * cellSizePx

  val density = LocalDensity.current
  val padPx = with(density) { 3.dp.toPx() }
  val widthDp = with(density) { (widthCells * cellSizePx - padPx * 2).toDp() }
  val heightDp = with(density) { (heightCells * cellSizePx - padPx * 2).toDp() }

  val baseColor =
    when {
      piece.isTarget -> palette.targetBlock
      piece.length == 3 -> palette.blockerHeavy
      isHorizontal -> palette.blockerHorizontal
      else -> palette.blockerVertical
    }
  val borderColor =
    when {
      isHinted -> palette.accentHint.copy(alpha = 0.95f * hintPulse)
      piece.isTarget -> palette.targetBlockBorder
      else -> palette.blockerBorder
    }

  val blockDescription =
    when {
      piece.isTarget -> stringResource(R.string.cd_target_block)
      isHorizontal -> stringResource(R.string.cd_blocker_horizontal)
      else -> stringResource(R.string.cd_blocker_vertical)
    }

  Box(
    modifier =
      Modifier.offset {
          val liveAxisPx = (dragOverrideProvider() ?: releaseSeedPx ?: animPx.value) + extraExitOffsetPx
          val offsetX = if (isHorizontal) liveAxisPx.roundToInt() else fixedAxisPx.roundToInt()
          val offsetY = if (isHorizontal) fixedAxisPx.roundToInt() else liveAxisPx.roundToInt()
          IntOffset(offsetX + padPx.roundToInt(), offsetY + padPx.roundToInt())
        }
        .size(width = widthDp, height = heightDp)
        .shadow(
          elevation = if (isDragging || piece.isTarget) 8.dp else 4.dp,
          shape = RoundedCornerShape(10.dp),
        )
        .clip(RoundedCornerShape(10.dp))
        .background(
          if (piece.isTarget) {
            Brush.verticalGradient(listOf(palette.targetBlockHighlight, palette.targetBlock))
          } else {
            Brush.verticalGradient(listOf(baseColor.copy(alpha = 0.96f), baseColor))
          }
        )
        .border(
          width = if (isHinted) 2.5.dp else 1.2.dp,
          color = borderColor,
          shape = RoundedCornerShape(10.dp),
        )
        .semantics { contentDescription = blockDescription }
        .testTag(if (piece.isTarget) "target_block" else "blocker_${piece.id}")
  ) {
    // Tactile colorblind patterns + Target Block directional chevron emblem
    Canvas(modifier = Modifier.fillMaxSize()) {
      if (colorblindPatternsEnabled) {
        if (piece.isTarget) {
          val cx = size.width * 0.52f
          val cy = size.height * 0.5f
          val s = minOf(size.height, size.width) * 0.17f
          val stroke = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
          val chev1 =
            Path().apply {
              moveTo(cx - s * 1.4f, cy - s)
              lineTo(cx - s * 0.4f, cy)
              lineTo(cx - s * 1.4f, cy + s)
            }
          val chev2 =
            Path().apply {
              moveTo(cx + s * 0.1f, cy - s)
              lineTo(cx + s * 1.1f, cy)
              lineTo(cx + s * 0.1f, cy + s)
            }
          drawPath(chev1, color = Color.White.copy(alpha = 0.85f), style = stroke)
          drawPath(chev2, color = Color.White.copy(alpha = 0.85f), style = stroke)
        } else if (isHorizontal) {
          val lineStroke = 1.6.dp.toPx()
          val insetX = size.width * 0.16f
          for (frac in floatArrayOf(0.32f, 0.5f, 0.68f)) {
            val y = size.height * frac
            drawLine(
              color = palette.blockerGrain,
              start = Offset(insetX, y),
              end = Offset(size.width - insetX, y),
              strokeWidth = lineStroke,
              cap = StrokeCap.Round,
            )
          }
        } else {
          val lineStroke = 1.6.dp.toPx()
          val insetY = size.height * 0.16f
          for (frac in floatArrayOf(0.32f, 0.5f, 0.68f)) {
            val x = size.width * frac
            drawLine(
              color = palette.blockerGrain,
              start = Offset(x, insetY),
              end = Offset(x, size.height - insetY),
              strokeWidth = lineStroke,
              cap = StrokeCap.Round,
            )
          }
        }
      }
    }
  }
}

/**
 * Zero-text animated gesture onboarding overlay on Level 1 demonstrating dragging a blocker or the
 * coral target block toward the exit notch.
 */
@Composable
private fun LevelOneGestureOverlay(
  pieces: List<BlockPiece>,
  cellSizeDp: androidx.compose.ui.unit.Dp,
  palette: UnblockPalette,
) {
  val target = pieces.firstOrNull { it.isTarget } ?: return
  val firstHint = remember(pieces) { com.example.engine.BoardSolver.solveFirstMoveContinuous(pieces) }
  val transition = rememberInfiniteTransition(label = "onboarding")
  val slideFraction by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "onboardingSlide",
    )

  val fromRow = firstHint?.fromRow ?: target.row
  val fromCol = firstHint?.fromCol ?: target.col
  val toRow = firstHint?.toRow ?: EXIT_ROW
  val toCol = firstHint?.toCol ?: EXIT_COL

  val curRow = fromRow + (toRow - fromRow) * slideFraction
  val curCol = fromCol + (toCol - fromCol) * slideFraction

  Box(
    modifier =
      Modifier.offset(
          x = cellSizeDp * (curCol + 0.55f),
          y = cellSizeDp * (curRow + 0.25f),
        )
        .size(38.dp)
        .clip(RoundedCornerShape(19.dp))
        .background(palette.surface.copy(alpha = 0.88f))
        .border(1.5.dp, palette.accentHint, RoundedCornerShape(19.dp))
        .testTag("onboarding_gesture_overlay"),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector =
        if (fromRow == toRow) Icons.Rounded.SwipeRight else Icons.Rounded.TouchApp,
      contentDescription = null,
      tint = palette.accentHint,
      modifier = Modifier.size(22.dp),
    )
  }
}
