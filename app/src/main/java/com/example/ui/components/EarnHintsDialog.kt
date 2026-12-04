package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.UserPreferences
import com.example.engine.CalendarUtils
import com.example.ui.theme.LocalUnblockPalette

@Composable
fun HintBalancePill(
  hintBalance: Int,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalUnblockPalette.current
  Surface(
    color = palette.surface,
    shape = RoundedCornerShape(14.dp),
    modifier =
      modifier
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(14.dp))
        .border(
          width = 1.dp,
          color = palette.accentHint.copy(alpha = 0.45f),
          shape = RoundedCornerShape(14.dp),
        )
        .clickable(onClick = onClick)
        .testTag("hint_balance_pill"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.AutoFixHigh,
        contentDescription = stringResource(R.string.cd_earn_hints),
        tint = palette.accentHint,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = "$hintBalance",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = palette.onSurface,
      )
      Surface(
        color = palette.accentHint.copy(alpha = 0.18f),
        shape = RoundedCornerShape(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = null,
          tint = palette.accentHint,
          modifier = Modifier.padding(2.dp).size(14.dp),
        )
      }
    }
  }
}

@Composable
fun EarnHintsDialog(
  prefs: UserPreferences,
  totalStars: Int,
  statusMessage: String?,
  onClaimDailyFree: () -> Unit,
  onPlaySprint: () -> Unit,
  onDismiss: () -> Unit,
) {
  val palette = LocalUnblockPalette.current
  val todayIso = CalendarUtils.todayIso()
  val dailyClaimedToday = prefs.lastDailyHintClaimDate == todayIso
  val starsIntoMilestone = totalStars % 10
  val nextMilestoneTarget = ((totalStars / 10) + 1) * 10

  Dialog(onDismissRequest = onDismiss) {
    Card(
      shape = RoundedCornerShape(24.dp),
      colors = CardDefaults.cardColors(containerColor = palette.surface),
      elevation = CardDefaults.cardElevation(defaultElevation = 14.dp),
      modifier =
        Modifier.fillMaxWidth()
          .border(1.dp, palette.accentHint.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
          .testTag("earn_hints_dialog"),
    ) {
      Column(
        modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Surface(
              color = palette.accentHint.copy(alpha = 0.18f),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.size(40.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.AutoFixHigh,
                  contentDescription = null,
                  tint = palette.accentHint,
                )
              }
            }
            Column {
              Text(
                text = "Hint Vault",
                style = MaterialTheme.typography.titleLarge,
                color = palette.onSurface,
              )
              Text(
                text = "${prefs.hintBalance} hints available",
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceMuted,
              )
            }
          }
        }

        if (statusMessage != null) {
          Surface(
            color = palette.accentSuccess.copy(alpha = 0.16f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = statusMessage,
              style = MaterialTheme.typography.labelLarge,
              color = palette.accentSuccess,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
        }

        // 1. Daily Free Hint Supply (+2/day)
        Surface(
          color = palette.surfaceVariant,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.CardGiftcard,
                contentDescription = null,
                tint = palette.primary,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Daily Free Supply",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = palette.onSurface,
                )
                Text(
                  text = "Claim +2 free hints every calendar day",
                  style = MaterialTheme.typography.bodySmall,
                  color = palette.onSurfaceMuted,
                )
              }
            }
            Button(
              onClick = onClaimDailyFree,
              enabled = !dailyClaimedToday,
              shape = RoundedCornerShape(12.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = palette.primary,
                  contentColor = palette.onPrimary,
                ),
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("claim_daily_hints_button"),
            ) {
              if (dailyClaimedToday) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Claimed Today")
              } else {
                Text("Claim +2 Hints")
              }
            }
          }
        }

        // 2. Unlimited Offline Bonus Sprint (+2 hints per solve)
        Surface(
          color = palette.surfaceVariant,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = palette.accentHint,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Bonus Sprint Challenge",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = palette.onSurface,
                )
                Text(
                  text = "Solve a quick 6×6 puzzle without hints to earn +2 hints (${prefs.hintSprintsCompleted} cleared)",
                  style = MaterialTheme.typography.bodySmall,
                  color = palette.onSurfaceMuted,
                )
              }
            }
            FilledTonalButton(
              onClick = onPlaySprint,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("play_hint_sprint_button"),
            ) {
              Text("Play Sprint (+2 Hints)")
            }
          }
        }

        // 3. Star Milestone Chest (+3 per 10 stars)
        Surface(
          color = palette.surfaceVariant,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Star,
                  contentDescription = null,
                  tint = palette.accentStar,
                )
                Text(
                  text = "Star Chest (+3 Hints)",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = palette.onSurface,
                )
              }
              Text(
                text = "$totalStars / $nextMilestoneTarget ★",
                style = MaterialTheme.typography.labelMedium,
                color = palette.accentStar,
              )
            }
            LinearProgressIndicator(
              progress = { starsIntoMilestone / 10f },
              color = palette.accentStar,
              trackColor = palette.background.copy(alpha = 0.6f),
              modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
            Text(
              text = "${10 - starsIntoMilestone} more stars for your next +3 hint chest.",
              style = MaterialTheme.typography.bodySmall,
              color = palette.onSurfaceMuted,
            )
          }
        }

        // 4. Stage & Par Mastery breakdown
        Surface(
          color = palette.background.copy(alpha = 0.55f),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.EmojiEvents,
              contentDescription = null,
              tint = palette.accentSuccess,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = "Stage clear +1 · 3★ Par mastery +1 · Daily puzzle +2",
              style = MaterialTheme.typography.bodySmall,
              color = palette.onSurfaceMuted,
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          TextButton(
            onClick = onDismiss,
            modifier = Modifier.heightIn(min = 48.dp).testTag("earn_hints_close_button"),
          ) {
            Text("Done")
          }
        }
      }
    }
  }
}
