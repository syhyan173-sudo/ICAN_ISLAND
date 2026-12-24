package com.icansoft.island.feature.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.icansoft.island.core.model.IslandAlignment
import com.icansoft.island.core.model.IslandMode
import com.icansoft.island.core.model.IslandUiState
import com.icansoft.island.di.AppGraph
import com.icansoft.island.state.IslandEvent
import com.icansoft.island.ui.overlay.IslandOverlayHost
import com.icansoft.island.ui.theme.IcanIslandTheme
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/**
 * Satu-satunya pemilik window overlay. Visibilitas mengikuti state.overlayVisible;
 * saat mode Quick Reply window menjadi focusable agar IME bisa muncul.
 * Posisi default mengikuti setting alignment; setelah digeser, posisi absolut
 * disimpan di setting (dp) dan boleh nyempil di tepi layar.
 */
class OverlayWindowController(
    private val context: Context,
    private val graph: AppGraph,
    private val actions: OverlayActions
) {
    /**
     * ComposeView yang ditambahkan lewat WindowManager dari Service tidak punya owner
     * dari Activity/Fragment. Compose mewajibkan LifecycleOwner + SavedStateRegistryOwner
     * saat view ter-attach; tanpa itu frame pertama melempar IllegalStateException dan
     * proses mati. ViewModelStoreOwner disediakan untuk kelengkapan.
     */
    private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)
        private val store = ViewModelStore()

        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry
        override val viewModelStore: ViewModelStore get() = store

        fun attach() {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            registry.currentState = Lifecycle.State.CREATED
        }

        fun resume() {
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            if (registry.currentState != Lifecycle.State.DESTROYED) {
                registry.currentState = Lifecycle.State.DESTROYED
            }
            store.clear()
        }
    }

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private val statusBarHeight: Int = runCatching {
        val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        if (resId > 0) context.resources.getDimensionPixelSize(resId) else (24 * density).toInt()
    }.getOrDefault((24 * density).toInt())

    private var composeView: ComposeView? = null
    private var owner: OverlayOwner? = null
    private var added = false
    private var focusable = false
    private var lastAlignment: IslandAlignment? = null
    private var lastOffsetX: Int? = null
    private var lastOffsetY: Int? = null

    /** Posisi absolut window (px) saat mode bebas/geser; null = posisi default dari alignment. */
    private var absX: Int? = null
    private var absY: Int? = null

    suspend fun collect(stateFlow: StateFlow<IslandUiState>) {
        stateFlow.collect { state -> apply(state) }
    }

    fun destroy() {
        removeWindow()
    }

    private fun apply(state: IslandUiState) {
        if (!state.overlayVisible) {
            removeWindow()
            return
        }
        val needFocus = state.mode == IslandMode.QUICK_REPLY
        if (!added) {
            addWindow(state, needFocus)
            return
        }
        val offsetChanged = state.settings.offsetXDp != lastOffsetX || state.settings.offsetYDp != lastOffsetY
        if (needFocus != focusable || state.settings.alignment != lastAlignment || offsetChanged) {
            // Hanya offset tersimpan yang menimpa posisi; perubahan fokus/alignment
            // tidak boleh mereset posisi hasil geser yang belum selesai disimpan.
            if (offsetChanged) syncFromSettings(state)
            val params = buildParams(state.settings.alignment, needFocus)
            composeView?.let { view ->
                runCatching { windowManager.updateViewLayout(view, params) }
                    .onFailure { Log.w(TAG, "updateViewLayout gagal: ${it.javaClass.simpleName}") }
            }
            if (focusable && !needFocus) hideIme()
            focusable = needFocus
            lastAlignment = state.settings.alignment
            lastOffsetX = state.settings.offsetXDp
            lastOffsetY = state.settings.offsetYDp
        }
    }

    private fun syncFromSettings(state: IslandUiState) {
        val ox = state.settings.offsetXDp
        val oy = state.settings.offsetYDp
        if (ox != null && oy != null) {
            absX = (ox * density).roundToInt()
            absY = (oy * density).roundToInt()
        } else {
            absX = null
            absY = null
        }
    }

    private fun addWindow(state: IslandUiState, needFocus: Boolean) {
        syncFromSettings(state)
        val newOwner = OverlayOwner()
        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(newOwner)
            setViewTreeSavedStateRegistryOwner(newOwner)
            setViewTreeViewModelStoreOwner(newOwner)
            setContent {
                IcanIslandTheme {
                    IslandOverlayHost(
                        store = graph.stateStore,
                        actions = actions,
                        onDrag = ::moveBy,
                        onDragEnd = ::commitPosition
                    )
                }
            }
        }
        view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (added) clampToScreen(v)
        }
        newOwner.attach()
        val params = buildParams(state.settings.alignment, needFocus)
        val result = runCatching { windowManager.addView(view, params) }
        if (result.isSuccess) {
            composeView = view
            owner = newOwner
            added = true
            focusable = needFocus
            lastAlignment = state.settings.alignment
            lastOffsetX = state.settings.offsetXDp
            lastOffsetY = state.settings.offsetYDp
            newOwner.resume()
        } else {
            Log.w(TAG, "Gagal menambahkan overlay: ${result.exceptionOrNull()?.javaClass?.simpleName}")
            newOwner.destroy()
        }
    }

    private fun removeWindow() {
        val view = composeView
        if (view != null) {
            if (focusable) hideIme()
            runCatching { windowManager.removeViewImmediate(view) }
        }
        composeView = null
        added = false
        focusable = false
        lastAlignment = null
        lastOffsetX = null
        lastOffsetY = null
        owner?.destroy()
        owner = null
    }

    /** Dipanggil dari gesture drag di Compose (delta px); window dipindah real-time. */
    private fun moveBy(dx: Float, dy: Float) {
        val view = composeView ?: return
        if (!added) return
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val metrics = context.resources.displayMetrics
        val minVisible = (MIN_VISIBLE_DP * density).roundToInt()
        val width = view.width.coerceAtLeast(minVisible)
        val height = view.height.coerceAtLeast(minVisible)
        val newX = (location[0] + dx).roundToInt()
            .coerceIn(-(width - minVisible), (metrics.widthPixels - minVisible).coerceAtLeast(0))
        val newY = (location[1] + dy).roundToInt()
            .coerceIn(0, (metrics.heightPixels - minVisible).coerceAtLeast(0))
        absX = newX
        absY = newY
        val params = buildParams(graph.stateStore.current().settings.alignment, focusable)
        runCatching { windowManager.updateViewLayout(view, params) }
            .onFailure { Log.w(TAG, "Drag gagal: ${it.javaClass.simpleName}") }
    }

    /**
     * Saat kartu membesar dari garis (notifikasi/panel), geser tampilan seperlunya
     * agar tetap di dalam layar. absX/absY tidak diubah supaya saat mengecil lagi
     * garis kembali ke posisi simpanan (mis. menempel di tepi kanan).
     */
    private fun clampToScreen(view: View) {
        val x = absX ?: return
        val y = absY ?: return
        val metrics = context.resources.displayMetrics
        val minVisible = (MIN_VISIBLE_DP * density).roundToInt()
        val width = view.width.coerceAtLeast(minVisible)
        val height = view.height.coerceAtLeast(minVisible)
        val nx = x.coerceIn(-(width - minVisible), (metrics.widthPixels - minVisible).coerceAtLeast(0))
        val ny = y.coerceIn(0, (metrics.heightPixels - minVisible).coerceAtLeast(0))
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        if (location[0] == nx && location[1] == ny) return
        val params = buildParams(graph.stateStore.current().settings.alignment, focusable, nx, ny)
        runCatching { windowManager.updateViewLayout(view, params) }
            .onFailure { Log.w(TAG, "Clamp gagal: ${it.javaClass.simpleName}") }
    }

    /** Dipanggil saat jari dilepas; posisi px dikonversi ke dp lalu disimpan. */
    private fun commitPosition() {
        val x = absX ?: return
        val y = absY ?: return
        actions.saveIslandPosition((x / density).roundToInt(), (y / density).roundToInt())
    }

    private fun hideIme() {
        val token = composeView?.windowToken ?: return
        runCatching {
            context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(token, 0)
        }
    }

    private fun buildParams(
        alignment: IslandAlignment,
        needFocus: Boolean,
        ax: Int? = absX,
        ay: Int? = absY
    ): WindowManager.LayoutParams {
        val gravity = if (ax != null && ay != null) {
            Gravity.TOP or Gravity.START
        } else {
            when (alignment) {
                IslandAlignment.LEFT -> Gravity.TOP or Gravity.START
                IslandAlignment.CENTER -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                IslandAlignment.RIGHT -> Gravity.TOP or Gravity.END
            }
        }
        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!needFocus) flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
            x = ax ?: if (alignment == IslandAlignment.CENTER) 0 else (8 * density).roundToInt()
            y = ay ?: (statusBarHeight + (4 * density).roundToInt())
            if (needFocus) {
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            }
        }
    }

    companion object {
        private const val TAG = "IslandOverlay"

        /** Minimal bagian island yang tetap terlihat saat disimpan nyempil di tepi layar. */
        private const val MIN_VISIBLE_DP = 44f
    }
}
