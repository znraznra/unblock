package com.example.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.DailyStreakStats
import com.example.data.UserPreferences
import com.example.engine.DifficultyTier
import com.example.ui.components.HintBalancePill
import com.example.ui.theme.LocalUnblockPalette

@Composable
fun HomeScreen(
  prefs: UserPreferences,
  completedLevelsCount: Int,
  totalStars: Int,
  dailyStats: DailyStreakStats,
  onPlayLevel: (Int) -> Unit,
  onOpenLevels: () -> Unit,
  onOpenDaily: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenEarnHints: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val palette = LocalUnblockPalette.current
  val nextLevel = prefs.highestUnlockedLevel.coerceAtLeast(1)
  val nextTier = DifficultyTier.forLevel(nextLevel)

  LazyColumn(
    modifier = modifier.fillMaxSize().background(palette.background),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    item {
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 580.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            color = palette.surface,
            shape = RoundedCornerShape(12.dp),
          ) {
            Text(
              text = "6×6 Logic Puzzle",
              style = MaterialTheme.typography.labelLarge,
              color = palette.onSurfaceMuted,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
          HintBalancePill(
            hintBalance = prefs.hintBalance,
            onClick = onOpenEarnHints,
          )
        }

        // Brand Hero Card with geometric mini-board art
        Card(
          shape = RoundedCornerShape(24.dp),
          colors = CardDefaults.cardColors(containerColor = palette.surface),
          modifier =
            Modifier.fillMaxWidth()
              .border(1.dp, palette.blockerBorder.copy(alpha = 0.28f), RoundedCornerShape(24.dp)),
        ) {
          Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = "Unblock!",
                  style = MaterialTheme.typography.displaySmall,
                  color = palette.onSurface,
                )
                Text(
                  text = "100% Offline · Minimalist 6×6 Logic",
                  style = MaterialTheme.typography.bodyMedium,
                  color = palette.onSurfaceMuted,
                )
              }

              // Geometric mini-board emblem matching launcher identity
              Canvas(
                modifier =
                  Modifier.size(68.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.boardTray)
                    .border(2.dp, palette.boardFrame, RoundedCornerShape(16.dp))
              ) {
                val u = size.width / 6f
                // Vertical blocker
                drawRoundRect(
                  color = palette.blockerVertical,
                  topLeft = Offset(u * 0.6f, u * 0.7f),
                  size = Size(u * 1.4f, u * 2.8f),
                  cornerRadius = CornerRadius(6f, 6f),
                )
                // Horizontal blocker
                drawRoundRect(
                  color = palette.blockerHorizontal,
                  topLeft = Offset(u * 2.3f, u * 0.7f),
                  size = Size(u * 3.0f, u * 1.3f),
                  cornerRadius = CornerRadius(6f, 6f),
                )
                // Coral target block aligned with right exit notch
                drawRoundRect(
                  color = palette.targetBlock,
                  topLeft = Offset(u * 2.4f, u * 2.4f),
                  size = Size(u * 3.2f, u * 1.3f),
                  cornerRadius = CornerRadius(6f, 6f),
                )
                // Bottom horizontal blocker
                drawRoundRect(
                  color = palette.blockerHeavy,
                  topLeft = Offset(u * 0.6f, u * 4.1f),
                  size = Size(u * 4.6f, u * 1.2f),
                  cornerRadius = CornerRadius(6f, 6f),
                )
              }
            }

            Button(
              onClick = { onPlayLevel(nextLevel) },
              shape = RoundedCornerShape(16.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = palette.primary,
                  contentColor = palette.onPrimary,
                ),
              modifier = Modifier.fillMaxWidth().height(56.dp).testTag("home_play_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text =
                  if (completedLevelsCount == 0 && nextLevel == 1) {
                    "Start Level 1 · ${nextTier.label}"
                  } else {
                    "Continue Level $nextLevel · ${nextTier.label}"
                  },
                style = MaterialTheme.typography.titleMedium,
              )
            }
          }
        }

        // Quick Progress Strip
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          QuickStatCard(
            icon = {
              Icon(Icons.Rounded.GridView, contentDescription = null, tint = palette.accentHint)
            },
            label = "Cleared",
            value = "$completedLevelsCount",
            modifier = Modifier.weight(1f),
          )
          QuickStatCard(
            icon = {
              Icon(Icons.Rounded.Star, contentDescription = null, tint = palette.accentStar)
            },
            label = "Stars",
            value = "$totalStars",
            modifier = Modifier.weight(1f),
          )
          QuickStatCard(
            icon = {
              Icon(
                Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                tint = palette.primary,
              )
            },
            label = "Streak",
            value = "${dailyStats.currentStreak}d",
            modifier = Modifier.weight(1f),
          )
        }

        // Daily Challenge Spotlight Card
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = palette.surface),
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(20.dp))
              .clickable(onClick = onOpenDaily)
              .testTag("home_daily_card"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp),
              modifier = Modifier.weight(1f),
            ) {
              Surface(
                color = palette.primary.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(48.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Rounded.CalendarToday,
                    contentDescription = null,
                    tint = palette.primary,
                  )
                }
              }
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = "Daily Challenge",
                  style = MaterialTheme.typography.titleMedium,
                  color = palette.onSurface,
                )
                Text(
                  text =
                    if (dailyStats.todayCompleted) {
                      "Today solved · ${dailyStats.currentStreak}-day streak"
                    } else {
                      "Same seeded board worldwide · ${dailyStats.currentStreak}-day streak"
                    },
                  style = MaterialTheme.typography.bodyMedium,
                  color = palette.onSurfaceMuted,
                )
              }
            }
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
              contentDescription = null,
              tint = palette.onSurfaceMuted,
            )
          }
        }

        // Secondary Actions Row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          FilledTonalButton(
            onClick = onOpenLevels,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.weight(1f).height(52.dp).testTag("home_levels_button"),
          ) {
            Icon(Icons.Rounded.GridView, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("All Tiers")
          }
          FilledTonalButton(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.weight(1f).height(52.dp).testTag("home_settings_button"),
          ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Themes & Backup")
          }
        }
      }
    }
  }
}

@Composable
private fun QuickStatCard(
  icon: @Composable () -> Unit,
  label: String,
  value: String,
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
      verticalArrangement = Arrangement.spacedBy(6.dp),
      horizontalAlignment = Alignment.Start,
    ) {
      icon()
      Text(
        text = value,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = palette.onSurface,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = palette.onSurfaceMuted,
      )
    }
  }
}
