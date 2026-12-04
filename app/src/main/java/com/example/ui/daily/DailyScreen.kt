package com.example.ui.daily

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.DailyChallengeEntity
import com.example.data.DailyStreakStats
import com.example.engine.CalendarUtils
import com.example.ui.components.HintBalancePill
import com.example.ui.game.LevelTimer
import com.example.ui.theme.LocalUnblockPalette

@Composable
fun DailyScreen(
  dailyStats: DailyStreakStats,
  history: List<DailyChallengeEntity>,
  hintBalance: Int = 0,
  onPlayDaily: (String) -> Unit,
  onOpenEarnHints: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val palette = LocalUnblockPalette.current
  val todayIso = CalendarUtils.todayIso()

  LazyColumn(
    modifier = modifier.fillMaxSize().background(palette.background),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    item {
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 580.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Daily Challenge",
            style = MaterialTheme.typography.headlineMedium,
            color = palette.onBackground,
          )
          HintBalancePill(
            hintBalance = hintBalance,
            onClick = onOpenEarnHints,
          )
        }

        // Today's Deterministic Puzzle Card
        Card(
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = palette.surface),
          modifier =
            Modifier.fillMaxWidth()
              .border(1.dp, palette.primary.copy(alpha = 0.4f), RoundedCornerShape(22.dp)),
        ) {
          Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.CalendarToday,
                  contentDescription = null,
                  tint = palette.primary,
                )
                Column {
                  Text(
                    text = "Today · $todayIso",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onSurface,
                  )
                  Text(
                    text = "Deterministic puzzle · First clear earns +2 hints",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceMuted,
                  )
                }
              }
              if (dailyStats.todayCompleted) {
                Icon(
                  imageVector = Icons.Rounded.CheckCircle,
                  contentDescription = null,
                  tint = palette.accentSuccess,
                )
              }
            }

            val todayRec = dailyStats.todayRecord
            if (todayRec != null && todayRec.completed) {
              Surface(
                color = palette.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(12.dp),
                  horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                  Text(
                    text = "Moves: ${todayRec.moves}/${todayRec.parMoves}",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurface,
                  )
                  Text(
                    text = "Time: ${LevelTimer.formatMillis(todayRec.timeMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurface,
                  )
                  Text(
                    text = "${todayRec.stars} ★",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accentStar,
                  )
                }
              }
            }

            Button(
              onClick = { onPlayDaily(todayIso) },
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().height(52.dp).testTag("daily_play_button"),
            ) {
              Icon(Icons.Rounded.PlayArrow, contentDescription = null)
              Spacer(Modifier.width(8.dp))
              Text(
                if (dailyStats.todayCompleted) "Replay Today's Puzzle" else "Play Today's Puzzle"
              )
            }
          }
        }

        // Streak Stats
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          StreakCard(
            title = "Current Streak",
            value = "${dailyStats.currentStreak} days",
            tint = palette.primary,
            modifier = Modifier.weight(1f).testTag("current_streak_card"),
          )
          StreakCard(
            title = "Best Streak",
            value = "${dailyStats.bestStreak} days",
            tint = palette.accentStar,
            modifier = Modifier.weight(1f),
          )
          StreakCard(
            title = "Solved",
            value = "${dailyStats.totalCompleted}",
            tint = palette.accentSuccess,
            modifier = Modifier.weight(1f),
          )
        }

        if (history.isNotEmpty()) {
          Text(
            text = "Recent Completions",
            style = MaterialTheme.typography.titleMedium,
            color = palette.onBackground,
            modifier = Modifier.padding(top = 4.dp),
          )
        }
      }
    }

    if (history.isEmpty()) {
      item {
        Surface(
          color = palette.surface,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().widthIn(max = 580.dp),
        ) {
          Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.LocalFireDepartment,
              contentDescription = null,
              tint = palette.primary,
              modifier = Modifier.size(28.dp),
            )
            Text(
              text = "Start your daily streak today",
              style = MaterialTheme.typography.titleMedium,
              color = palette.onSurface,
            )
            Text(
              text = "Every day unlocks one deterministic seeded challenge stored offline.",
              style = MaterialTheme.typography.bodyMedium,
              color = palette.onSurfaceMuted,
            )
          }
        }
      }
    } else {
      items(history.take(14), key = { it.dateIso }) { entry ->
        Surface(
          color = palette.surface,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().widthIn(max = 580.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column {
              Text(
                text = entry.dateIso,
                style = MaterialTheme.typography.titleMedium,
                color = palette.onSurface,
              )
              Text(
                text = "${entry.moves} moves (par ${entry.parMoves}) · ${LevelTimer.formatMillis(entry.timeMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceMuted,
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
              for (s in 1..3) {
                Icon(
                  imageVector = Icons.Rounded.Star,
                  contentDescription = null,
                  tint =
                    if (s <= entry.stars) palette.accentStar else palette.onSurfaceMuted.copy(alpha = 0.3f),
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StreakCard(
  title: String,
  value: String,
  tint: androidx.compose.ui.graphics.Color,
  modifier: Modifier = Modifier,
) {
  val palette = LocalUnblockPalette.current
  Surface(
    color = palette.surface,
    shape = RoundedCornerShape(16.dp),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = tint,
      )
      Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = palette.onSurfaceMuted,
      )
    }
  }
}
