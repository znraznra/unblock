package com.example.engine

/**
 * Allocation-light Breadth-First Search (BFS) solver optimized for low-memory (512MB RAM) devices.
 *
 * Each piece's movable coordinate (0..4) fits in 3 bits, packing up to 20 pieces into a single
 * primitive 64-bit Long without object boxing. Visited states are tracked in an open-addressed
 * primitive LongArray hash table.
 */
object BoardSolver {
  private const val EMPTY_KEY = -1L

  data class SolveResult(val parMoves: Int, val firstMove: HintMove?)

  fun solvePar(pieces: List<BlockPiece>, maxStates: Int = 65_536): Int? =
    solveInternal(pieces, trackPath = false, maxStates = maxStates)?.parMoves

  fun solveFirstMove(pieces: List<BlockPiece>, maxStates: Int = 131_072): HintMove? =
    solveInternal(pieces, trackPath = true, maxStates = maxStates)?.firstMove

  fun solveFirstMoveContinuous(pieces: List<BlockPiece>, maxStates: Int = 131_072): HintMove? {
    val snapped = BoardRules.snapForSolver(pieces)
    val hint = solveInternal(snapped, trackPath = true, maxStates = maxStates)?.firstMove ?: return null
    val bounds = BoardRules.computeContinuousBounds(pieces, hint.pieceId)
    val hintedPiece = pieces.firstOrNull { it.id == hint.pieceId } ?: return hint
    val targetCoord =
      if (hintedPiece.orientation == Orientation.HORIZONTAL) hint.toCol.toFloat() else hint.toRow.toFloat()
    if (targetCoord >= bounds.start - 0.02f && targetCoord <= bounds.endInclusive + 0.02f) {
      return hint
    }
    // Find a fractionally offset piece blocking the lane and suggest clearing it first
    val snappedById = snapped.associateBy { it.id }
    val blocker =
      pieces.firstOrNull { other ->
        if (other.id == hintedPiece.id) return@firstOrNull false
        val sp = snappedById[other.id] ?: return@firstOrNull false
        val curPos = if (other.orientation == Orientation.HORIZONTAL) other.colPos else other.rowPos
        val snapPos = if (sp.orientation == Orientation.HORIZONTAL) sp.colPos else sp.rowPos
        if (kotlin.math.abs(curPos - snapPos) <= 0.05f) return@firstOrNull false
        val otherBounds = BoardRules.computeContinuousBounds(pieces, other.id)
        snapPos >= otherBounds.start - 0.02f && snapPos <= otherBounds.endInclusive + 0.02f
      }
    if (blocker != null) {
      val sp = snappedById[blocker.id]!!
      return HintMove(
        pieceId = blocker.id,
        fromRow = blocker.row,
        fromCol = blocker.col,
        toRow = sp.row,
        toCol = sp.col,
      )
    }
    return hint
  }

  fun solveFull(pieces: List<BlockPiece>, maxStates: Int = 131_072): SolveResult? =
    solveInternal(pieces, trackPath = true, maxStates = maxStates)

  private fun solveInternal(
    pieces: List<BlockPiece>,
    trackPath: Boolean,
    maxStates: Int,
  ): SolveResult? {
    val n = pieces.size
    if (n == 0 || n > 20) return null

    val targetIdx = pieces.indexOfFirst { it.isTarget }
    if (targetIdx < 0) return null

    // Copy piece metadata into compact primitive arrays for zero-allocation inner BFS loop
    val isHoriz = BooleanArray(n)
    val lengths = IntArray(n)
    val fixedCoord = IntArray(n) // row for H, col for V
    val ids = IntArray(n)

    var initialState = 0L
    for (i in 0 until n) {
      val p = pieces[i]
      ids[i] = p.id
      isHoriz[i] = p.orientation == Orientation.HORIZONTAL
      lengths[i] = p.length
      fixedCoord[i] = if (isHoriz[i]) p.row else p.col
      val pos = if (isHoriz[i]) p.col else p.row
      initialState = initialState or (pos.toLong() shl (i * 3))
    }

    if (((initialState ushr (targetIdx * 3)) and 0x7L).toInt() == EXIT_COL) {
      return SolveResult(parMoves = 0, firstMove = null)
    }

    var queueCap = 4096
    var queue = LongArray(queueCap)
    var depths = IntArray(queueCap)
    var parents = if (trackPath) IntArray(queueCap) else IntArray(0)
    var movePacks = if (trackPath) IntArray(queueCap) else IntArray(0)

    val hashTable = PrimitiveLongSet(initialCapacity = 8192)
    hashTable.add(initialState)

    var head = 0
    var tail = 0
    queue[0] = initialState
    depths[0] = 0
    if (trackPath) {
      parents[0] = -1
      movePacks[0] = 0
    }
    tail = 1

    val posBuf = IntArray(n)

    while (head < tail) {
      val state = queue[head]
      val depth = depths[head]

      // Unpack positions and build 6x6 board occupancy bitmask in a single Long
      var boardMask = 0L
      for (i in 0 until n) {
        val pos = ((state ushr (i * 3)) and 0x7L).toInt()
        posBuf[i] = pos
        val len = lengths[i]
        val fixed = fixedCoord[i]
        if (isHoriz[i]) {
          val rowBase = fixed * GRID_SIZE
          for (d in 0 until len) {
            boardMask = boardMask or (1L shl (rowBase + pos + d))
          }
        } else {
          for (d in 0 until len) {
            boardMask = boardMask or (1L shl ((pos + d) * GRID_SIZE + fixed))
          }
        }
      }

      // Generate all 1-move slides for each piece
      for (i in 0 until n) {
        val curPos = posBuf[i]
        val len = lengths[i]
        val fixed = fixedCoord[i]
        val horiz = isHoriz[i]
        val shift = i * 3
        val clearMask = (0x7L shl shift).inv()
        val baseState = state and clearMask

        // Slide backward (-1, -2, ...)
        var np = curPos - 1
        while (np >= 0) {
          val checkBit =
            if (horiz) {
              1L shl (fixed * GRID_SIZE + np)
            } else {
              1L shl (np * GRID_SIZE + fixed)
            }
          if ((boardMask and checkBit) != 0L) break

          val nextState = baseState or (np.toLong() shl shift)
          if (hashTable.add(nextState)) {
            if (tail >= maxStates) return null
            if (tail == queueCap) {
              val newCap = minOf(queueCap * 2, maxStates)
              queue = queue.copyOf(newCap)
              depths = depths.copyOf(newCap)
              if (trackPath) {
                parents = parents.copyOf(newCap)
                movePacks = movePacks.copyOf(newCap)
              }
              queueCap = newCap
            }
            queue[tail] = nextState
            depths[tail] = depth + 1
            if (trackPath) {
              parents[tail] = head
              movePacks[tail] = (i shl 8) or (curPos shl 4) or np
            }
            tail++
          }
          np--
        }

        // Slide forward (+1, +2, ...)
        np = curPos + 1
        while (np + len <= GRID_SIZE) {
          val checkBit =
            if (horiz) {
              1L shl (fixed * GRID_SIZE + np + len - 1)
            } else {
              1L shl ((np + len - 1) * GRID_SIZE + fixed)
            }
          if ((boardMask and checkBit) != 0L) break

          val nextState = baseState or (np.toLong() shl shift)
          if (i == targetIdx && np == EXIT_COL) {
            if (!trackPath) {
              return SolveResult(parMoves = depth + 1, firstMove = null)
            }
            // Walk parent chain back to depth == 1 to extract first move
            var firstPack = (i shl 8) or (curPos shl 4) or np
            var curIdx = head
            while (curIdx > 0) {
              if (depths[curIdx] == 1) {
                firstPack = movePacks[curIdx]
                break
              }
              curIdx = parents[curIdx]
            }
            val movePieceIdx = (firstPack ushr 8) and 0xFF
            val fromPos = (firstPack ushr 4) and 0xF
            val toPos = firstPack and 0xF
            val mHoriz = isHoriz[movePieceIdx]
            val mFixed = fixedCoord[movePieceIdx]
            val hint =
              HintMove(
                pieceId = ids[movePieceIdx],
                fromRow = if (mHoriz) mFixed else fromPos,
                fromCol = if (mHoriz) fromPos else mFixed,
                toRow = if (mHoriz) mFixed else toPos,
                toCol = if (mHoriz) toPos else mFixed,
              )
            return SolveResult(parMoves = depth + 1, firstMove = hint)
          }

          if (hashTable.add(nextState)) {
            if (tail >= maxStates) return null
            if (tail == queueCap) {
              val newCap = minOf(queueCap * 2, maxStates)
              queue = queue.copyOf(newCap)
              depths = depths.copyOf(newCap)
              if (trackPath) {
                parents = parents.copyOf(newCap)
                movePacks = movePacks.copyOf(newCap)
              }
              queueCap = newCap
            }
            queue[tail] = nextState
            depths[tail] = depth + 1
            if (trackPath) {
              parents[tail] = head
              movePacks[tail] = (i shl 8) or (curPos shl 4) or np
            }
            tail++
          }
          np++
        }
      }
      head++
    }
    return null
  }

  private class PrimitiveLongSet(initialCapacity: Int) {
    private var table = LongArray(initialCapacity) { EMPTY_KEY }
    private var mask = initialCapacity - 1
    private var size = 0
    private var threshold = (initialCapacity * 3) / 4

    fun add(key: Long): Boolean {
      if (size >= threshold) rehash()
      var idx = mix64(key) and mask
      while (true) {
        val cur = table[idx]
        if (cur == EMPTY_KEY) {
          table[idx] = key
          size++
          return true
        }
        if (cur == key) return false
        idx = (idx + 1) and mask
      }
    }

    private fun rehash() {
      val oldTable = table
      val newCap = oldTable.size shl 1
      val newTable = LongArray(newCap) { EMPTY_KEY }
      val newMask = newCap - 1
      for (k in oldTable) {
        if (k != EMPTY_KEY) {
          var idx = mix64(k) and newMask
          while (newTable[idx] != EMPTY_KEY) {
            idx = (idx + 1) and newMask
          }
          newTable[idx] = k
        }
      }
      table = newTable
      mask = newMask
      threshold = (newCap * 3) / 4
    }

    private fun mix64(z0: Long): Int {
      var z = z0
      z = (z xor (z ushr 33)) * -0xae502812aa7333L
      z = (z xor (z ushr 33)) * -0x3b314601e57a13adL
      z = z xor (z ushr 33)
      return (z xor (z ushr 32)).toInt()
    }
  }
}
