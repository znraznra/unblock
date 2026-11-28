package com.example.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BackupPayload
import com.example.data.NearbyTransferManager
import com.example.data.TransferChannel
import com.example.data.TransferUiState
import com.example.ui.theme.LocalUnblockPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyTransferSheet(
  transferManager: NearbyTransferManager,
  onProvideBackupJson: ((String) -> Unit) -> Unit,
  onReceivedBackup: (BackupPayload) -> Unit,
  onDismiss: () -> Unit,
) {
  val palette = LocalUnblockPalette.current
  val state by transferManager.state.collectAsStateWithLifecycle()
  var selectedChannel by remember { mutableStateOf(TransferChannel.WIFI_LAN) }
  var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

  val permissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
      val allGranted = results.values.all { it }
      if (allGranted) {
        pendingAction?.invoke()
      }
      pendingAction = null
    }

  LaunchedEffect(state) {
    val cur = state
    if (cur is TransferUiState.ReceivedBackup) {
      onReceivedBackup(cur.payload)
    }
  }

  DisposableEffect(Unit) {
    onDispose { transferManager.stop() }
  }

  fun runWithChannelPermissions(action: () -> Unit) {
    val perms = transferManager.requiredPermissionsFor(selectedChannel)
    if (perms.isEmpty() || transferManager.hasPermissions(selectedChannel)) {
      action()
    } else {
      pendingAction = action
      permissionLauncher.launch(perms)
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = palette.surface,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = "Direct Nearby Transfer",
        style = MaterialTheme.typography.titleLarge,
        color = palette.onSurface,
      )
      Text(
        text =
          "Transfer offline progress directly between two devices on the same Wi-Fi network or via paired Bluetooth. Nearby permissions are requested only here.",
        style = MaterialTheme.typography.bodyMedium,
        color = palette.onSurfaceMuted,
      )

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilterChip(
          selected = selectedChannel == TransferChannel.WIFI_LAN,
          onClick = {
            selectedChannel = TransferChannel.WIFI_LAN
            transferManager.resetState()
          },
          leadingIcon = {
            Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
          },
          label = { Text("Local Wi-Fi") },
          modifier = Modifier.testTag("transfer_channel_wifi"),
        )
        FilterChip(
          selected = selectedChannel == TransferChannel.BLUETOOTH,
          onClick = {
            selectedChannel = TransferChannel.BLUETOOTH
            transferManager.resetState()
          },
          leadingIcon = {
            Icon(
              Icons.Rounded.Bluetooth,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
          },
          label = { Text("Bluetooth") },
          modifier = Modifier.testTag("transfer_channel_bt"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = {
            runWithChannelPermissions {
              if (selectedChannel == TransferChannel.WIFI_LAN) {
                transferManager.startWifiReceiver()
              } else {
                transferManager.startBluetoothReceiver()
              }
            }
          },
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).height(48.dp).testTag("transfer_receive_button"),
        ) {
          Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Receive")
        }

        FilledTonalButton(
          onClick = {
            runWithChannelPermissions {
              if (selectedChannel == TransferChannel.WIFI_LAN) {
                transferManager.startWifiScan()
              } else {
                transferManager.loadPairedBluetoothPeers()
              }
            }
          },
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).height(48.dp).testTag("transfer_send_button"),
        ) {
          Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Find Receiver")
        }
      }

      when (val cur = state) {
        TransferUiState.Idle -> Unit
        is TransferUiState.Hosting -> {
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
              CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
              Text(cur.message, style = MaterialTheme.typography.bodyMedium, color = palette.onSurface)
            }
          }
        }
        is TransferUiState.Scanning -> {
          if (cur.peers.isEmpty()) {
            Text(
              text =
                if (selectedChannel == TransferChannel.WIFI_LAN) {
                  "Scanning local Wi-Fi for a waiting receiver..."
                } else {
                  "No paired Bluetooth devices found. Pair devices in Android Settings first."
                },
              style = MaterialTheme.typography.bodyMedium,
              color = palette.onSurfaceMuted,
            )
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              cur.peers.forEach { peer ->
                OutlinedButton(
                  onClick = {
                    onProvideBackupJson { json ->
                      transferManager.sendBackupToPeer(peer, json)
                    }
                  },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                  Text("Send to ${peer.displayName}", maxLines = 1)
                }
              }
            }
          }
        }
        is TransferUiState.Transferring -> {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(cur.message, style = MaterialTheme.typography.bodyMedium, color = palette.onSurface)
          }
        }
        is TransferUiState.ReceivedBackup -> {
          Text(
            text = "Backup received! Review confirmation dialog to apply.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.accentSuccess,
          )
        }
        is TransferUiState.Success -> {
          Text(
            text = cur.message,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.accentSuccess,
          )
        }
        is TransferUiState.Error -> {
          Text(
            text = cur.message,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.primary,
          )
        }
      }
    }
  }
}
