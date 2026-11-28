package com.example.engine

const val GRID_SIZE = 6
const val EXIT_ROW = 2
const val EXIT_COL = 4

enum class Orientation {
  HORIZONTAL,
  VERTICAL,
}

enum class DifficultyTier(
  val id: String,
  val label: String,
  val subtitle: String,
  val minLevel: Int,
  val maxLevel: Int,
  val minPar: Int,
  val maxPar: Int,
) {
  BEGINNER(
    id = "beginner",
    label = "Beginner",
    subtitle = "6–8 pieces · 4–7 par moves",
    minLevel = 1,
    maxLevel = 15,
    minPar = 4,
    maxPar = 7,
  ),
  INTERMEDIATE(
    id = "intermediate",
    label = "Intermediate",
    subtitle = "8–11 pieces · Heavy beams · 8–13 par",
    minLevel = 16,
    maxLevel = 40,
    minPar = 8,
    maxPar = 13,
  ),
  EXPERT(
    id = "expert",
    label = "Expert",
    subtitle = "11–13 interlocking · 14–20 par",
    minLevel = 41,
    maxLevel = 75,
    minPar = 14,
    maxPar = 20,
  ),
  MASTER(
    id = "master",
    label = "Master",
    subtitle = "12–14 dense chain · 21+ par",
    minLevel = 76,
    maxLevel = Int.MAX_VALUE,
    minPar = 21,
    maxPar = 60,
  );

  companion object {
    fun forLevel(levelNumber: Int): DifficultyTier =
      entries.firstOrNull { levelNumber in it.minLevel..it.maxLevel } ?: MASTER

    fun fromId(id: String): DifficultyTier =
      entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BEGINNER
  }
}

data class BlockPiece(
  val id: Int,
  val orientation: Orientation,
  val length: Int,
  val row: Int,
  val col: Int,
  val isTarget: Boolean = false,
  val rowPos: Float = row.toFloat(),
  val colPos: Float = col.toFloat(),
)

data class MoveRecord(
  val pieceId: Int,
  val fromRow: Int,
  val fromCol: Int,
  val toRow: Int,
  val toCol: Int,
  val fromRowPos: Float = fromRow.toFloat(),
  val fromColPos: Float = fromCol.toFloat(),
  val toRowPos: Float = toRow.toFloat(),
  val toColPos: Float = toCol.toFloat(),
)

data class HintMove(
  val pieceId: Int,
  val fromRow: Int,
  val fromCol: Int,
  val toRow: Int,
  val toCol: Int,
)

data class PuzzleDefinition(
  val id: String,
  val seed: Long,
  val levelNumber: Int?,
  val dailyDateIso: String?,
  val tier: DifficultyTier,
  val parMoves: Int,
  val pieces: List<BlockPiece>,
)

object BoardRules {
  fun buildOccupancyMask(pieces: List<BlockPiece>, excludePieceId: Int = -1): Long {
    var mask = 0L
    for (p in pieces) {
      if (p.id == excludePieceId) continue
      if (p.orientation == Orientation.HORIZONTAL) {
        val base = p.row * GRID_SIZE
        for (dc in 0 until p.length) {
          mask = mask or (1L shl (base + p.col + dc))
        }
      } else {
        for (dr in 0 until p.length) {
          mask = mask or (1L shl ((p.row + dr) * GRID_SIZE + p.col))
        }
      }
    }
    return mask
  }

  /**
   * Computes the inclusive valid range of the movable axis coordinate (col for HORIZONTAL, row for
   * VERTICAL) that [pieceId] can reach smoothly from its current position without jumping over
   * obstacles.
   */
  fun computeSlideBounds(pieces: List<BlockPiece>, pieceId: Int): IntRange {
    val piece = pieces.firstOrNull { it.id == pieceId } ?: return 0..0
    val occupied = buildOccupancyMask(pieces, excludePieceId = pieceId)
    return if (piece.orientation == Orientation.HORIZONTAL) {
      var minCol = piece.col
      while (minCol > 0) {
        val bit = 1L shl (piece.row * GRID_SIZE + (minCol - 1))
        if ((occupied and bit) != 0L) break
        minCol--
      }
      var maxCol = piece.col
      while (maxCol + piece.length < GRID_SIZE) {
        val bit = 1L shl (piece.row * GRID_SIZE + (maxCol + piece.length))
        if ((occupied and bit) != 0L) break
        maxCol++
      }
      minCol..maxCol
    } else {
      var minRow = piece.row
      while (minRow > 0) {
        val bit = 1L shl ((minRow - 1) * GRID_SIZE + piece.col)
        if ((occupied and bit) != 0L) break
        minRow--
      }
      var maxRow = piece.row
      while (maxRow + piece.length < GRID_SIZE) {
        val bit = 1L shl ((maxRow + piece.length) * GRID_SIZE + piece.col)
        if ((occupied and bit) != 0L) break
        maxRow++
      }
      minRow..maxRow
    }
  }

  private const val LANE_CLEARANCE = 0.08f
  private const val CONTACT_EPS = 0.02f

  /**
   * Computes the inclusive continuous range [minPos, maxPos] in grid cell units along the movable
   * axis (colPos for HORIZONTAL, rowPos for VERTICAL) without snapping to integer cells.
   */
  fun computeContinuousBounds(
    pieces: List<BlockPiece>,
    pieceId: Int,
  ): ClosedFloatingPointRange<Float> {
    val piece = pieces.firstOrNull { it.id == pieceId } ?: return 0f..0f
    val maxTrack = (GRID_SIZE - piece.length).toFloat()
    val curPos = if (piece.orientation == Orientation.HORIZONTAL) piece.colPos else piece.rowPos
    var minPos = 0f
    var maxPos = maxTrack

    if (piece.orientation == Orientation.HORIZONTAL) {
      val rowMin = piece.row.toFloat()
      val rowMax = (piece.row + 1).toFloat()
      for (other in pieces) {
        if (other.id == pieceId) continue
        if (other.orientation == Orientation.HORIZONTAL) {
          if (other.row != piece.row) continue
          val otherEnd = other.colPos + other.length
          if (otherEnd <= curPos + CONTACT_EPS) {
            if (otherEnd > minPos) minPos = otherEnd
          } else if (other.colPos >= curPos + piece.length - CONTACT_EPS) {
            val bound = other.colPos - piece.length
            if (bound < maxPos) maxPos = bound
          }
        } else {
          val otherTop = other.rowPos
          val otherBottom = other.rowPos + other.length
          if (otherBottom > rowMin + LANE_CLEARANCE && otherTop < rowMax - LANE_CLEARANCE) {
            val otherColStart = other.colPos
            val otherColEnd = other.colPos + 1f
            if (otherColEnd <= curPos + CONTACT_EPS) {
              if (otherColEnd > minPos) minPos = otherColEnd
            } else if (otherColStart >= curPos + piece.length - CONTACT_EPS) {
              val bound = otherColStart - piece.length
              if (bound < maxPos) maxPos = bound
            }
          }
        }
      }
    } else {
      val colMin = piece.col.toFloat()
      val colMax = (piece.col + 1).toFloat()
      for (other in pieces) {
        if (other.id == pieceId) continue
        if (other.orientation == Orientation.VERTICAL) {
          if (other.col != piece.col) continue
          val otherBottom = other.rowPos + other.length
          if (otherBottom <= curPos + CONTACT_EPS) {
            if (otherBottom > minPos) minPos = otherBottom
          } else if (other.rowPos >= curPos + piece.length - CONTACT_EPS) {
            val bound = other.rowPos - piece.length
            if (bound < maxPos) maxPos = bound
          }
        } else {
          val otherLeft = other.colPos
          val otherRight = other.colPos + other.length
          if (otherRight > colMin + LANE_CLEARANCE && otherLeft < colMax - LANE_CLEARANCE) {
            val otherRowStart = other.rowPos
            val otherRowEnd = other.rowPos + 1f
            if (otherRowEnd <= curPos + CONTACT_EPS) {
              if (otherRowEnd > minPos) minPos = otherRowEnd
            } else if (otherRowStart >= curPos + piece.length - CONTACT_EPS) {
              val bound = otherRowStart - piece.length
              if (bound < maxPos) maxPos = bound
            }
          }
        }
      }
    }

    val safeMin = minPos.coerceIn(0f, maxTrack).coerceAtMost(curPos)
    val safeMax = maxPos.coerceIn(0f, maxTrack).coerceAtLeast(curPos)
    return safeMin..safeMax
  }

  fun isContinuousMoveValid(
    pieces: List<BlockPiece>,
    pieceId: Int,
    targetRowPos: Float,
    targetColPos: Float,
  ): Boolean {
    val piece = pieces.firstOrNull { it.id == pieceId } ?: return false
    val bounds = computeContinuousBounds(pieces, pieceId)
    return if (piece.orientation == Orientation.HORIZONTAL) {
      kotlin.math.abs(targetRowPos - piece.rowPos) < 0.05f &&
        targetColPos >= bounds.start - 0.01f &&
        targetColPos <= bounds.endInclusive + 0.01f
    } else {
      kotlin.math.abs(targetColPos - piece.colPos) < 0.05f &&
        targetRowPos >= bounds.start - 0.01f &&
        targetRowPos <= bounds.endInclusive + 0.01f
    }
  }

  fun applyContinuousMove(
    pieces: List<BlockPiece>,
    pieceId: Int,
    targetRowPos: Float,
    targetColPos: Float,
  ): List<BlockPiece> {
    val piece = pieces.firstOrNull { it.id == pieceId } ?: return pieces
    val bounds = computeContinuousBounds(pieces, pieceId)
    return pieces.map { p ->
      if (p.id != pieceId) {
        p
      } else if (piece.orientation == Orientation.HORIZONTAL) {
        val clampedCol = targetColPos.coerceIn(bounds.start, bounds.endInclusive)
        p.copy(
          col = kotlin.math.round(clampedCol).toInt().coerceIn(0, GRID_SIZE - p.length),
          colPos = clampedCol,
        )
      } else {
        val clampedRow = targetRowPos.coerceIn(bounds.start, bounds.endInclusive)
        p.copy(
          row = kotlin.math.round(clampedRow).toInt().coerceIn(0, GRID_SIZE - p.length),
          rowPos = clampedRow,
        )
      }
    }
  }

  fun isMoveValid(
    pieces: List<BlockPiece>,
    pieceId: Int,
    targetRow: Int,
    targetCol: Int,
  ): Boolean {
    val piece = pieces.firstOrNull { it.id == pieceId } ?: return false
    val bounds = computeContinuousBounds(pieces, pieceId)
    return if (piece.orientation == Orientation.HORIZONTAL) {
      targetRow == piece.row &&
        targetCol.toFloat() >= bounds.start - 0.01f &&
        targetCol.toFloat() <= bounds.endInclusive + 0.01f
    } else {
      targetCol == piece.col &&
        targetRow.toFloat() >= bounds.start - 0.01f &&
        targetRow.toFloat() <= bounds.endInclusive + 0.01f
    }
  }

  fun applyMove(
    pieces: List<BlockPiece>,
    pieceId: Int,
    targetRow: Int,
    targetCol: Int,
  ): List<BlockPiece> {
    if (!isMoveValid(pieces, pieceId, targetRow, targetCol)) return pieces
    return pieces.map { piece ->
      if (piece.id == pieceId) {
        piece.copy(
          row = targetRow,
          col = targetCol,
          rowPos = targetRow.toFloat(),
          colPos = targetCol.toFloat(),
        )
      } else {
        piece
      }
    }
  }

  fun isSolved(pieces: List<BlockPiece>): Boolean {
    val target = pieces.firstOrNull { it.isTarget } ?: return false
    return target.orientation == Orientation.HORIZONTAL &&
      target.row == EXIT_ROW &&
      target.colPos >= EXIT_COL - 0.12f
  }

  /**
   * Produces a valid non-overlapping integer-grid snapshot from continuous piece positions so the
   * allocation-light bitmask BFS solver can compute a tactical hint from any free-slid board state.
   */
  fun snapForSolver(pieces: List<BlockPiece>): List<BlockPiece> {
    val snapped = pieces.associateBy { it.id }.toMutableMap()
    val occupied = Array(GRID_SIZE) { BooleanArray(GRID_SIZE) }

    // Sort so pieces closest to integer positions or on shorter slacks claim their nearest cell first
    val ordered =
      pieces.sortedBy { p ->
        val pos = if (p.orientation == Orientation.HORIZONTAL) p.colPos else p.rowPos
        kotlin.math.abs(pos - kotlin.math.round(pos))
      }

    for (p in ordered) {
      val pos = if (p.orientation == Orientation.HORIZONTAL) p.colPos else p.rowPos
      val maxStart = GRID_SIZE - p.length
      val preferred = kotlin.math.round(pos).toInt().coerceIn(0, maxStart)
      var chosen = preferred

      fun fits(start: Int): Boolean {
        if (start !in 0..maxStart) return false
        for (d in 0 until p.length) {
          val r = if (p.orientation == Orientation.HORIZONTAL) p.row else start + d
          val c = if (p.orientation == Orientation.HORIZONTAL) start + d else p.col
          if (occupied[r][c]) return false
        }
        return true
      }

      if (!fits(preferred)) {
        val candidates = (0..maxStart).filter(::fits).sortedBy { kotlin.math.abs(it - pos) }
        chosen = candidates.firstOrNull() ?: preferred
      }

      for (d in 0 until p.length) {
        val r = if (p.orientation == Orientation.HORIZONTAL) p.row else chosen + d
        val c = if (p.orientation == Orientation.HORIZONTAL) chosen + d else p.col
        occupied[r][c] = true
      }

      snapped[p.id] =
        if (p.orientation == Orientation.HORIZONTAL) {
          p.copy(col = chosen, colPos = chosen.toFloat())
        } else {
          p.copy(row = chosen, rowPos = chosen.toFloat())
        }
    }

    return pieces.map { snapped[it.id] ?: it }
  }

  fun validateLayout(pieces: List<BlockPiece>): Boolean {
    if (pieces.isEmpty()) return false
    val targetCount = pieces.count { it.isTarget }
    if (targetCount != 1) return false
    val target = pieces.first { it.isTarget }
    if (target.orientation != Orientation.HORIZONTAL || target.length != 2 || target.row != EXIT_ROW) {
      return false
    }
    var mask = 0L
    for (p in pieces) {
      if (p.length !in 2..3) return false
      if (p.row !in 0 until GRID_SIZE || p.col !in 0 until GRID_SIZE) return false
      if (p.orientation == Orientation.HORIZONTAL) {
        if (p.col + p.length > GRID_SIZE) return false
        for (dc in 0 until p.length) {
          val bit = 1L shl (p.row * GRID_SIZE + p.col + dc)
          if ((mask and bit) != 0L) return false
          mask = mask or bit
        }
      } else {
        if (p.row + p.length > GRID_SIZE) return false
        for (dr in 0 until p.length) {
          val bit = 1L shl ((p.row + dr) * GRID_SIZE + p.col)
          if ((mask and bit) != 0L) return false
          mask = mask or bit
        }
      }
    }
    return true
  }

  fun calculateStars(moves: Int, parMoves: Int): Int {
    if (moves <= parMoves) return 3
    if (moves <= parMoves + 3) return 2
    return 1
  }
}
