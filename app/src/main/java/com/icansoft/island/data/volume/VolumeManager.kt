package com.icansoft.island.data.volume

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import com.icansoft.island.core.model.VolumeView
import kotlin.math.roundToInt

/**
 * Mengontrol volume STREAM_MUSIC dan memantau perubahan lewat ContentObserver.
 * Deteksi tombol volume fisik bersifat best-effort (lihat blueprint 08 §E).
 */
class VolumeManager(
    private val context: Context,
    private val onVolume: (VolumeView?, Long) -> Unit
) {
    private val audioManager: AudioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var observer: ContentObserver? = null
    private var lastPublished: VolumeView? = null

    private val volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            publishIfChanged(force = true)
        }
    }

    fun register() {
        if (observer != null) return
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor("volume_music"),
                false,
                volumeObserver
            )
        }
        observer = volumeObserver
        publish()
    }

    fun unregister() {
        runCatching { context.contentResolver.unregisterContentObserver(volumeObserver) }
        observer = null
    }

    /** Dipanggil ticker saat mode Volume tampil: fallback bila observer tidak terpicu. */
    fun pollIfVisible(volumeModeVisible: Boolean) {
        if (volumeModeVisible) publishIfChanged(force = false)
    }

    fun current(): VolumeView {
        return runCatching {
            val min = audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val index = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val percent = if (max > min) {
                ((index - min) * 100f / (max - min)).roundToInt().coerceIn(0, 100)
            } else {
                0
            }
            val muted = runCatching { audioManager.isStreamMute(AudioManager.STREAM_MUSIC) }.getOrDefault(false)
            VolumeView(
                index = index,
                min = min,
                max = max,
                percent = percent,
                isMuted = muted,
                isFixed = runCatching { audioManager.isVolumeFixed }.getOrDefault(false)
            )
        }.getOrDefault(VolumeView(0, 0, 0, 0, false, true))
    }

    fun raise() {
        adjust(AudioManager.ADJUST_RAISE)
    }

    fun lower() {
        adjust(AudioManager.ADJUST_LOWER)
    }

    fun toggleMute() {
        runCatching {
            val muted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC)
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (muted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE,
                0
            )
        }
        publishIfChanged(force = true)
    }

    fun setPercent(percent: Int) {
        runCatching {
            val min = audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (audioManager.isVolumeFixed) return
            val target = min + ((percent.coerceIn(0, 100) / 100f) * (max - min)).roundToInt()
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target.coerceIn(min, max), 0)
        }
        publishIfChanged(force = true)
    }

    private fun adjust(direction: Int) {
        runCatching {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        }
        publishIfChanged(force = true)
    }

    private fun publish() {
        val view = current()
        lastPublished = view
        onVolume(view, SystemClock.elapsedRealtime())
    }

    private fun publishIfChanged(force: Boolean) {
        val view = current()
        if (force || view != lastPublished) {
            lastPublished = view
            onVolume(view, SystemClock.elapsedRealtime())
        }
    }
}
