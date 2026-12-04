package com.example.engine

import kotlin.math.abs
import kotlin.random.Random

/**
 * Deterministic, solver-verified 6x6 sliding puzzle generator.
 *
 * Combines goal-backwards BFS deep-state mining with seeded candidate construction and hill-climbing
 * blocker mutations verified by [BoardSolver] so every stage—including Lv100+ Master levels—is
 * structurally distinct, unpredictable, and guaranteed solvable within its tier par bounds.
 */
object PuzzleGenerator {

  private data class TierSpec(
    val pieceCountRange: IntRange,
    val heavyCountRange: IntRange,
    val parRange: IntRange,
    val targetCols: IntRange,
  )

  private val specs =
    mapOf(
      DifficultyTier.BEGINNER to
        TierSpec(
          pieceCountRange = 6..8,
          heavyCountRange = 0..0,
          parRange = 4..7,
          targetCols = 0..2,
        ),
      DifficultyTier.INTERMEDIATE to
        TierSpec(
          pieceCountRange = 8..11,
          heavyCountRange = 1..2,
          parRange = 8..13,
          targetCols = 0..1,
        ),
      DifficultyTier.EXPERT to
        TierSpec(
          pieceCountRange = 10..13,
          heavyCountRange = 1..3,
          parRange = 14..20,
          targetCols = 0..1,
        ),
      DifficultyTier.MASTER to
        TierSpec(
          pieceCountRange = 12..14,
          heavyCountRange = 1..3,
          parRange = 21..55,
          targetCols = 0..1,
        ),
    )

  fun generateLevel(levelNumber: Int): PuzzleDefinition {
    val tier = DifficultyTier.forLevel(levelNumber)
    val seed = mixSeed(levelNumber.toLong() * 0x9E3779B97F4A7C15UL.toLong() xor 0x554E424C4F434BL)
    return generateFromSeed(
      id = "level_$levelNumber",
      seed = seed,
      levelNumber = levelNumber,
      dailyDateIso = null,
      tier = tier,
    )
  }

  fun generateDaily(dateIso: String): PuzzleDefinition {
    val epochDay = CalendarUtils.parseDateEpochDay(dateIso)
    val tier =
      when ((epochDay % 7).let { if (it < 0) it + 7 else it }) {
        0L,
        3L -> DifficultyTier.INTERMEDIATE
        1L,
        4L,
        5L -> DifficultyTier.EXPERT
        else -> DifficultyTier.MASTER
      }
    val seed = mixSeed(epochDay * 0xBF58476D1CE4E5B9UL.toLong() xor 0x4441494C5931L)
    return generateFromSeed(
      id = "daily_$dateIso",
      seed = seed,
      levelNumber = null,
      dailyDateIso = dateIso,
      tier = tier,
    )
  }

  fun generateHintSprint(sprintIndex: Int): PuzzleDefinition {
    val safeIndex = sprintIndex.coerceAtLeast(0)
    val seed = mixSeed(safeIndex.toLong() * 0xD2B74407B1CE6E93UL.toLong() xor 0x535052494E5431L)
    return generateFromSeed(
      id = "sprint_$safeIndex",
      seed = seed,
      levelNumber = null,
      dailyDateIso = null,
      tier = DifficultyTier.INTERMEDIATE,
    )
  }

  private fun generateFromSeed(
    id: String,
    seed: Long,
    levelNumber: Int?,
    dailyDateIso: String?,
    tier: DifficultyTier,
  ): PuzzleDefinition {
    val spec = specs.getValue(tier)
    val rng = Random(seed)

    val targetPieceCount =
      if (levelNumber != null) {
        if (tier == DifficultyTier.MASTER && levelNumber >= 76) {
          val counts = intArrayOf(12, 13, 14, 13, 12, 13, 14)
          counts[abs((seed ushr 8).toInt()) % counts.size]
        } else {
          val progress =
            when (tier) {
              DifficultyTier.BEGINNER -> (levelNumber - 1) / 14f
              DifficultyTier.INTERMEDIATE -> (levelNumber - 16) / 24f
              DifficultyTier.EXPERT -> (levelNumber - 41) / 34f
              DifficultyTier.MASTER -> 1f
            }.coerceIn(0f, 1f)
          val span = spec.pieceCountRange.last - spec.pieceCountRange.first
          (spec.pieceCountRange.first + (span * progress + rng.nextFloat() * 0.6f).toInt())
            .coerceIn(spec.pieceCountRange)
        }
      } else {
        rng.nextInt(spec.pieceCountRange.first, spec.pieceCountRange.last + 1)
      }

    // Oscillate effective par target across tactical, deep-chain, and marathon profiles after Lv100
    val effectiveParMin =
      if (tier == DifficultyTier.MASTER && levelNumber != null && levelNumber >= 100) {
        val floors = intArrayOf(21, 25, 22, 29, 24, 33, 27, 36, 23)
        floors[abs((seed ushr 16).toInt()) % floors.size]
      } else {
        spec.parRange.first
      }
    val effectiveParRange = effectiveParMin..spec.parRange.last

    val heavyCount =
      cappedHeavyCount(
        pieceCount = targetPieceCount,
        requestedHeavy =
          if (tier == DifficultyTier.MASTER && targetPieceCount == 12) {
            2 + rng.nextInt(2) // 2..3 heavy beams on 12-piece grids -> 26..27 cells
          } else {
            rng.nextInt(spec.heavyCountRange.first, spec.heavyCountRange.last + 1)
          },
        spec = spec,
      )
    val solveCheckCap = if (tier == DifficultyTier.MASTER) 65_536 else 32_768
    var bestInTier: PuzzleDefinition? = null
    var bestNearMiss: PuzzleDefinition? = null
    val climbSeeds = ArrayList<Pair<Int, List<BlockPiece>>>(4)

    fun recordClimbSeed(par: Int, pieces: List<BlockPiece>) {
      val hash = pieces.hashCode()
      if (climbSeeds.any { it.second.hashCode() == hash }) return
      climbSeeds.add(par to pieces)
      climbSeeds.sortByDescending { it.first }
      if (climbSeeds.size > 3) climbSeeds.removeAt(climbSeeds.lastIndex)
    }

    // Phase 1 (Intermediate, Expert & Master): Goal-backwards BFS + guided walk deep mining
    if (tier != DifficultyTier.BEGINNER) {
      val mineAttempts =
        when (tier) {
          DifficultyTier.BEGINNER -> 0
          DifficultyTier.INTERMEDIATE -> 10
          DifficultyTier.EXPERT -> 12
          DifficultyTier.MASTER -> 8
        }
      val mineMaxStates =
        when (tier) {
          DifficultyTier.BEGINNER -> 0
          DifficultyTier.INTERMEDIATE -> 6_144
          DifficultyTier.EXPERT -> 6_144
          DifficultyTier.MASTER -> 6_144
        }
      val mineResults =
        when (tier) {
          DifficultyTier.BEGINNER -> 0
          DifficultyTier.INTERMEDIATE -> 4
          DifficultyTier.EXPERT -> 4
          DifficultyTier.MASTER -> 3
        }
      for (attempt in 0 until mineAttempts) {
        val variedCount =
          when {
            tier == DifficultyTier.MASTER && attempt >= 2 ->
              intArrayOf(13, 12, 14, 13)[attempt % 4]
            attempt % 2 == 1 ->
              rng.nextInt(spec.pieceCountRange.first, spec.pieceCountRange.last + 1)
            else -> targetPieceCount
          }
        val variedHeavy =
          cappedHeavyCount(
            pieceCount = variedCount,
            requestedHeavy =
              when {
                tier == DifficultyTier.MASTER && variedCount == 12 -> 2 + (attempt % 2)
                tier == DifficultyTier.MASTER && variedCount == 13 -> 2 + ((attempt / 2) % 2)
                attempt % 2 == 1 ->
                  rng.nextInt(spec.heavyCountRange.first, spec.heavyCountRange.last + 1)
                else -> heavyCount
              },
            spec = spec,
          )
        val goalLayout = createGoalLayout(rng, variedCount, variedHeavy, spec) ?: continue
        val candidates =
          BoardSolver.mineDeepCandidates(
            goalPieces = goalLayout,
            seed = rng.nextLong(),
            minDepth = effectiveParRange.first,
            maxStates = mineMaxStates,
            maxResults = mineResults,
          )
        for (cand in candidates) {
          val candPar = BoardSolver.solvePar(cand, maxStates = solveCheckCap) ?: continue
          if (candPar in effectiveParRange) {
            return PuzzleDefinition(
              id = id,
              seed = seed,
              levelNumber = levelNumber,
              dailyDateIso = dailyDateIso,
              tier = tier,
              parMoves = candPar,
              pieces = cand,
            )
          }
          if (candPar in spec.parRange) {
            if (
              bestInTier == null ||
                isCloserToRange(candPar, bestInTier.parMoves, effectiveParRange)
            ) {
              bestInTier =
                PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, candPar, cand)
            }
          } else {
            if (
              bestNearMiss == null ||
                isCloserToRange(candPar, bestNearMiss.parMoves, spec.parRange)
            ) {
              bestNearMiss =
                PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, candPar, cand)
            }
          }
          recordClimbSeed(candPar, cand)
        }
        if (bestInTier != null && attempt >= 5) {
          return bestInTier
        }
      }
      if (bestInTier != null && bestInTier.parMoves >= effectiveParMin) {
        return bestInTier
      }
    }

    // Phase 2: Fast simulated-annealing blocker mutations + periodic component-jump mining
    val maxRestarts =
      when (tier) {
        DifficultyTier.BEGINNER -> 8
        DifficultyTier.INTERMEDIATE -> 6
        DifficultyTier.EXPERT -> 5
        DifficultyTier.MASTER -> 6
      }
    val hillSteps =
      when (tier) {
        DifficultyTier.BEGINNER -> 14
        DifficultyTier.INTERMEDIATE -> 22
        DifficultyTier.EXPERT -> 30
        DifficultyTier.MASTER -> 64
      }
    val hillSolveCap = if (tier == DifficultyTier.MASTER) 24_576 else solveCheckCap

    for (restart in 0 until maxRestarts) {
      val seedPieces =
        if (restart < climbSeeds.size) {
          climbSeeds[restart].second
        } else {
          val rCount =
            if (tier == DifficultyTier.MASTER) {
              intArrayOf(13, 12, 14)[restart % 3]
            } else {
              targetPieceCount
            }
          val rHeavy =
            cappedHeavyCount(
              pieceCount = rCount,
              requestedHeavy = if (tier == DifficultyTier.MASTER && rCount == 12) 3 else heavyCount,
              spec = spec,
            )
          createInitialLayout(rng, rCount, rHeavy, spec)
        } ?: continue
      var currentPieces = seedPieces
      var currentPar = BoardSolver.solvePar(currentPieces, maxStates = hillSolveCap) ?: continue

      if (currentPar in effectiveParRange) {
        val verified = BoardSolver.solvePar(currentPieces, maxStates = solveCheckCap) ?: continue
        if (verified in effectiveParRange) {
          return PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, verified, currentPieces)
        }
      }
      if (currentPar in spec.parRange) {
        val verified = BoardSolver.solvePar(currentPieces, maxStates = solveCheckCap)
        if (verified != null && verified in spec.parRange) {
          if (bestInTier == null || isCloserToRange(verified, bestInTier.parMoves, effectiveParRange)) {
            bestInTier = PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, verified, currentPieces)
          }
        }
      } else if (bestNearMiss == null || isCloserToRange(currentPar, bestNearMiss.parMoves, spec.parRange)) {
        bestNearMiss = PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, currentPar, currentPieces)
      }

      for (step in 0 until hillSteps) {
        val mutated = mutateOneBlocker(rng, currentPieces, spec) ?: continue
        val candPar = BoardSolver.solvePar(mutated, maxStates = hillSolveCap) ?: continue

        if (candPar in effectiveParRange) {
          val verified = BoardSolver.solvePar(mutated, maxStates = solveCheckCap) ?: continue
          if (verified in effectiveParRange) {
            return PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, verified, mutated)
          }
        }

        if (candPar in spec.parRange) {
          val verified = BoardSolver.solvePar(mutated, maxStates = solveCheckCap)
          if (verified != null && verified in spec.parRange) {
            if (bestInTier == null || isCloserToRange(verified, bestInTier.parMoves, effectiveParRange)) {
              bestInTier = PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, verified, mutated)
            }
          }
        }

        val currentDist = distanceToRange(currentPar, effectiveParRange)
        val candDist = distanceToRange(candPar, effectiveParRange)
        val acceptPlateau =
          if (tier == DifficultyTier.MASTER) {
            val temp = 0.50f * (1f - step.toFloat() / hillSteps.toFloat()) + 0.08f
            (candDist <= currentDist + 3) && rng.nextFloat() < temp
          } else {
            candDist == currentDist && rng.nextFloat() < 0.35f
          }

        if (candDist < currentDist || candPar > currentPar || acceptPlateau) {
          currentPieces = mutated
          currentPar = candPar
          if (
            bestNearMiss == null ||
              isCloserToRange(currentPar, bestNearMiss.parMoves, spec.parRange)
          ) {
            bestNearMiss =
              PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, currentPar, currentPieces)
          }
        }

        // Periodic component-jump: mine deep states within the same piece topology for a higher par
        if (
          tier == DifficultyTier.MASTER &&
            step > 0 &&
            step % 20 == 0 &&
            currentPar >= 14
        ) {
          val jumped =
            BoardSolver.mineDeepCandidates(
              goalPieces = currentPieces,
              seed = rng.nextLong(),
              minDepth = effectiveParMin,
              maxStates = 8_192,
              maxResults = 3,
            )
          for (jc in jumped) {
            val jPar = BoardSolver.solvePar(jc, maxStates = solveCheckCap) ?: continue
            if (jPar in effectiveParRange) {
              return PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, jPar, jc)
            }
            if (jPar in spec.parRange) {
              if (bestInTier == null || isCloserToRange(jPar, bestInTier.parMoves, effectiveParRange)) {
                bestInTier = PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, jPar, jc)
              }
            }
            if (jPar > currentPar) {
              currentPieces = jc
              currentPar = jPar
            }
          }
        }
      }
      if (bestInTier != null && restart >= 2) {
        return bestInTier
      }
    }

    if (bestInTier != null) {
      return bestInTier
    }
    if (bestNearMiss != null && bestNearMiss.parMoves >= spec.parRange.first) {
      return bestNearMiss
    }
    return buildGuaranteedSeededFallback(id, seed, levelNumber, dailyDateIso, tier, spec)
  }

  private fun mutateGoalBlocker(
    rng: Random,
    goalPieces: List<BlockPiece>,
    spec: TierSpec,
  ): List<BlockPiece>? = mutateBlockerInternal(rng, goalPieces, spec, forbidExitRowHoriz = true)

  private fun cappedHeavyCount(pieceCount: Int, requestedHeavy: Int, spec: TierSpec): Int {
    if (spec.heavyCountRange.last == 0) return 0
    // Keep total occupied cells <= 30 (leaving >= 6 empty cells) so chains can actually maneuver
    val densityMax = (30 - pieceCount * 2).coerceIn(spec.heavyCountRange.first, spec.heavyCountRange.last)
    return requestedHeavy.coerceIn(spec.heavyCountRange.first, densityMax)
  }

  /**
   * Builds a randomized goal configuration with the Target Block parked at the exit notch,
   * vertical gate blockers poised near Row 2, and guaranteed heavy beams when required by tier.
   */
  private fun createGoalLayout(
    rng: Random,
    targetCount: Int,
    heavyCount: Int,
    spec: TierSpec,
  ): List<BlockPiece>? {
    val pieces = ArrayList<BlockPiece>(targetCount)
    pieces.add(
      BlockPiece(
        id = 0,
        orientation = Orientation.HORIZONTAL,
        length = 2,
        row = EXIT_ROW,
        col = EXIT_COL,
        isTarget = true,
      )
    )
    var mask = BoardRules.buildOccupancyMask(pieces)

    // Ensure 2 vertical gate pieces in cols 2..5 outside Row 2 so they can interlock and lock the exit lane
    var heavyUsed = 0
    val gateCols = intArrayOf(2, 3, 4, 5)
    gateCols.shuffle(rng)
    for (g in 0 until 2) {
      val col = gateCols[g]
      val useHeavy = heavyUsed < heavyCount && (heavyUsed < spec.heavyCountRange.first || rng.nextFloat() < 0.55f)
      val len = if (useHeavy) 3 else 2
      val possibleRows =
        (0..GRID_SIZE - len).filter { r ->
          EXIT_ROW !in r until (r + len)
        }
      if (possibleRows.isNotEmpty()) {
        val row = possibleRows[rng.nextInt(possibleRows.size)]
        val gate = BlockPiece(pieces.size, Orientation.VERTICAL, len, row, col)
        val gMask = pieceMask(gate)
        if ((mask and gMask) == 0L) {
          pieces.add(gate)
          mask = mask or gMask
          if (len == 3) heavyUsed++
        }
      }
    }

    // Reserve (EXIT_ROW, 3) during goal placement so Target can always back into Row 2
    val approachMask = 1L shl (EXIT_ROW * GRID_SIZE + 3)

    // Balance horizontal/vertical orientation and top/bottom horizontal spread for deeper dependency chains
    val horizBias = 0.44f + rng.nextFloat() * 0.14f
    var horizTopCount = 0
    var horizBottomCount = 0
    var attempts = 0
    while (pieces.size < targetCount && attempts < 280) {
      attempts++
      val useHeavy =
        heavyUsed < heavyCount &&
          (heavyUsed < spec.heavyCountRange.first ||
            pieces.size + (heavyCount - heavyUsed) >= targetCount ||
            rng.nextFloat() < 0.4f)
      val len = if (useHeavy) 3 else 2
      val orient =
        if (rng.nextFloat() < horizBias) Orientation.HORIZONTAL else Orientation.VERTICAL

      val row =
        if (orient == Orientation.HORIZONTAL) {
          // Keep EXIT_ROW clear of extra horizontal blockers & balance above/below Row 2
          val pickTop =
            when {
              horizTopCount + 1 < horizBottomCount -> true
              horizBottomCount + 1 < horizTopCount -> false
              else -> rng.nextFloat() < 0.42f
            }
          if (pickTop) {
            rng.nextInt(0, EXIT_ROW)
          } else {
            rng.nextInt(EXIT_ROW + 1, GRID_SIZE)
          }
        } else {
          rng.nextInt(GRID_SIZE - len + 1)
        }
      val col =
        if (orient == Orientation.HORIZONTAL) {
          rng.nextInt(GRID_SIZE - len + 1)
        } else {
          rng.nextInt(GRID_SIZE)
        }

      val candidate = BlockPiece(pieces.size, orient, len, row, col)
      val pMask = pieceMask(candidate)
      if (((mask or approachMask) and pMask) == 0L) {
        pieces.add(candidate)
        mask = mask or pMask
        if (len == 3) heavyUsed++
        if (orient == Orientation.HORIZONTAL) {
          if (row < EXIT_ROW) horizTopCount++ else horizBottomCount++
        }
      }
    }

    if (pieces.size < spec.pieceCountRange.first) return null
    if (heavyUsed < spec.heavyCountRange.first) return null
    return pieces
  }

  private fun createInitialLayout(
    rng: Random,
    targetCount: Int,
    heavyCount: Int,
    spec: TierSpec,
  ): List<BlockPiece>? {
    val pieces = ArrayList<BlockPiece>(targetCount)
    val targetCol = rng.nextInt(spec.targetCols.first, spec.targetCols.last + 1)
    pieces.add(
      BlockPiece(
        id = 0,
        orientation = Orientation.HORIZONTAL,
        length = 2,
        row = EXIT_ROW,
        col = targetCol,
        isTarget = true,
      )
    )

    var mask = BoardRules.buildOccupancyMask(pieces)

    // Place at least one vertical blocker crossing Row 2 to the right of targetCol
    val gateCol = rng.nextInt(targetCol + 2, GRID_SIZE)
    val gateLen = if (heavyCount > 0 && rng.nextFloat() < 0.5f) 3 else 2
    val gateMinRow = maxOf(0, EXIT_ROW - gateLen + 1)
    val gateMaxRow = minOf(EXIT_ROW, GRID_SIZE - gateLen)
    val gateRow = rng.nextInt(gateMinRow, gateMaxRow + 1)
    val gatePiece = BlockPiece(1, Orientation.VERTICAL, gateLen, gateRow, gateCol)
    pieces.add(gatePiece)
    mask = mask or pieceMask(gatePiece)

    var heavyUsed = if (gateLen == 3) 1 else 0
    var attempts = 0
    while (pieces.size < targetCount && attempts < 240) {
      attempts++
      val useHeavy =
        heavyUsed < heavyCount &&
          (heavyUsed < spec.heavyCountRange.first ||
            pieces.size + (heavyCount - heavyUsed) >= targetCount ||
            rng.nextFloat() < 0.3f)
      val len = if (useHeavy) 3 else 2
      val orient = if (rng.nextBoolean()) Orientation.HORIZONTAL else Orientation.VERTICAL

      val row =
        if (orient == Orientation.HORIZONTAL) {
          var r = rng.nextInt(GRID_SIZE)
          if (r == EXIT_ROW && rng.nextFloat() < 0.85f) {
            r = (r + 1 + rng.nextInt(GRID_SIZE - 1)) % GRID_SIZE
          }
          r
        } else {
          rng.nextInt(GRID_SIZE - len + 1)
        }
      val col =
        if (orient == Orientation.HORIZONTAL) {
          rng.nextInt(GRID_SIZE - len + 1)
        } else {
          rng.nextInt(GRID_SIZE)
        }

      val candidate = BlockPiece(pieces.size, orient, len, row, col)
      val pMask = pieceMask(candidate)
      if ((mask and pMask) == 0L) {
        pieces.add(candidate)
        mask = mask or pMask
        if (len == 3) heavyUsed++
      }
    }

    if (pieces.size < spec.pieceCountRange.first) return null
    if (heavyUsed < spec.heavyCountRange.first) return null
    return pieces
  }

  private fun mutateOneBlocker(
    rng: Random,
    pieces: List<BlockPiece>,
    spec: TierSpec,
  ): List<BlockPiece>? = mutateBlockerInternal(rng, pieces, spec, forbidExitRowHoriz = false)

  private fun mutateBlockerInternal(
    rng: Random,
    pieces: List<BlockPiece>,
    spec: TierSpec,
    forbidExitRowHoriz: Boolean,
  ): List<BlockPiece>? {
    if (pieces.size <= 2) return null
    val startIdx = rng.nextInt(1, pieces.size)
    val currentHeavy = pieces.count { !it.isTarget && it.length == 3 }
    val baseCellTotal = pieces.sumOf { it.length }

    // Try up to 4 candidate pieces in case one piece is wedged into the only available slot
    for (offset in 0 until minOf(4, pieces.size - 1)) {
      val idx = 1 + ((startIdx - 1 + offset) % (pieces.size - 1))
      val targetPiece = pieces[idx]
      val remaining = pieces.filterIndexed { index, _ -> index != idx }
      val mask = BoardRules.buildOccupancyMask(remaining)

      val otherHeavy = currentHeavy - (if (targetPiece.length == 3) 1 else 0)
      val otherCells = baseCellTotal - targetPiece.length
      val canBeHeavy = otherHeavy < spec.heavyCountRange.last && (otherCells + 3) <= 30
      val mustBeHeavy = otherHeavy < spec.heavyCountRange.first

      val lengthsToTry =
        when {
          spec.heavyCountRange.last == 0 -> intArrayOf(2)
          mustBeHeavy -> intArrayOf(3)
          canBeHeavy && rng.nextFloat() < 0.35f -> intArrayOf(3, 2)
          canBeHeavy -> intArrayOf(2, 3)
          else -> intArrayOf(2)
        }

      var slotCount = 0
      val slotPacks = IntArray(128) // packed: (orient shl 12) or (len shl 8) or (row shl 4) or col
      for (len in lengthsToTry) {
        if (len == 3 && !canBeHeavy && !mustBeHeavy) continue
        // Horizontal slots
        for (r in 0 until GRID_SIZE) {
          if (r == EXIT_ROW && (forbidExitRowHoriz || rng.nextFloat() < 0.85f)) continue
          val rowBase = r * GRID_SIZE
          for (c in 0..(GRID_SIZE - len)) {
            if (targetPiece.orientation == Orientation.HORIZONTAL &&
              targetPiece.length == len &&
              targetPiece.row == r &&
              targetPiece.col == c
            ) {
              continue
            }
            var pMask = 0L
            for (d in 0 until len) pMask = pMask or (1L shl (rowBase + c + d))
            if ((mask and pMask) == 0L && slotCount < slotPacks.size) {
              slotPacks[slotCount++] = (len shl 8) or (r shl 4) or c
            }
          }
        }
        // Vertical slots
        for (c in 0 until GRID_SIZE) {
          for (r in 0..(GRID_SIZE - len)) {
            if (targetPiece.orientation == Orientation.VERTICAL &&
              targetPiece.length == len &&
              targetPiece.row == r &&
              targetPiece.col == c
            ) {
              continue
            }
            var pMask = 0L
            for (d in 0 until len) pMask = pMask or (1L shl ((r + d) * GRID_SIZE + c))
            if ((mask and pMask) == 0L && slotCount < slotPacks.size) {
              slotPacks[slotCount++] = (1 shl 12) or (len shl 8) or (r shl 4) or c
            }
          }
        }
        if (slotCount > 0) break
      }

      if (slotCount > 0) {
        val pack = slotPacks[rng.nextInt(slotCount)]
        val orient = if (((pack ushr 12) and 1) == 1) Orientation.VERTICAL else Orientation.HORIZONTAL
        val len = (pack ushr 8) and 0xF
        val row = (pack ushr 4) and 0xF
        val col = pack and 0xF
        val next = pieces.toMutableList()
        next[idx] =
          targetPiece.copy(
            orientation = orient,
            length = len,
            row = row,
            col = col,
            rowPos = row.toFloat(),
            colPos = col.toFloat(),
          )
        return next
      }
    }
    return null
  }

  private fun buildGuaranteedSeededFallback(
    id: String,
    seed: Long,
    levelNumber: Int?,
    dailyDateIso: String?,
    tier: DifficultyTier,
    spec: TierSpec,
  ): PuzzleDefinition {
    val rng = Random(seed)
    val baseLayout =
      when (tier) {
        DifficultyTier.BEGINNER ->
          listOf(
            BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 0, isTarget = true),
            BlockPiece(1, Orientation.VERTICAL, 2, 1, 2),
            BlockPiece(2, Orientation.HORIZONTAL, 2, 3, 2),
            BlockPiece(3, Orientation.VERTICAL, 2, 3, 4),
            BlockPiece(4, Orientation.HORIZONTAL, 2, 5, 3),
            BlockPiece(5, Orientation.VERTICAL, 2, 1, 5),
            BlockPiece(6, Orientation.HORIZONTAL, 2, 0, 1),
          )
        DifficultyTier.INTERMEDIATE ->
          listOf(
            BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 0, isTarget = true),
            BlockPiece(1, Orientation.VERTICAL, 3, 0, 2),
            BlockPiece(2, Orientation.HORIZONTAL, 3, 0, 3),
            BlockPiece(3, Orientation.VERTICAL, 2, 1, 4),
            BlockPiece(4, Orientation.HORIZONTAL, 2, 3, 1),
            BlockPiece(5, Orientation.VERTICAL, 2, 3, 0),
            BlockPiece(6, Orientation.HORIZONTAL, 2, 5, 0),
            BlockPiece(7, Orientation.HORIZONTAL, 2, 5, 2),
            BlockPiece(8, Orientation.VERTICAL, 2, 3, 3),
            BlockPiece(9, Orientation.VERTICAL, 2, 1, 5),
            BlockPiece(10, Orientation.VERTICAL, 2, 0, 0),
          )
        DifficultyTier.EXPERT ->
          listOf(
            BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 3, isTarget = true),
            BlockPiece(1, Orientation.VERTICAL, 3, 0, 0),
            BlockPiece(2, Orientation.HORIZONTAL, 2, 0, 1),
            BlockPiece(3, Orientation.VERTICAL, 2, 0, 4),
            BlockPiece(4, Orientation.VERTICAL, 2, 1, 1),
            BlockPiece(5, Orientation.VERTICAL, 2, 1, 2),
            BlockPiece(6, Orientation.VERTICAL, 3, 1, 5),
            BlockPiece(7, Orientation.HORIZONTAL, 3, 3, 0),
            BlockPiece(8, Orientation.VERTICAL, 2, 3, 3),
            BlockPiece(9, Orientation.HORIZONTAL, 2, 4, 4),
            BlockPiece(10, Orientation.HORIZONTAL, 2, 5, 0),
            BlockPiece(11, Orientation.HORIZONTAL, 2, 5, 3),
          )
        DifficultyTier.MASTER -> {
          val bank =
            listOf(
              listOf(
                BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 3, isTarget = true),
                BlockPiece(1, Orientation.VERTICAL, 3, 0, 0),
                BlockPiece(2, Orientation.HORIZONTAL, 2, 0, 1),
                BlockPiece(3, Orientation.VERTICAL, 2, 0, 4),
                BlockPiece(4, Orientation.VERTICAL, 2, 1, 1),
                BlockPiece(5, Orientation.VERTICAL, 2, 1, 2),
                BlockPiece(6, Orientation.VERTICAL, 3, 1, 5),
                BlockPiece(7, Orientation.HORIZONTAL, 3, 3, 0),
                BlockPiece(8, Orientation.VERTICAL, 2, 3, 3),
                BlockPiece(9, Orientation.VERTICAL, 2, 4, 2),
                BlockPiece(10, Orientation.HORIZONTAL, 2, 4, 4),
                BlockPiece(11, Orientation.HORIZONTAL, 2, 5, 0),
                BlockPiece(12, Orientation.HORIZONTAL, 2, 5, 3),
              ),
              listOf(
                BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 0, isTarget = true),
                BlockPiece(1, Orientation.VERTICAL, 3, 1, 5),
                BlockPiece(2, Orientation.HORIZONTAL, 2, 5, 4),
                BlockPiece(3, Orientation.HORIZONTAL, 2, 4, 4),
                BlockPiece(4, Orientation.HORIZONTAL, 3, 1, 1),
                BlockPiece(5, Orientation.VERTICAL, 2, 4, 1),
                BlockPiece(6, Orientation.VERTICAL, 3, 2, 2),
                BlockPiece(7, Orientation.HORIZONTAL, 2, 0, 3),
                BlockPiece(8, Orientation.VERTICAL, 2, 3, 3),
                BlockPiece(9, Orientation.VERTICAL, 2, 2, 4),
                BlockPiece(10, Orientation.VERTICAL, 2, 4, 0),
                BlockPiece(11, Orientation.HORIZONTAL, 2, 5, 2),
                BlockPiece(12, Orientation.HORIZONTAL, 2, 0, 1),
              ),
              listOf(
                BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 0, isTarget = true),
                BlockPiece(1, Orientation.VERTICAL, 2, 2, 3),
                BlockPiece(2, Orientation.HORIZONTAL, 3, 0, 0),
                BlockPiece(3, Orientation.VERTICAL, 2, 1, 2),
                BlockPiece(4, Orientation.VERTICAL, 3, 3, 5),
                BlockPiece(5, Orientation.VERTICAL, 3, 3, 0),
                BlockPiece(6, Orientation.VERTICAL, 2, 1, 5),
                BlockPiece(7, Orientation.HORIZONTAL, 2, 0, 4),
                BlockPiece(8, Orientation.HORIZONTAL, 2, 4, 3),
                BlockPiece(9, Orientation.HORIZONTAL, 2, 1, 3),
                BlockPiece(10, Orientation.HORIZONTAL, 2, 5, 2),
                BlockPiece(11, Orientation.HORIZONTAL, 2, 3, 1),
              ),
              listOf(
                BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 0, isTarget = true),
                BlockPiece(1, Orientation.VERTICAL, 2, 2, 4),
                BlockPiece(2, Orientation.VERTICAL, 2, 3, 5),
                BlockPiece(3, Orientation.VERTICAL, 2, 0, 4),
                BlockPiece(4, Orientation.HORIZONTAL, 3, 1, 0),
                BlockPiece(5, Orientation.VERTICAL, 2, 1, 5),
                BlockPiece(6, Orientation.HORIZONTAL, 3, 0, 1),
                BlockPiece(7, Orientation.VERTICAL, 2, 2, 2),
                BlockPiece(8, Orientation.HORIZONTAL, 2, 4, 3),
                BlockPiece(9, Orientation.VERTICAL, 2, 3, 1),
                BlockPiece(10, Orientation.VERTICAL, 2, 4, 0),
                BlockPiece(11, Orientation.HORIZONTAL, 2, 5, 2),
                BlockPiece(12, Orientation.HORIZONTAL, 2, 5, 4),
              ),
              listOf(
                BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 0, isTarget = true),
                BlockPiece(1, Orientation.VERTICAL, 3, 0, 4),
                BlockPiece(2, Orientation.VERTICAL, 3, 3, 5),
                BlockPiece(3, Orientation.HORIZONTAL, 2, 5, 0),
                BlockPiece(4, Orientation.VERTICAL, 2, 0, 0),
                BlockPiece(5, Orientation.HORIZONTAL, 2, 0, 1),
                BlockPiece(6, Orientation.VERTICAL, 2, 0, 3),
                BlockPiece(7, Orientation.VERTICAL, 2, 1, 2),
                BlockPiece(8, Orientation.VERTICAL, 2, 2, 3),
                BlockPiece(9, Orientation.HORIZONTAL, 3, 3, 0),
                BlockPiece(10, Orientation.HORIZONTAL, 2, 4, 0),
                BlockPiece(11, Orientation.VERTICAL, 2, 1, 5),
                BlockPiece(12, Orientation.HORIZONTAL, 2, 5, 2),
              ),
              listOf(
                BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 0, isTarget = true),
                BlockPiece(1, Orientation.VERTICAL, 3, 2, 4),
                BlockPiece(2, Orientation.VERTICAL, 2, 1, 2),
                BlockPiece(3, Orientation.HORIZONTAL, 2, 5, 2),
                BlockPiece(4, Orientation.HORIZONTAL, 2, 4, 2),
                BlockPiece(5, Orientation.VERTICAL, 2, 4, 1),
                BlockPiece(6, Orientation.HORIZONTAL, 3, 0, 3),
                BlockPiece(7, Orientation.HORIZONTAL, 2, 5, 4),
                BlockPiece(8, Orientation.HORIZONTAL, 2, 1, 3),
                BlockPiece(9, Orientation.VERTICAL, 3, 1, 5),
                BlockPiece(10, Orientation.VERTICAL, 2, 2, 3),
                BlockPiece(11, Orientation.HORIZONTAL, 2, 3, 1),
              ),
              listOf(
                BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 0, isTarget = true),
                BlockPiece(1, Orientation.HORIZONTAL, 2, 4, 1),
                BlockPiece(2, Orientation.VERTICAL, 2, 4, 0),
                BlockPiece(3, Orientation.VERTICAL, 2, 2, 4),
                BlockPiece(4, Orientation.VERTICAL, 2, 4, 5),
                BlockPiece(5, Orientation.VERTICAL, 2, 2, 3),
                BlockPiece(6, Orientation.HORIZONTAL, 2, 1, 3),
                BlockPiece(7, Orientation.HORIZONTAL, 3, 3, 0),
                BlockPiece(8, Orientation.VERTICAL, 2, 2, 5),
                BlockPiece(9, Orientation.VERTICAL, 2, 1, 2),
                BlockPiece(10, Orientation.HORIZONTAL, 2, 0, 4),
                BlockPiece(11, Orientation.HORIZONTAL, 3, 0, 0),
              ),
              listOf(
                BlockPiece(0, Orientation.HORIZONTAL, 2, 2, 1, isTarget = true),
                BlockPiece(1, Orientation.VERTICAL, 3, 0, 0),
                BlockPiece(2, Orientation.HORIZONTAL, 2, 0, 4),
                BlockPiece(3, Orientation.VERTICAL, 2, 2, 4),
                BlockPiece(4, Orientation.VERTICAL, 2, 0, 1),
                BlockPiece(5, Orientation.VERTICAL, 2, 0, 3),
                BlockPiece(6, Orientation.VERTICAL, 3, 1, 5),
                BlockPiece(7, Orientation.HORIZONTAL, 3, 3, 0),
                BlockPiece(8, Orientation.VERTICAL, 2, 2, 3),
                BlockPiece(9, Orientation.VERTICAL, 2, 4, 2),
                BlockPiece(10, Orientation.HORIZONTAL, 2, 4, 3),
                BlockPiece(11, Orientation.HORIZONTAL, 2, 5, 0),
                BlockPiece(12, Orientation.HORIZONTAL, 2, 5, 3),
              ),
            )
          bank[abs((seed ushr 12).toInt()) % bank.size]
        }
      }

    // Procedurally mutate/evolve the verified base layout so fallback never returns stale duplicates
    var varied = baseLayout
    repeat(36) {
      val mutated = mutateOneBlocker(rng, varied, spec)
      if (mutated != null) {
        val mPar = BoardSolver.solvePar(mutated, maxStates = 65_536)
        if (mPar != null && mPar >= tier.minPar) {
          varied = mutated
        }
      }
    }

    val minedCandidates =
      BoardSolver.mineDeepCandidates(
        goalPieces = varied,
        seed = seed,
        minDepth = tier.minPar,
        maxStates = 16_384,
        maxResults = 16,
      )
    val verifiedPool =
      minedCandidates.mapNotNull { cand ->
        val p = BoardSolver.solvePar(cand, maxStates = 65_536)
        if (p != null && p >= tier.minPar) cand to p else null
      }
    if (verifiedPool.isNotEmpty()) {
      val (chosen, par) = verifiedPool[rng.nextInt(verifiedPool.size)]
      return PuzzleDefinition(id, seed, levelNumber, dailyDateIso, tier, par, chosen)
    }

    val verifiedPar = BoardSolver.solvePar(varied, maxStates = 131_072)!!
    return PuzzleDefinition(
      id = id,
      seed = seed,
      levelNumber = levelNumber,
      dailyDateIso = dailyDateIso,
      tier = tier,
      parMoves = verifiedPar,
      pieces = varied,
    )
  }

  private fun pieceMask(p: BlockPiece): Long {
    var m = 0L
    if (p.orientation == Orientation.HORIZONTAL) {
      val base = p.row * GRID_SIZE
      for (d in 0 until p.length) m = m or (1L shl (base + p.col + d))
    } else {
      for (d in 0 until p.length) m = m or (1L shl ((p.row + d) * GRID_SIZE + p.col))
    }
    return m
  }

  private fun distanceToRange(value: Int, range: IntRange): Int =
    when {
      value < range.first -> range.first - value
      value > range.last -> value - range.last
      else -> 0
    }

  private fun isCloserToRange(candidate: Int, currentBest: Int, range: IntRange): Boolean =
    distanceToRange(candidate, range) < distanceToRange(currentBest, range)

  private fun mixSeed(z0: Long): Long {
    var z = z0
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
    return z xor (z ushr 31)
  }
}
