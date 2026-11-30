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

  /**
   * Runs a bounded zero-boxing BFS plus guided non-backtracking walks starting from a solved/goal
   * configuration to discover multiple diverse, guaranteed-solvable board states where the target
   * block is locked behind multi-stage blockers.
   */
  fun mineDeepCandidates(
    goalPieces: List<BlockPiece>,
    seed: Long,
    minDepth: Int,
    maxStates: Int = 20_480,
    maxResults: Int = 10,
  ): List<List<BlockPiece>> {
    val n = goalPieces.size
    if (n == 0 || n > 20) return emptyList()
    val targetIdx = goalPieces.indexOfFirst { it.isTarget }
    if (targetIdx < 0) return emptyList()

    val isHoriz = BooleanArray(n)
    val lengths = IntArray(n)
    val fixedCoord = IntArray(n)

    var initialState = 0L
    for (i in 0 until n) {
      val p = goalPieces[i]
      isHoriz[i] = p.orientation == Orientation.HORIZONTAL
      lengths[i] = p.length
      fixedCoord[i] = if (isHoriz[i]) p.row else p.col
      val pos = if (isHoriz[i]) p.col else p.row
      initialState = initialState or (pos.toLong() shl (i * 3))
    }

    var queueCap = 4096
    var queue = LongArray(queueCap)
    var depths = IntArray(queueCap)
    val hashTable = PrimitiveLongSet(initialCapacity = 8192)
    hashTable.add(initialState)

    var head = 0
    var tail = 1
    queue[0] = initialState
    depths[0] = 0

    val posBuf = IntArray(n)

    // Keep top-scoring states across BFS and deep walks
    val topCap = (maxResults * 3).coerceAtLeast(24)
    val topStates = LongArray(topCap)
    val topScores = IntArray(topCap) { Int.MIN_VALUE }
    var topCount = 0

    fun recordCandidate(state: Long, score: Int) {
      for (k in 0 until topCount) {
        if (topStates[k] == state) return
      }
      if (topCount < topCap) {
        topStates[topCount] = state
        topScores[topCount] = score
        topCount++
      } else {
        var worstIdx = 0
        var worstScore = topScores[0]
        for (k in 1 until topCount) {
          if (topScores[k] < worstScore) {
            worstScore = topScores[k]
            worstIdx = k
          }
        }
        if (score > worstScore) {
          topStates[worstIdx] = state
          topScores[worstIdx] = score
        }
      }
    }

    fun buildMask(state: Long): Long {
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
      return boardMask
    }

    fun scoreState(targetCol: Int, boardMask: Long, depth: Int): Int {
      var row2Blockers = 0
      val rowBase = EXIT_ROW * GRID_SIZE
      for (c in (targetCol + 2) until GRID_SIZE) {
        if ((boardMask and (1L shl (rowBase + c))) != 0L) row2Blockers++
      }
      if (row2Blockers == 0) return -1
      return depth * 4 + row2Blockers * 9 + (3 - targetCol) * 2 +
        (if (depth >= minDepth) 12 else 0)
    }

    // Pass 1: Explore reachable component from goalPieces to discover all reachable exit configurations
    while (head < tail) {
      val state = queue[head]
      val depth = depths[head]
      val boardMask = buildMask(state)

      for (i in 0 until n) {
        val curPos = posBuf[i]
        val len = lengths[i]
        val fixed = fixedCoord[i]
        val horiz = isHoriz[i]
        val shift = i * 3
        val baseState = state and (0x7L shl shift).inv()

        var np = curPos - 1
        while (np >= 0) {
          val bit = if (horiz) 1L shl (fixed * GRID_SIZE + np) else 1L shl (np * GRID_SIZE + fixed)
          if ((boardMask and bit) != 0L) break
          val nextState = baseState or (np.toLong() shl shift)
          if (hashTable.add(nextState)) {
            if (tail >= maxStates) break
            if (tail == queueCap) {
              val newCap = minOf(queueCap * 2, maxStates)
              queue = queue.copyOf(newCap)
              depths = depths.copyOf(newCap)
              queueCap = newCap
            }
            queue[tail] = nextState
            depths[tail] = depth + 1
            tail++
          }
          np--
        }
        if (tail >= maxStates) break

        np = curPos + 1
        while (np + len <= GRID_SIZE) {
          val bit =
            if (horiz) {
              1L shl (fixed * GRID_SIZE + np + len - 1)
            } else {
              1L shl ((np + len - 1) * GRID_SIZE + fixed)
            }
          if ((boardMask and bit) != 0L) break
          val nextState = baseState or (np.toLong() shl shift)
          if (hashTable.add(nextState)) {
            if (tail >= maxStates) break
            if (tail == queueCap) {
              val newCap = minOf(queueCap * 2, maxStates)
              queue = queue.copyOf(newCap)
              depths = depths.copyOf(newCap)
              queueCap = newCap
            }
            queue[tail] = nextState
            depths[tail] = depth + 1
            tail++
          }
          np++
        }
        if (tail >= maxStates) break
      }
      if (tail >= maxStates) break
      head++
    }

    // Pass 2: Seed a multi-source BFS at depth=0 with strided exit states from Pass 1.
    // Keeping goalSeedCap modest prevents depth-1 expansion from exhausting maxStates immediately.
    val exitIndices = IntArray(minOf(tail, 2048))
    var exitCount = 0
    for (idx in 0 until tail) {
      val s = queue[idx]
      val tc = ((s ushr (targetIdx * 3)) and 0x7L).toInt()
      if (tc == EXIT_COL) {
        exitIndices[exitCount++] = idx
        if (exitCount >= exitIndices.size) break
      }
    }
    val goalSeedCap = minOf(maxOf(16, maxStates / 256), 48)
    var q2Cap = maxOf(4096, goalSeedCap * 4)
    var q2 = LongArray(q2Cap)
    var d2 = IntArray(q2Cap)
    val ht2 = PrimitiveLongSet(initialCapacity = 8192)
    var t2 = 0
    if (exitCount > 0) {
      val stride = maxOf(1, exitCount / goalSeedCap)
      var k = 0
      while (k < exitCount && t2 < goalSeedCap) {
        val s = queue[exitIndices[k]]
        if (ht2.add(s)) {
          q2[t2] = s
          d2[t2] = 0
          t2++
        }
        k += stride
      }
    }

    var h2 = 0
    while (h2 < t2) {
      val state = q2[h2]
      val depth = d2[h2]
      val boardMask = buildMask(state)
      val targetCol = posBuf[targetIdx]

      if (targetCol < EXIT_COL && depth >= 5) {
        val sc = scoreState(targetCol, boardMask, depth)
        if (sc > 0) recordCandidate(state, sc)
      }

      for (i in 0 until n) {
        val curPos = posBuf[i]
        val len = lengths[i]
        val fixed = fixedCoord[i]
        val horiz = isHoriz[i]
        val shift = i * 3
        val baseState = state and (0x7L shl shift).inv()

        var np = curPos - 1
        while (np >= 0) {
          val bit = if (horiz) 1L shl (fixed * GRID_SIZE + np) else 1L shl (np * GRID_SIZE + fixed)
          if ((boardMask and bit) != 0L) break
          val nextState = baseState or (np.toLong() shl shift)
          if (ht2.add(nextState)) {
            if (t2 >= maxStates) break
            if (t2 == q2Cap) {
              val newCap = minOf(q2Cap * 2, maxStates)
              q2 = q2.copyOf(newCap)
              d2 = d2.copyOf(newCap)
              q2Cap = newCap
            }
            q2[t2] = nextState
            d2[t2] = depth + 1
            t2++
          }
          np--
        }
        if (t2 >= maxStates) break

        np = curPos + 1
        while (np + len <= GRID_SIZE) {
          val bit =
            if (horiz) {
              1L shl (fixed * GRID_SIZE + np + len - 1)
            } else {
              1L shl ((np + len - 1) * GRID_SIZE + fixed)
            }
          if ((boardMask and bit) != 0L) break
          val nextState = baseState or (np.toLong() shl shift)
          if (ht2.add(nextState)) {
            if (t2 >= maxStates) break
            if (t2 == q2Cap) {
              val newCap = minOf(q2Cap * 2, maxStates)
              q2 = q2.copyOf(newCap)
              d2 = d2.copyOf(newCap)
              q2Cap = newCap
            }
            q2[t2] = nextState
            d2[t2] = depth + 1
            t2++
          }
          np++
        }
        if (t2 >= maxStates) break
      }
      if (t2 >= maxStates) {
        for (qIdx in h2 until t2) {
          val s = q2[qIdx]
          val tc = ((s ushr (targetIdx * 3)) and 0x7L).toInt()
          val d = d2[qIdx]
          if (tc < EXIT_COL && d >= 6) {
            val m = buildMask(s)
            val sc = scoreState(tc, m, d)
            if (sc > 0) recordCandidate(s, sc)
          }
        }
        break
      }
      h2++
    }

    // Guided non-backtracking walks from deepest Pass-2 states to push beyond BFS frontier
    val rng = kotlin.random.Random(seed)
    val moveNextStates = LongArray(72)
    val movePieceIds = IntArray(72)
    val moveWeights = IntArray(72)
    val walkSeeds = 8
    val walkSteps = 64
    for (w in 0 until walkSeeds) {
      val startIdx =
        when {
          w == 0 && topCount > 0 -> -1
          t2 > 2 -> rng.nextInt((t2 * 2) / 3, t2)
          else -> 0
        }
      var cur =
        if (startIdx == -1) {
          var bestIdx = 0
          for (k in 1 until topCount) {
            if (topScores[k] > topScores[bestIdx]) bestIdx = k
          }
          topStates[bestIdx]
        } else {
          q2[startIdx]
        }
      var lastPiece = -1
      val baseDepth = if (startIdx >= 0) d2[startIdx] else minDepth
      var bestWalkState = -1L
      var bestWalkScore = Int.MIN_VALUE

      for (step in 1..walkSteps) {
        val boardMask = buildMask(cur)
        val curTargetCol = posBuf[targetIdx]
        var moveCount = 0
        var totalWeight = 0

        for (i in 0 until n) {
          if (i == lastPiece && n > 2) continue
          val curPos = posBuf[i]
          val len = lengths[i]
          val fixed = fixedCoord[i]
          val horiz = isHoriz[i]
          val shift = i * 3
          val baseState = cur and (0x7L shl shift).inv()

          var np = curPos - 1
          while (np >= 0) {
            val bit = if (horiz) 1L shl (fixed * GRID_SIZE + np) else 1L shl (np * GRID_SIZE + fixed)
            if ((boardMask and bit) != 0L) break
            if (moveCount < moveNextStates.size) {
              val nextState = baseState or (np.toLong() shl shift)
              val wgt =
                when {
                  i == targetIdx && np < curPos -> 4
                  !horiz && fixed > curTargetCol + 1 && EXIT_ROW in np until (np + len) -> 5
                  else -> 2
                }
              moveNextStates[moveCount] = nextState
              movePieceIds[moveCount] = i
              moveWeights[moveCount] = wgt
              totalWeight += wgt
              moveCount++
            }
            np--
          }

          np = curPos + 1
          while (np + len <= GRID_SIZE) {
            val bit =
              if (horiz) {
                1L shl (fixed * GRID_SIZE + np + len - 1)
              } else {
                1L shl ((np + len - 1) * GRID_SIZE + fixed)
              }
            if ((boardMask and bit) != 0L) break
            if (moveCount < moveNextStates.size) {
              val nextState = baseState or (np.toLong() shl shift)
              val wgt =
                when {
                  i == targetIdx && np > curPos -> 1
                  !horiz && fixed > curTargetCol + 1 && EXIT_ROW in np until (np + len) -> 5
                  else -> 2
                }
              moveNextStates[moveCount] = nextState
              movePieceIds[moveCount] = i
              moveWeights[moveCount] = wgt
              totalWeight += wgt
              moveCount++
            }
            np++
          }
        }

        if (moveCount == 0 || totalWeight <= 0) break
        var pick = rng.nextInt(totalWeight)
        var chosenMove = 0
        for (m in 0 until moveCount) {
          pick -= moveWeights[m]
          if (pick < 0) {
            chosenMove = m
            break
          }
        }
        cur = moveNextStates[chosenMove]
        lastPiece = movePieceIds[chosenMove]

        if (step >= 12) {
          val afterMask = buildMask(cur)
          val tc = posBuf[targetIdx]
          if (tc < EXIT_COL) {
            val sc = scoreState(tc, afterMask, baseDepth + step / 3)
            if (sc > bestWalkScore) {
              bestWalkScore = sc
              bestWalkState = cur
            }
          }
        }
      }

      if (bestWalkState != -1L && bestWalkScore > 0) {
        recordCandidate(bestWalkState, bestWalkScore)
      }
    }

    if (topCount == 0) return emptyList()

    // Sort top candidates descending by score and convert top maxResults to BlockPiece lists
    val indices = (0 until topCount).sortedByDescending { topScores[it] }.take(maxResults)
    return indices.map { idx ->
      val chosenState = topStates[idx]
      goalPieces.mapIndexed { i, p ->
        val pos = ((chosenState ushr (i * 3)) and 0x7L).toInt()
        if (isHoriz[i]) {
          p.copy(col = pos, colPos = pos.toFloat())
        } else {
          p.copy(row = pos, rowPos = pos.toFloat())
        }
      }
    }
  }

  fun mineDeepState(
    goalPieces: List<BlockPiece>,
    seed: Long,
    minDepth: Int,
    maxStates: Int = 24_576,
  ): List<BlockPiece>? =
    mineDeepCandidates(goalPieces, seed, minDepth, maxStates, maxResults = 1).firstOrNull()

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
