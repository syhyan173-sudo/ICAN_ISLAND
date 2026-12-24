package com.icansoft.island.data.volume

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import com.icansoft.island.core.model.VolumeChannel
import com.icansoft.island.core.model.VolumeView
import kotlin.math.roundToInt

/**
 * Mengontrol volume semua stream (media, panggilan, dering, notifikasi, alarm,
 * sistem) dan memantau perubahan media lewat ContentObserver untuk kartu island.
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
            val percent = percentOf(index, min, max)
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

    /** Semua kanal volume untuk layar pengaturan volume pengganti tombol fisik. */
    fun channels(): List<VolumeChannel> = CHANNELS.map { (stream, label) ->
        runCatching {
            val min = audioManager.getStreamMinVolume(stream)
            val max = audioManager.getStreamMaxVolume(stream)
            val index = audioManager.getStreamVolume(stream)
            VolumeChannel(
                stream = stream,
                label = label,
                percent = percentOf(index, min, max),
                muted = runCatching { audioManager.isStreamMute(stream) }.getOrDefault(false),
                fixed = runCatching { audioManager.isVolumeFixed }.getOrDefault(false)
            )
        }.getOrElse { VolumeChannel(stream, label, 0, false, true) }
    }

    fun raise() = adjust(AudioManager.ADJUST_RAISE)

    fun lower() = adjust(AudioManager.ADJUST_LOWER)

    fun toggleMute() = toggleStreamMute(AudioManager.STREAM_MUSIC)

    fun setPercent(percent: Int) = setStreamPercent(AudioManager.STREAM_MUSIC, percent)

    /** Mengembalikan false bila sistem menolak (mis. Dering/Notifikasi saat DND tanpa akses). */
    fun setStreamPercent(stream: Int, percent: Int): Boolean {
        val ok = runCatching {
            if (audioManager.isVolumeFixed) return@runCatching
            val min = audioManager.getStreamMinVolume(stream)
            val max = audioManager.getStreamMaxVolume(stream)
            val target = min + ((percent.coerceIn(0, 100) / 100f) * (max - min)).roundToInt()
            audioManager.setStreamVolume(stream, target.coerceIn(min, max), 0)
        }.isSuccess
        if (stream == AudioManager.STREAM_MUSIC) publishIfChanged(force = true)
        return ok
    }

    fun toggleStreamMute(stream: Int): Boolean {
        val ok = runCatching {
            val muted = audioManager.isStreamMute(stream)
            audioManager.adjustStreamVolume(
                stream,
                if (muted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE,
                0
            )
        }.isSuccess
        if (stream == AudioManager.STREAM_MUSIC) publishIfChanged(force = true)
        return ok
    }

    fun adjustStream(stream: Int, raise: Boolean): Boolean {
        val ok = runCatching {
            audioManager.adjustStreamVolume(
                stream,
                if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                0
            )
        }.isSuccess
        if (stream == AudioManager.STREAM_MUSIC) publishIfChanged(force = true)
        return ok
    }

    private fun adjust(direction: Int) {
        runCatching {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        }
        publishIfChanged(force = true)
    }

    private fun percentOf(index: Int, min: Int, max: Int): Int =
        if (max > min) (((index - min) * 100f) / (max - min)).roundToInt().coerceIn(0, 100) else 0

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

    companion object {
        private val CHANNELS = listOf(
            AudioManager.STREAM_MUSIC to "Media",
            AudioManager.STREAM_VOICE_CALL to "Panggilan",
            AudioManager.STREAM_RING to "Dering",
            AudioManager.STREAM_NOTIFICATION to "Notifikasi",
            AudioManager.STREAM_ALARM to "Alarm",
            AudioManager.STREAM_SYSTEM to "Sistem"
        )
    }
}
