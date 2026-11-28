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
)

data class MoveRecord(
  val pieceId: Int,
  val fromRow: Int,
  val fromCol: Int,
  val toRow: Int,
  val toCol: Int,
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

  fun isMoveValid(
    pieces: List<BlockPiece>,
    pieceId: Int,
    targetRow: Int,
    targetCol: Int,
  ): Boolean {
    val piece = pieces.firstOrNull { it.id == pieceId } ?: return false
    val bounds = computeSlideBounds(pieces, pieceId)
    return if (piece.orientation == Orientation.HORIZONTAL) {
      targetRow == piece.row && targetCol in bounds
    } else {
      targetCol == piece.col && targetRow in bounds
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
        piece.copy(row = targetRow, col = targetCol)
      } else {
        piece
      }
    }
  }

  fun isSolved(pieces: List<BlockPiece>): Boolean {
    val target = pieces.firstOrNull { it.isTarget } ?: return false
    return target.orientation == Orientation.HORIZONTAL &&
      target.row == EXIT_ROW &&
      target.col == EXIT_COL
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
