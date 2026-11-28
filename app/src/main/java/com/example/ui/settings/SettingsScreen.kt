package com.example.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.ui.theme.GameThemes
import com.example.ui.theme.LocalUnblockPalette
import com.example.ui.theme.UnblockPalette
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(
  viewModel: SettingsViewModel,
  modifier: Modifier = Modifier,
) {
  val palette = LocalUnblockPalette.current
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val pendingImport by viewModel.pendingImportBackup.collectAsStateWithLifecycle()
  val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
  val context = LocalContext.current

  var showNearbySheet by remember { mutableStateOf(false) }

  val openDocumentLauncher =
    rememberLauncherForActivityResult(contract = ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        viewModel.prepareImportFromUri(context, uri)
      }
    }

  LazyColumn(
    modifier = modifier.fillMaxSize().background(palette.background),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    item {
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(
          text = "Settings",
          style = MaterialTheme.typography.headlineMedium,
          color = palette.onBackground,
        )

        if (statusMessage != null) {
          Surface(
            color = palette.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = statusMessage!!,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurface,
                modifier = Modifier.weight(1f),
              )
              TextButton(onClick = viewModel::clearStatusMessage) { Text("OK") }
            }
          }
        }

        // Visual Themes Section
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = palette.surface),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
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
                Icon(Icons.Rounded.Palette, contentDescription = null, tint = palette.primary)
                Text(
                  text = "Visual Theme",
                  style = MaterialTheme.typography.titleMedium,
                  color = palette.onSurface,
                )
              }
              FilledTonalButton(
                onClick = viewModel::randomizeTheme,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(40.dp).testTag("randomize_theme_button"),
              ) {
                Icon(Icons.Rounded.Casino, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Randomize")
              }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              GameThemes.all.chunked(2).forEach { pair ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  pair.forEach { theme ->
                    ThemeOptionTile(
                      theme = theme,
                      selected = prefs.selectedThemeId == theme.id,
                      onClick = { viewModel.setTheme(theme.id) },
                      modifier = Modifier.weight(1f),
                    )
                  }
                }
              }
            }
          }
        }

        // Audio, Haptics, Timer & Accessibility Toggles
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = palette.surface),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = "Gameplay & Accessibility",
              style = MaterialTheme.typography.titleMedium,
              color = palette.onSurface,
            )
            PreferenceSwitchRow(
              title = "Procedural Sound Effects",
              subtitle = "Ultra-light (<40 KB) tactile PCM audio",
              checked = prefs.soundEnabled,
              onCheckedChange = viewModel::setSoundEnabled,
              testTag = "toggle_sound",
            )
            PreferenceSwitchRow(
              title = "Tactile Haptics",
              subtitle = "Grid-cell ticks, pickup, and blocked bumps",
              checked = prefs.hapticsEnabled,
              onCheckedChange = viewModel::setHapticsEnabled,
              testTag = "toggle_haptics",
            )
            PreferenceSwitchRow(
              title = "Solve Timer",
              subtitle = "Subtle tabular timer paused automatically off-board",
              checked = prefs.timerEnabled,
              onCheckedChange = viewModel::setTimerEnabled,
              testTag = "toggle_timer",
            )
            PreferenceSwitchRow(
              title = "Colorblind Block Patterns",
              subtitle = "Directional target chevrons & H/V grain lines",
              checked = prefs.colorblindPatternsEnabled,
              onCheckedChange = viewModel::setColorblindPatternsEnabled,
              testTag = "toggle_colorblind",
            )
          }
        }

        // Three Offline Progress Transfer Paths
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = palette.surface),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = "Offline Progress Transfer",
              style = MaterialTheme.typography.titleMedium,
              color = palette.onSurface,
            )

            // Path 1: Android OS Auto Backup
            Surface(
              color = palette.surfaceVariant,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Icon(Icons.Rounded.Backup, contentDescription = null, tint = palette.accentSuccess)
                Column {
                  Text(
                    text = "1. Android OS Auto Backup (Active)",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onSurface,
                  )
                  Text(
                    text =
                      "Room database and DataStore preferences are automatically included in Android device backup & cable transfer.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceMuted,
                  )
                }
              }
            }

            // Path 2: JSON Backup & Import (Zero Permissions)
            Text(
              text = "2. JSON Backup & Import (Zero Permissions)",
              style = MaterialTheme.typography.labelLarge,
              color = palette.onSurface,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Button(
                onClick = { viewModel.exportBackupViaShareSheet(context) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("backup_export_button"),
              ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Backup")
              }
              OutlinedButton(
                onClick = {
                  openDocumentLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("backup_import_button"),
              ) {
                Icon(
                  Icons.Rounded.FileOpen,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Import Backup")
              }
            }

            // Path 3: Direct Bluetooth / Local Wi-Fi Transfer
            Text(
              text = "3. Direct Peer-to-Peer Transfer",
              style = MaterialTheme.typography.labelLarge,
              color = palette.onSurface,
            )
            FilledTonalButton(
              onClick = { showNearbySheet = true },
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_nearby_transfer_button"),
            ) {
              Icon(
                Icons.Rounded.Bluetooth,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text("Direct Bluetooth / Local Wi-Fi")
            }
          }
        }

        // About Card (znraznra / unblock / Unblock! + GitHub Releases disclaimer)
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = palette.surface),
          modifier = Modifier.fillMaxWidth().testTag("about_card"),
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Rounded.Info, contentDescription = null, tint = palette.accentHint)
              Text(
                text = "About ${BuildConfig.APP_DISPLAY_NAME}",
                style = MaterialTheme.typography.titleMedium,
                color = palette.onSurface,
              )
            }
            Text(
              text =
                "${BuildConfig.APP_DISPLAY_NAME} (${BuildConfig.PROJECT_SLUG}) v${BuildConfig.VERSION_NAME} · Developer: ${BuildConfig.DEVELOPER_NAME}",
              style = MaterialTheme.typography.bodyMedium,
              color = palette.onSurface,
            )
            Text(
              text =
                "100% offline, zero ads, zero analytics, zero accounts, and zero permissions required to play. Engineered for ultra-low memory devices.",
              style = MaterialTheme.typography.bodyMedium,
              color = palette.onSurfaceMuted,
            )
            Text(
              text =
                "Official Downloads: GitHub Releases (${BuildConfig.GITHUB_REPO_URL}) is the sole official place to download ${BuildConfig.APP_DISPLAY_NAME}.",
              style = MaterialTheme.typography.bodyMedium,
              color = palette.onSurfaceMuted,
            )
            TextButton(
              onClick = {
                runCatching {
                  context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("${BuildConfig.GITHUB_REPO_URL}/releases"))
                  )
                }
              },
              modifier = Modifier.padding(0.dp),
            ) {
              Text("Open GitHub Releases")
            }
          }
        }
      }
    }
  }

  if (showNearbySheet) {
    NearbyTransferSheet(
      transferManager = viewModel.nearbyTransferManager,
      onProvideBackupJson = viewModel::buildBackupJsonForNearby,
      onReceivedBackup = { payload ->
        showNearbySheet = false
        viewModel.stageNearbyBackup(payload)
      },
      onDismiss = { showNearbySheet = false },
    )
  }

  pendingImport?.let { payload ->
    val s = payload.summary
    val dateLabel =
      if (s.exportedAtMs > 0L) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
          .format(Date(s.exportedAtMs))
      } else {
        "Unknown date"
      }
    AlertDialog(
      onDismissRequest = viewModel::dismissPendingImport,
      title = { Text("Confirm Backup Restore") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("This will replace all local progress with the selected backup:")
          Text("• Exported: $dateLabel")
          Text("• Levels Completed: ${s.completedLevelsCount}")
          Text("• Total Stars: ${s.totalStars}")
          Text("• Daily Challenges Solved: ${s.dailyCompletedCount}")
          Text("• Best Daily Streak: ${s.bestDailyStreak} days")
        }
      },
      confirmButton = {
        Button(
          onClick = viewModel::confirmImportBackup,
          modifier = Modifier.testTag("confirm_import_button"),
        ) {
          Text("Replace Progress")
        }
      },
      dismissButton = {
        TextButton(onClick = viewModel::dismissPendingImport) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun ThemeOptionTile(
  theme: UnblockPalette,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val activePalette = LocalUnblockPalette.current
  Surface(
    color = theme.background,
    shape = RoundedCornerShape(14.dp),
    modifier =
      modifier
        .height(64.dp)
        .clip(RoundedCornerShape(14.dp))
        .border(
          width = if (selected) 2.5.dp else 1.dp,
          color = if (selected) activePalette.primary else activePalette.blockerBorder.copy(alpha = 0.4f),
          shape = RoundedCornerShape(14.dp),
        )
        .clickable(onClick = onClick)
        .testTag("theme_option_${theme.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = theme.name,
          style = MaterialTheme.typography.labelLarge,
          color = theme.onBackground,
          maxLines = 1,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Box(Modifier.size(10.dp).clip(CircleShape).background(theme.targetBlock))
          Box(Modifier.size(10.dp).clip(CircleShape).background(theme.blockerHorizontal))
          Box(Modifier.size(10.dp).clip(CircleShape).background(theme.boardTray))
        }
      }
      if (selected) {
        Icon(
          imageVector = Icons.Rounded.CheckCircle,
          contentDescription = null,
          tint = activePalette.primary,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@Composable
private fun PreferenceSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  val palette = LocalUnblockPalette.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(text = title, style = MaterialTheme.typography.bodyLarge, color = palette.onSurface)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = palette.onSurfaceMuted,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}
