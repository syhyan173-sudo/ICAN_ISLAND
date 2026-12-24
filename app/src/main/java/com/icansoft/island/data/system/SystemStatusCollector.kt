package com.icansoft.island.data.system

import android.Manifest
import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.Surface
import androidx.core.content.ContextCompat
import com.icansoft.island.core.model.SystemEventKind
import com.icansoft.island.core.model.SystemEventView
import com.icansoft.island.core.model.SystemStatus
import com.icansoft.island.state.IslandEvent
import com.icansoft.island.state.IslandStateStore

/**
 * Mengumpulkan status perangkat (baterai, jaringan, Bluetooth, audio, panggilan,
 * rotasi) dan event transien. Semua event-driven — tanpa polling dan tanpa sensor.
 */
class SystemStatusCollector(
    private val context: Context,
    private val store: IslandStateStore
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
    private val displayManager = context.getSystemService(DisplayManager::class.java)
    private val powerManager = context.getSystemService(PowerManager::class.java)

    private var status = SystemStatus()
    private var registered = false
    private var eventCounter = 0L

    private var batteryPlugged: Boolean? = null
    private var lastNetwork: String? = null
    private var headphonesConnected: Boolean = false
    private var inCall: Boolean = false
    private var bluetoothOn: Boolean = false
    private var lastRotation: Int? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            intent ?: return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val percent = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val previous = batteryPlugged
            batteryPlugged = plugged
            updateStatus(status.copy(batteryPercent = percent, charging = plugged))
            if (previous != null && previous != plugged) {
                if (plugged) {
                    emit(SystemEventKind.CHARGING, "Mengisi daya", if (percent >= 0) "$percent%" else "")
                } else {
                    emit(SystemEventKind.INFO, "Daya dicabut", if (percent >= 0) "$percent%" else "")
                }
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshNetwork(emitEvent = true)
        }

        override fun onLost(network: Network) {
            refreshNetwork(emitEvent = true)
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            refreshNetwork(emitEvent = true)
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val hasHeadphone = addedDevices.any { it.type in HEADPHONE_TYPES }
            if (hasHeadphone && !headphonesConnected) {
                headphonesConnected = true
                updateStatus(status.copy(headphonesConnected = true))
                emit(SystemEventKind.HEADPHONE_CONNECTED, "Headphone terhubung")
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val removedHeadphone = removedDevices.any { it.type in HEADPHONE_TYPES }
            if (removedHeadphone && headphonesConnected) {
                val remaining = runCatching {
                    audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in HEADPHONE_TYPES }
                }.getOrDefault(false)
                if (!remaining) {
                    headphonesConnected = false
                    updateStatus(status.copy(headphonesConnected = false))
                    emit(SystemEventKind.HEADPHONE_DISCONNECTED, "Headphone terputus")
                }
            }
        }
    }

    private val modeChangedListener = AudioManager.OnModeChangedListener { mode ->
        val call = mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_RINGTONE
        if (call != inCall) {
            inCall = call
            updateStatus(status.copy(inCall = call))
            if (call) emit(SystemEventKind.CALL_ACTIVE, "Panggilan aktif")
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit

        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY) return
            val rotation = runCatching {
                displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
            }.getOrNull() ?: return
            if (rotation == lastRotation) return
            lastRotation = rotation
            val label = when (rotation) {
                Surface.ROTATION_0 -> "Potret"
                Surface.ROTATION_90 -> "Lanskap kiri"
                Surface.ROTATION_180 -> "Potret terbalik"
                Surface.ROTATION_270 -> "Lanskap kanan"
                else -> "Tidak diketahui"
            }
            updateStatus(status.copy(rotation = label))
            emit(SystemEventKind.ROTATION, "Rotasi layar", label)
        }
    }

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            intent ?: return
            if (intent.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            val on = state == BluetoothAdapter.STATE_ON
            if (on == bluetoothOn) return
            bluetoothOn = on
            val deviceName = if (on) resolveBluetoothName() else null
            updateStatus(status.copy(bluetoothOn = on, bluetoothName = deviceName))
            emit(
                SystemEventKind.INFO,
                if (on) "Bluetooth aktif" else "Bluetooth nonaktif",
                deviceName.orEmpty()
            )
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> store.dispatch(IslandEvent.ScreenInteractiveChanged(true))
                Intent.ACTION_SCREEN_OFF -> store.dispatch(IslandEvent.ScreenInteractiveChanged(false))
            }
        }
    }

    fun start() {
        if (registered) return
        registered = true

        runCatching {
            batteryReceiver.also { receiver ->
                val sticky = ContextCompat.registerReceiver(
                    context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_EXPORTED
                )
                sticky?.let { intent -> receiver.onReceive(context, intent) }
            }
        }.onFailure { Log.w(TAG, "Registrasi baterai gagal: ${it.javaClass.simpleName}") }
        runCatching {
            connectivityManager.registerDefaultNetworkCallback(networkCallback, mainHandler)
        }
        runCatching {
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
        }.onFailure { Log.w(TAG, "Registrasi audio gagal: ${it.javaClass.simpleName}") }

        headphonesConnected = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in HEADPHONE_TYPES }
        }.getOrDefault(false)
        val currentMode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        inCall = currentMode == AudioManager.MODE_IN_CALL ||
            currentMode == AudioManager.MODE_IN_COMMUNICATION ||
            currentMode == AudioManager.MODE_RINGTONE
        updateStatus(status.copy(headphonesConnected = headphonesConnected, inCall = inCall))

        runCatching {
            audioManager.addOnModeChangedListener(context.mainExecutor, modeChangedListener)
        }
        runCatching {
            displayManager.registerDisplayListener(displayListener, mainHandler)
            val rotation = displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
            lastRotation = rotation
            val label = when (rotation) {
                Surface.ROTATION_0 -> "Potret"
                Surface.ROTATION_90 -> "Lanskap kiri"
                Surface.ROTATION_180 -> "Potret terbalik"
                Surface.ROTATION_270 -> "Lanskap kanan"
                else -> "Tidak diketahui"
            }
            updateStatus(status.copy(rotation = label))
        }
        runCatching {
            ContextCompat.registerReceiver(
                context, bluetoothReceiver,
                IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED
            )
        }.onFailure { Log.w(TAG, "Registrasi bluetooth gagal: ${it.javaClass.simpleName}") }
        runCatching {
            ContextCompat.registerReceiver(
                context, screenReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                },
                ContextCompat.RECEIVER_EXPORTED
            )
        }.onFailure { Log.w(TAG, "Registrasi layar gagal: ${it.javaClass.simpleName}") }

        val network = describeNetwork()
        lastNetwork = network
        updateStatus(status.copy(network = network))
        store.dispatch(IslandEvent.ScreenInteractiveChanged(powerManager.isInteractive))
    }

    fun stop() {
        if (!registered) return
        registered = false
        runCatching { context.unregisterReceiver(batteryReceiver) }
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
        runCatching { audioManager.removeOnModeChangedListener(modeChangedListener) }
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
        runCatching { context.unregisterReceiver(bluetoothReceiver) }
        runCatching { context.unregisterReceiver(screenReceiver) }
    }

    /** Dipanggil NLS saat notifikasi menyertakan progress unduhan. */
    fun emitDownload(appLabel: String, percent: Int) {
        emit(
            SystemEventKind.DOWNLOAD,
            "Mengunduh $appLabel",
            "$percent%",
            progressPercent = percent.coerceIn(0, 100)
        )
    }

    private fun refreshNetwork(emitEvent: Boolean) {
        val name = describeNetwork()
        val changed = lastNetwork != null && lastNetwork != name
        lastNetwork = name
        updateStatus(status.copy(network = name))
        if (changed && emitEvent) {
            emit(SystemEventKind.NETWORK_CHANGED, "Jaringan berubah", name)
        }
    }

    private fun describeNetwork(): String {
        return runCatching {
            val active = connectivityManager.activeNetwork
            val caps = connectivityManager.getNetworkCapabilities(active)
            when {
                caps == null -> "Tidak ada koneksi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Seluler"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> "Terhubung"
                else -> "Tidak ada koneksi"
            }
        }.getOrDefault("Tidak diketahui")
    }

    private fun resolveBluetoothName(): String? {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        return runCatching {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = manager?.adapter ?: return null
            adapter.bondedDevices?.firstOrNull()?.name
        }.getOrNull()
    }

    private fun updateStatus(next: SystemStatus) {
        status = next
        store.dispatch(IslandEvent.SystemStatusChanged(next))
    }

    private fun emit(kind: SystemEventKind, title: String, detail: String = "", progressPercent: Int? = null) {
        val event = SystemEventView(
            id = ++eventCounter,
            kind = kind,
            title = title,
            detail = detail,
            progressPercent = progressPercent
        )
        store.dispatchAt(IslandEvent.SystemEventRaised(event, SystemClock.elapsedRealtime()), SystemClock.elapsedRealtime())
    }

    companion object {
        private const val TAG = "SystemStatus"

        private val HEADPHONE_TYPES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET
        )
    }
}
