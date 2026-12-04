package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PuzzleEngineTest {

  @Test
  fun `deterministic level generation produces identical puzzles for same level`() {
    val first = PuzzleGenerator.generateLevel(12)
    val second = PuzzleGenerator.generateLevel(12)
    assertEquals(first, second)

    val dailyA = PuzzleGenerator.generateDaily("2026-11-28")
    val dailyB = PuzzleGenerator.generateDaily("2026-11-28")
    assertEquals(dailyA, dailyB)
  }

  @Test
  fun `levels across all 4 tiers are valid, solver-verified, and match tier par bounds`() {
    val sampleLevels = listOf(1, 5, 15, 16, 25, 40, 41, 58, 75, 76, 85, 100)
    for (lvl in sampleLevels) {
      val puzzle = PuzzleGenerator.generateLevel(lvl)
      assertTrue("Layout invalid on level $lvl", BoardRules.validateLayout(puzzle.pieces))
      val verifiedPar = BoardSolver.solvePar(puzzle.pieces, maxStates = 131_072)
      assertNotNull("Level $lvl unsolvable", verifiedPar)
      assertEquals("Par mismatch on level $lvl", verifiedPar, puzzle.parMoves)

      val expectedTier = DifficultyTier.forLevel(lvl)
      assertEquals(expectedTier, puzzle.tier)
      assertTrue(
        "Level $lvl par=${puzzle.parMoves} below tier ${expectedTier.label} min ${expectedTier.minPar}",
        puzzle.parMoves >= expectedTier.minPar,
      )
      if (expectedTier == DifficultyTier.BEGINNER) {
        assertTrue(
          "Beginner level $lvl should not use 1x3/3x1 heavy beams",
          puzzle.pieces.none { !it.isTarget && it.length == 3 },
        )
      }
      if (expectedTier != DifficultyTier.BEGINNER) {
        assertTrue(
          "Intermediate+ level $lvl should include heavy beams",
          puzzle.pieces.any { !it.isTarget && it.length == 3 },
        )
      }
    }
  }

  @Test
  fun `move validation and collision rules block overlapping and off-axis slides`() {
    val pieces =
      listOf(
        BlockPiece(0, Orientation.HORIZONTAL, 2, row = 2, col = 0, isTarget = true),
        BlockPiece(1, Orientation.VERTICAL, 2, row = 1, col = 3),
        BlockPiece(2, Orientation.HORIZONTAL, 3, row = 0, col = 0),
      )

    // Target at (2,0) can slide right only to col=1 because piece 1 is at col=3
    val targetBounds = BoardRules.computeSlideBounds(pieces, 0)
    assertEquals(0..1, targetBounds)
    assertTrue(BoardRules.isMoveValid(pieces, 0, targetRow = 2, targetCol = 1))
    assertFalse(BoardRules.isMoveValid(pieces, 0, targetRow = 2, targetCol = 2))
    assertFalse(BoardRules.isMoveValid(pieces, 0, targetRow = 2, targetCol = 4))
    // Off-axis move rejected
    assertFalse(BoardRules.isMoveValid(pieces, 0, targetRow = 1, targetCol = 0))

    // Move vertical piece 1 out of row 2 (down to row 3)
    val vertBounds = BoardRules.computeSlideBounds(pieces, 1)
    assertEquals(0..4, vertBounds)
    val afterClear = BoardRules.applyMove(pieces, 1, targetRow = 3, targetCol = 3)
    assertFalse(BoardRules.isSolved(afterClear))

    // Now target can slide unobstructed in 1 move straight to col=4 (exit notch)
    assertTrue(BoardRules.isMoveValid(afterClear, 0, targetRow = 2, targetCol = 4))
    val solvedBoard = BoardRules.applyMove(afterClear, 0, targetRow = 2, targetCol = 4)
    assertTrue(BoardRules.isSolved(solvedBoard))
  }

  @Test
  fun `ghost hint solver returns exact optimal next move from mid-game state`() {
    val puzzle = PuzzleGenerator.generateLevel(18)
    var current = puzzle.pieces
    var stepsTaken = 0
    while (!BoardRules.isSolved(current) && stepsTaken < puzzle.parMoves + 2) {
      val hint = BoardSolver.solveFirstMove(current)
      assertNotNull("Hint should exist before puzzle is solved", hint)
      hint!!
      val bounds = BoardRules.computeContinuousBounds(current, hint.pieceId)
      val movedPiece = current.firstOrNull { it.id == hint.pieceId }
      assertTrue(
        "Invalid hint=$hint for piece=$movedPiece bounds=$bounds slideBounds=${BoardRules.computeSlideBounds(current, hint.pieceId)}",
        BoardRules.isMoveValid(current, hint.pieceId, hint.toRow, hint.toCol),
      )
      current = BoardRules.applyMove(current, hint.pieceId, hint.toRow, hint.toCol)
      stepsTaken++
    }
    assertTrue("Following Ghost Hints should solve the board", BoardRules.isSolved(current))
    assertEquals("Following Ghost Hints should match exact par", puzzle.parMoves, stepsTaken)
  }

  @Test
  fun `calendar streak calculation handles consecutive days and broken streaks`() {
    val today = "2026-11-28"
    val consecutive = listOf("2026-11-28", "2026-11-27", "2026-11-26", "2026-11-24")
    assertEquals(3, CalendarUtils.calculateCurrentStreak(consecutive, today))
    assertEquals(3, CalendarUtils.calculateBestStreak(consecutive))

    val yesterdayStillActive = listOf("2026-11-27", "2026-11-26")
    assertEquals(2, CalendarUtils.calculateCurrentStreak(yesterdayStillActive, today))

    val broken = listOf("2026-11-25", "2026-11-24", "2026-11-23")
    assertEquals(0, CalendarUtils.calculateCurrentStreak(broken, today))
    assertEquals(3, CalendarUtils.calculateBestStreak(broken))
  }

  @Test
  fun `continuous sliding rests at fractional coordinates without snapping and preserves collisions and hints`() {
    val pieces =
      listOf(
        BlockPiece(0, Orientation.HORIZONTAL, 2, row = 2, col = 0, isTarget = true),
        BlockPiece(1, Orientation.VERTICAL, 2, row = 1, col = 3),
      )

    // Slide target block to fractional colPos = 0.63f (never snaps to 1.0f or 0.0f)
    val moved = BoardRules.applyContinuousMove(pieces, 0, targetRowPos = 2f, targetColPos = 0.63f)
    assertEquals(0.63f, moved[0].colPos, 0.001f)

    // Vertical piece 1 can still slide smoothly to fractional rowPos = 2.45f because col 3 is clear
    val clearedPartial = BoardRules.applyContinuousMove(moved, 1, targetRowPos = 2.45f, targetColPos = 3f)
    assertEquals(2.45f, clearedPartial[1].rowPos, 0.001f)

    // Because piece 1 at rowPos = 2.45f still overlaps row 2 [2..3], target remains blocked before col 3
    val blockedBounds = BoardRules.computeContinuousBounds(clearedPartial, 0)
    assertEquals(1.0f, blockedBounds.endInclusive, 0.01f)

    // Continuous Ghost Hint stays solvable and valid from fractional positions
    val hint = BoardSolver.solveFirstMoveContinuous(clearedPartial)
    assertNotNull(hint)
  }

  @Test
  fun `master levels 100 to 150 are structurally distinct, unpredictable, valid, and solver-verified`() {
    val signatures = HashMap<Set<String>, Int>()
    val parCounts = HashSet<Int>()
    val targetCols = HashSet<Int>()
    for (lvl in 100..150) {
      val puzzle = PuzzleGenerator.generateLevel(lvl)
      assertTrue("Layout invalid on Lv$lvl", BoardRules.validateLayout(puzzle.pieces))
      val verifiedPar = BoardSolver.solvePar(puzzle.pieces, maxStates = 131_072)
      assertNotNull("Lv$lvl unsolvable", verifiedPar)
      assertEquals("Par mismatch on Lv$lvl", verifiedPar, puzzle.parMoves)
      assertTrue("Lv$lvl par=${puzzle.parMoves} below Master min", puzzle.parMoves >= 21)
      assertTrue(
        "Lv$lvl should include heavy beams",
        puzzle.pieces.any { !it.isTarget && it.length == 3 },
      )

      val signature =
        puzzle.pieces
          .map { p -> "${p.orientation.name[0]}${p.length}@${p.row},${p.col}${if (p.isTarget) "T" else ""}" }
          .toSet()
      val prevLvl = signatures.put(signature, lvl)
      assertTrue(
        "Duplicate puzzle layout detected on Lv$lvl (same as Lv$prevLvl, par=${puzzle.parMoves}, pieces=${puzzle.pieces.size})",
        prevLvl == null,
      )
      parCounts.add(puzzle.parMoves)
      targetCols.add(puzzle.pieces.first { it.isTarget }.col)
    }
    assertEquals(51, signatures.size)
    assertTrue("Expected varied par difficulties across Lv100..150, got $parCounts", parCounts.size >= 6)
    assertTrue("Expected varied target starting columns across Lv100..150, got $targetCols", targetCols.size >= 2)
  }

  @Test
  fun `hint sprint puzzles are deterministic, valid, and solvable`() {
    for (idx in 0..4) {
      val a = PuzzleGenerator.generateHintSprint(idx)
      val b = PuzzleGenerator.generateHintSprint(idx)
      assertEquals(a, b)
      assertEquals(DifficultyTier.INTERMEDIATE, a.tier)
      assertTrue(BoardRules.validateLayout(a.pieces))
      val verifiedPar = BoardSolver.solvePar(a.pieces, maxStates = 131_072)
      assertNotNull(verifiedPar)
      assertEquals(verifiedPar, a.parMoves)
    }
  }
}
