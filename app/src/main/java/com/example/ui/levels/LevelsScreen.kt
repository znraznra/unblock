package com.example.ui.levels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.LevelRecordEntity
import com.example.engine.DifficultyTier
import com.example.ui.components.HintBalancePill
import com.example.ui.game.LevelTimer
import com.example.ui.theme.LocalUnblockPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LevelsScreen(
  records: Map<Int, LevelRecordEntity>,
  tierBestTimes: Map<DifficultyTier, Long>,
  highestUnlockedLevel: Int,
  hintBalance: Int = 0,
  onSelectLevel: (Int) -> Unit,
  onOpenEarnHints: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val palette = LocalUnblockPalette.current
  var selectedTier by rememberSaveable { mutableStateOf(DifficultyTier.BEGINNER) }

  val tierLevels =
    when (selectedTier) {
      DifficultyTier.BEGINNER -> (1..15).toList()
      DifficultyTier.INTERMEDIATE -> (16..40).toList()
      DifficultyTier.EXPERT -> (41..75).toList()
      DifficultyTier.MASTER -> {
        val topMaster = maxOf(100, highestUnlockedLevel + 5)
        (76..topMaster).toList()
      }
    }

  LazyColumn(
    modifier = modifier.fillMaxSize().background(palette.background),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Puzzle Tiers",
            style = MaterialTheme.typography.headlineMedium,
            color = palette.onBackground,
          )
          HintBalancePill(
            hintBalance = hintBalance,
            onClick = onOpenEarnHints,
          )
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          DifficultyTier.entries.forEach { tier ->
            FilterChip(
              selected = selectedTier == tier,
              onClick = { selectedTier = tier },
              label = { Text(tier.label) },
              modifier = Modifier.testTag("tier_chip_${tier.id}"),
            )
          }
        }

        // Tier summary & best time banner
        Surface(
          color = palette.surface,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = selectedTier.label,
                style = MaterialTheme.typography.titleMedium,
                color = palette.onSurface,
              )
              Text(
                text = selectedTier.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceMuted,
              )
            }
            val bestTierMs = tierBestTimes[selectedTier]
            if (bestTierMs != null && bestTierMs > 0L) {
              Surface(
                color = palette.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = palette.accentSuccess,
                    modifier = Modifier.size(14.dp),
                  )
                  Text(
                    text = "Best ${LevelTimer.formatMillis(bestTierMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onSurface,
                  )
                }
              }
            }
          }
        }
      }
    }

    val rows = tierLevels.chunked(3)
    items(rows, key = { it.first() }) { rowLevels ->
      Row(
        modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        for (lvl in rowLevels) {
          val record = records[lvl]
          val unlocked = lvl <= highestUnlockedLevel || record?.completed == true
          LevelTile(
            levelNumber = lvl,
            record = record,
            unlocked = unlocked,
            onClick = { if (unlocked) onSelectLevel(lvl) },
            modifier = Modifier.weight(1f),
          )
        }
        repeat(3 - rowLevels.size) { Spacer(modifier = Modifier.weight(1f)) }
      }
    }
  }
}

@Composable
private fun LevelTile(
  levelNumber: Int,
  record: LevelRecordEntity?,
  unlocked: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalUnblockPalette.current
  val isCompleted = record?.completed == true
  val bg =
    when {
      isCompleted -> palette.surfaceVariant
      unlocked -> palette.surface
      else -> palette.surface.copy(alpha = 0.5f)
    }

  Box(
    modifier =
      modifier
        .height(88.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(bg)
        .border(
          width = if (unlocked && !isCompleted) 1.5.dp else 1.dp,
          color =
            if (unlocked && !isCompleted) {
              palette.primary.copy(alpha = 0.65f)
            } else {
              palette.blockerBorder.copy(alpha = 0.25f)
            },
          shape = RoundedCornerShape(16.dp),
        )
        .clickable(enabled = unlocked, onClick = onClick)
        .padding(10.dp)
        .testTag("level_tile_$levelNumber"),
  ) {
    Column(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.SpaceBetween,
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = "$levelNumber",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = if (unlocked) palette.onSurface else palette.onSurfaceMuted,
      )

      if (!unlocked) {
        Icon(
          imageVector = Icons.Rounded.Lock,
          contentDescription = null,
          tint = palette.onSurfaceMuted,
          modifier = Modifier.size(16.dp),
        )
      } else if (isCompleted && record != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
          for (s in 1..3) {
            Icon(
              imageVector = Icons.Rounded.Star,
              contentDescription = null,
              tint = if (s <= record.stars) palette.accentStar else palette.onSurfaceMuted.copy(alpha = 0.35f),
              modifier = Modifier.size(14.dp),
            )
          }
        }
        Text(
          text =
            if (record.bestTimeMs > 0L) {
              "${record.bestMoves}m · ${LevelTimer.formatMillis(record.bestTimeMs)}"
            } else {
              "${record.bestMoves} moves"
            },
          style = MaterialTheme.typography.labelSmall,
          color = palette.onSurfaceMuted,
          maxLines = 1,
        )
      } else {
        Text(
          text = "Play",
          style = MaterialTheme.typography.labelSmall,
          color = palette.primary,
        )
      }
    }
  }
}
