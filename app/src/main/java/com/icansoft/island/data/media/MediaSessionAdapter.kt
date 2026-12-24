package com.icansoft.island.data.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.icansoft.island.core.model.MediaView
import com.icansoft.island.feature.notification.IslandNotificationListenerService

/**
 * Akses MediaSession memakai hak akses Notification Listener (tanpa
 * MEDIA_CONTENT_CONTROL). Memilih satu sesi terbaik dan meneruskan snapshot
 * ke StateStore lewat callback [onMedia].
 */
class MediaSessionAdapter(
    private val context: Context,
    private val onMedia: (MediaView?, Long) -> Unit
) {
    private val manager: MediaSessionManager? by lazy {
        runCatching { context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager }.getOrNull()
    }
    private val listenerComponent = ComponentName(context, IslandNotificationListenerService::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var controller: MediaController? = null

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publish()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publish()
        }

        override fun onSessionDestroyed() {
            refresh()
        }
    }

    @Synchronized
    fun refresh() {
        val sessions = try {
            manager?.getActiveSessions(listenerComponent) ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        } catch (e: Exception) {
            emptyList()
        }

        val selected = sessions
            .asSequence()
            .filter { it.packageName != context.packageName }
            .filter { it.metadata != null || it.playbackState != null }
            .map { it to rank(it) }
            .minByOrNull { it.second }
            ?.first

        if (selected?.sessionToken != controller?.sessionToken) {
            runCatching { controller?.unregisterCallback(callback) }
            controller = selected
            runCatching { selected?.registerCallback(callback, mainHandler) }
        }
        publish()
    }

    @Synchronized
    fun clear() {
        runCatching { controller?.unregisterCallback(callback) }
        controller = null
        onMedia(null, SystemClock.elapsedRealtime())
    }

    fun playPause() {
        val c = controller ?: return
        runCatching {
            if (c.playbackState?.state == PlaybackState.STATE_PLAYING) {
                c.transportControls.pause()
            } else {
                c.transportControls.play()
            }
        }
    }

    fun play() {
        runCatching { controller?.transportControls?.play() }
    }

    fun pause() {
        runCatching { controller?.transportControls?.pause() }
    }

    fun next() {
        runCatching { controller?.transportControls?.skipToNext() }
    }

    fun previous() {
        runCatching { controller?.transportControls?.skipToPrevious() }
    }

    private fun publish() {
        val c = controller
        val view = c?.let { safeView(it) }
        if (c == null) {
            onMedia(null, SystemClock.elapsedRealtime())
        } else if (view != null) {
            onMedia(view, SystemClock.elapsedRealtime())
        }
    }

    private fun rank(controller: MediaController): Int {
        return when (controller.playbackState?.state) {
            PlaybackState.STATE_PLAYING -> 0
            PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING -> 1
            PlaybackState.STATE_PAUSED -> 2
            else -> 3
        }
    }

    private fun safeView(controller: MediaController): MediaView? {
        return runCatching {
            val metadata = controller.metadata
            val state = controller.playbackState
            val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
            val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
                .ifBlank { metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty() }
            val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
            if (title.isBlank() && metadata == null) return null

            val artwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            val appLabel = runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(controller.packageName, 0)).toString()
            }.getOrDefault(controller.packageName)

            val playbackState = state?.state ?: PlaybackState.STATE_NONE
            val isPlaying = playbackState == PlaybackState.STATE_PLAYING
            val speed = if (isPlaying) (state?.playbackSpeed ?: 1f).takeIf { it > 0f } ?: 1f else 0f

            MediaView(
                packageName = controller.packageName,
                appLabel = appLabel,
                title = title.ifBlank { appLabel },
                artist = artist,
                album = album,
                artwork = artwork?.let { downscale(it, 160) },
                isPlaying = isPlaying,
                playbackState = playbackState,
                positionMs = state?.position?.coerceAtLeast(0L) ?: 0L,
                durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L,
                speed = speed,
                lastPositionUpdateElapsedMs = state?.lastPositionUpdateTime ?: 0L
            )
        }.getOrNull()
    }

    private fun downscale(bitmap: Bitmap, maxSize: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxSize && h <= maxSize) return bitmap
        val scale = maxSize.toFloat() / maxOf(w, h).coerceAtLeast(1)
        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        return runCatching { Bitmap.createScaledBitmap(bitmap, nw, nh, true) }.getOrDefault(bitmap)
    }
}
