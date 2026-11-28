package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "level_records")
data class LevelRecordEntity(
  @PrimaryKey val levelNumber: Int,
  val tierName: String,
  val completed: Boolean,
  val stars: Int,
  val bestMoves: Int,
  val bestTimeMs: Long,
  val parMoves: Int,
  val updatedAtMs: Long,
)

@Entity(tableName = "daily_challenges")
data class DailyChallengeEntity(
  @PrimaryKey val dateIso: String,
  val completed: Boolean,
  val moves: Int,
  val parMoves: Int,
  val timeMs: Long,
  val stars: Int,
  val completedAtMs: Long,
)

data class TierBestTime(val tierName: String, val bestTimeMs: Long)
