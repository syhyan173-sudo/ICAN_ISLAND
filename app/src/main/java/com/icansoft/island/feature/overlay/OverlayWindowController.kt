package com.icansoft.island.feature.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewTreeLifecycleOwner
import com.icansoft.island.core.model.IslandAlignment
import com.icansoft.island.core.model.IslandMode
import com.icansoft.island.core.model.IslandUiState
import com.icansoft.island.di.AppGraph
import com.icansoft.island.state.IslandEvent
import com.icansoft.island.ui.overlay.IslandOverlayHost
import com.icansoft.island.ui.theme.IcanIslandTheme
import kotlinx.coroutines.flow.StateFlow

/**
 * Satu-satunya pemilik window overlay. Visibilitas mengikuti state.overlayVisible;
 * saat mode Quick Reply window menjadi focusable agar IME bisa muncul.
 */
class OverlayWindowController(
    private val context: Context,
    private val graph: AppGraph,
    private val actions: OverlayActions
) {
    private class OverlayLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
        fun update(active: Boolean) {
            registry.currentState = if (active) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
        }
    }

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val lifecycleOwner = OverlayLifecycleOwner()
    private val density = context.resources.displayMetrics.density
    private val statusBarHeight: Int = runCatching {
        val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        if (resId > 0) context.resources.getDimensionPixelSize(resId) else (24 * density).toInt()
    }.getOrDefault((24 * density).toInt())

    private var composeView: ComposeView? = null
    private var added = false
    private var focusable = false
    private var lastAlignment: IslandAlignment? = null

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
        } else if (needFocus != focusable || state.settings.alignment != lastAlignment) {
            val params = buildParams(state, needFocus)
            composeView?.let { view ->
                runCatching { windowManager.updateViewLayout(view, params) }
                    .onFailure { Log.w(TAG, "updateViewLayout gagal: ${it.javaClass.simpleName}") }
            }
            if (focusable && !needFocus) hideIme()
            focusable = needFocus
            lastAlignment = state.settings.alignment
        }
    }

    private fun addWindow(state: IslandUiState, needFocus: Boolean) {
        val view = ComposeView(context).apply {
            ViewTreeLifecycleOwner.set(this, lifecycleOwner)
            setContent {
                IcanIslandTheme {
                    IslandOverlayHost(store = graph.stateStore, actions = actions)
                }
            }
        }
        lifecycleOwner.update(true)
        val params = buildParams(state, needFocus)
        val result = runCatching { windowManager.addView(view, params) }
        if (result.isSuccess) {
            composeView = view
            added = true
            focusable = needFocus
            lastAlignment = state.settings.alignment
        } else {
            Log.w(TAG, "Gagal menambahkan overlay: ${result.exceptionOrNull()?.javaClass?.simpleName}")
            lifecycleOwner.update(false)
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
        lifecycleOwner.update(false)
    }

    private fun hideIme() {
        val token = composeView?.windowToken ?: return
        runCatching {
            context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(token, 0)
        }
    }

    private fun buildParams(state: IslandUiState, needFocus: Boolean): WindowManager.LayoutParams {
        val alignment = state.settings.alignment
        val gravity = when (alignment) {
            IslandAlignment.LEFT -> Gravity.TOP or Gravity.START
            IslandAlignment.CENTER -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            IslandAlignment.RIGHT -> Gravity.TOP or Gravity.END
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
            x = if (alignment == IslandAlignment.CENTER) 0 else (8 * density).toInt()
            y = statusBarHeight + (4 * density).toInt()
            if (needFocus) {
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            }
        }
    }

    companion object {
        private const val TAG = "IslandOverlay"
    }
}
