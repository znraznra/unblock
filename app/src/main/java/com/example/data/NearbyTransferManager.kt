package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class TransferChannel {
  WIFI_LAN,
  BLUETOOTH,
}

sealed interface TransferUiState {
  data object Idle : TransferUiState

  data class Hosting(val message: String) : TransferUiState

  data class Scanning(val peers: List<DiscoveredPeer>) : TransferUiState

  data class Transferring(val message: String) : TransferUiState

  data class ReceivedBackup(val payload: BackupPayload) : TransferUiState

  data class Success(val message: String) : TransferUiState

  data class Error(val message: String) : TransferUiState
}

data class DiscoveredPeer(
  val id: String,
  val displayName: String,
  val channel: TransferChannel,
  val host: InetAddress? = null,
  val port: Int = 0,
  val bluetoothAddress: String? = null,
)

/**
 * Optional offline peer-to-peer progress transfer over Local Wi-Fi (NSD + TCP socket) or
 * Bluetooth Classic RFCOMM. Permissions are checked/requested ONLY when this sheet is explicitly
 * opened in Settings.
 */
class NearbyTransferManager(
  private val context: Context,
  private val scope: CoroutineScope,
) {
  companion object {
    private const val NSD_SERVICE_TYPE = "_unblockxfer._tcp."
    private const val NSD_SERVICE_NAME = "UnblockBackup"
    private val BT_SPP_UUID: UUID = UUID.fromString("8f9b7c40-5b2e-4f19-9a0b-7a2c1f63d901")
    private const val BT_SERVICE_NAME = "UnblockOfflineTransfer"
    private const val MAX_PAYLOAD_BYTES = 4 * 1024 * 1024
  }

  private val _state = MutableStateFlow<TransferUiState>(TransferUiState.Idle)
  val state: StateFlow<TransferUiState> = _state.asStateFlow()

  private var activeJob: Job? = null
  private var serverSocket: ServerSocket? = null
  private var btServerSocket: BluetoothServerSocket? = null
  private var nsdManager: NsdManager? = null
  private var registrationListener: NsdManager.RegistrationListener? = null
  private var discoveryListener: NsdManager.DiscoveryListener? = null
  private val discoveredPeers = LinkedHashMap<String, DiscoveredPeer>()

  fun requiredPermissionsFor(channel: TransferChannel): Array<String> =
    when (channel) {
      TransferChannel.WIFI_LAN ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
          emptyArray()
        }
      TransferChannel.BLUETOOTH ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_ADVERTISE,
          )
        } else {
          arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }

  fun hasPermissions(channel: TransferChannel): Boolean =
    requiredPermissionsFor(channel).all { perm ->
      ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

  fun startWifiReceiver() {
    stop()
    _state.value = TransferUiState.Hosting("Opening local Wi-Fi receiver...")
    activeJob =
      scope.launch(Dispatchers.IO) {
        try {
          val ss = ServerSocket(0)
          serverSocket = ss
          val localPort = ss.localPort
          registerNsdService(localPort)
          _state.value =
            TransferUiState.Hosting(
              "Waiting on local Wi-Fi (port $localPort). Ask sender to scan."
            )
          val client = ss.accept()
          _state.value = TransferUiState.Transferring("Receiving backup over Wi-Fi...")
          val json = readFramedPayload(client.getInputStream())
          client.close()
          val parsed = BackupManager.parseBackupJson(json).getOrThrow()
          _state.value = TransferUiState.ReceivedBackup(parsed)
        } catch (t: Throwable) {
          if (_state.value !is TransferUiState.ReceivedBackup && activeJob?.isCancelled != true) {
            _state.value =
              TransferUiState.Error(t.message ?: "Local Wi-Fi receive cancelled or failed.")
          }
        }
      }
  }

  fun startWifiScan() {
    stop()
    discoveredPeers.clear()
    _state.value = TransferUiState.Scanning(emptyList())
    try {
      val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
      if (mgr == null) {
        _state.value = TransferUiState.Error("Network Service Discovery unavailable on device.")
        return
      }
      nsdManager = mgr
      val listener =
        object : NsdManager.DiscoveryListener {
          override fun onDiscoveryStarted(regType: String) {}

          override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            if (serviceInfo.serviceName.startsWith(NSD_SERVICE_NAME)) {
              @Suppress("DEPRECATION")
              mgr.resolveService(
                serviceInfo,
                object : NsdManager.ResolveListener {
                  override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}

                  override fun onServiceResolved(resolved: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    val host = resolved.host ?: return
                    val peer =
                      DiscoveredPeer(
                        id = "wifi_${host.hostAddress}_${resolved.port}",
                        displayName = "${resolved.serviceName} (${host.hostAddress})",
                        channel = TransferChannel.WIFI_LAN,
                        host = host,
                        port = resolved.port,
                      )
                    synchronized(discoveredPeers) {
                      discoveredPeers[peer.id] = peer
                      _state.value = TransferUiState.Scanning(discoveredPeers.values.toList())
                    }
                  }
                },
              )
            }
          }

          override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            synchronized(discoveredPeers) {
              discoveredPeers.entries.removeAll { it.value.displayName.startsWith(serviceInfo.serviceName) }
              _state.value = TransferUiState.Scanning(discoveredPeers.values.toList())
            }
          }

          override fun onDiscoveryStopped(serviceType: String) {}

          override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            _state.value = TransferUiState.Error("Wi-Fi discovery failed (code $errorCode).")
          }

          override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
      discoveryListener = listener
      mgr.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    } catch (t: Throwable) {
      _state.value = TransferUiState.Error(t.message ?: "Unable to start Wi-Fi scan.")
    }
  }

  @SuppressLint("MissingPermission")
  fun startBluetoothReceiver() {
    stop()
    if (!hasPermissions(TransferChannel.BLUETOOTH)) {
      _state.value = TransferUiState.Error("Bluetooth permissions are required to receive.")
      return
    }
    val adapter = getBluetoothAdapter()
    if (adapter == null || !adapter.isEnabled) {
      _state.value = TransferUiState.Error("Bluetooth is disabled or unavailable on this device.")
      return
    }
    _state.value = TransferUiState.Hosting("Waiting for paired Bluetooth sender...")
    activeJob =
      scope.launch(Dispatchers.IO) {
        try {
          val server = adapter.listenUsingRfcommWithServiceRecord(BT_SERVICE_NAME, BT_SPP_UUID)
          btServerSocket = server
          val socket = server.accept()
          _state.value = TransferUiState.Transferring("Receiving backup over Bluetooth...")
          val json = readFramedPayload(socket.inputStream)
          socket.close()
          val parsed = BackupManager.parseBackupJson(json).getOrThrow()
          _state.value = TransferUiState.ReceivedBackup(parsed)
        } catch (t: Throwable) {
          if (_state.value !is TransferUiState.ReceivedBackup && activeJob?.isCancelled != true) {
            _state.value =
              TransferUiState.Error(t.message ?: "Bluetooth receive cancelled or failed.")
          }
        }
      }
  }

  @SuppressLint("MissingPermission")
  fun loadPairedBluetoothPeers() {
    stop()
    if (!hasPermissions(TransferChannel.BLUETOOTH)) {
      _state.value = TransferUiState.Error("Bluetooth permissions are required to list peers.")
      return
    }
    val adapter = getBluetoothAdapter()
    if (adapter == null || !adapter.isEnabled) {
      _state.value = TransferUiState.Error("Turn on Bluetooth to send to a paired device.")
      return
    }
    val bonded: Set<BluetoothDevice> =
      runCatching { adapter.bondedDevices }.getOrDefault(emptySet())
    val peers =
      bonded.map { dev ->
        DiscoveredPeer(
          id = "bt_${dev.address}",
          displayName = "${dev.name ?: "Bluetooth Device"} (${dev.address})",
          channel = TransferChannel.BLUETOOTH,
          bluetoothAddress = dev.address,
        )
      }
    _state.value = TransferUiState.Scanning(peers)
  }

  @SuppressLint("MissingPermission")
  fun sendBackupToPeer(peer: DiscoveredPeer, jsonBackup: String) {
    _state.value = TransferUiState.Transferring("Sending progress to ${peer.displayName}...")
    activeJob =
      scope.launch(Dispatchers.IO) {
        try {
          val payloadBytes = jsonBackup.toByteArray(Charsets.UTF_8)
          when (peer.channel) {
            TransferChannel.WIFI_LAN -> {
              val host = peer.host ?: error("Missing peer host address")
              Socket(host, peer.port).use { socket ->
                writeFramedPayload(socket.getOutputStream(), payloadBytes)
              }
            }
            TransferChannel.BLUETOOTH -> {
              if (!hasPermissions(TransferChannel.BLUETOOTH)) {
                error("Bluetooth permission missing.")
              }
              val adapter = getBluetoothAdapter() ?: error("Bluetooth unavailable")
              val device = adapter.getRemoteDevice(peer.bluetoothAddress)
              val socket: BluetoothSocket =
                device.createRfcommSocketToServiceRecord(BT_SPP_UUID)
              socket.use { bt ->
                bt.connect()
                writeFramedPayload(bt.outputStream, payloadBytes)
              }
            }
          }
          _state.value = TransferUiState.Success("Progress sent to ${peer.displayName}!")
        } catch (t: Throwable) {
          _state.value = TransferUiState.Error(t.message ?: "Failed to send backup.")
        }
      }
  }

  fun resetState() {
    stop()
    _state.value = TransferUiState.Idle
  }

  fun stop() {
    activeJob?.cancel()
    activeJob = null
    runCatching { serverSocket?.close() }
    serverSocket = null
    runCatching { btServerSocket?.close() }
    btServerSocket = null
    registrationListener?.let { listener ->
      runCatching { nsdManager?.unregisterService(listener) }
    }
    registrationListener = null
    discoveryListener?.let { listener ->
      runCatching { nsdManager?.stopServiceDiscovery(listener) }
    }
    discoveryListener = null
  }

  private fun registerNsdService(port: Int) {
    val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
    nsdManager = mgr
    val info =
      NsdServiceInfo().apply {
        serviceName = NSD_SERVICE_NAME
        serviceType = NSD_SERVICE_TYPE
        setPort(port)
      }
    val listener =
      object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo) {}

        override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}

        override fun onServiceUnregistered(arg0: NsdServiceInfo) {}

        override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
      }
    registrationListener = listener
    mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
  }

  private fun getBluetoothAdapter(): BluetoothAdapter? {
    val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    return manager?.adapter
  }

  private fun writeFramedPayload(output: java.io.OutputStream, payload: ByteArray) {
    val dos = DataOutputStream(output)
    dos.writeInt(payload.size)
    dos.write(payload)
    dos.flush()
  }

  private fun readFramedPayload(input: java.io.InputStream): String {
    val dis = DataInputStream(input)
    val len = dis.readInt()
    require(len in 1..MAX_PAYLOAD_BYTES) { "Invalid backup transfer size: $len bytes" }
    val buffer = ByteArray(len)
    dis.readFully(buffer)
    return buffer.toString(Charsets.UTF_8)
  }
}
