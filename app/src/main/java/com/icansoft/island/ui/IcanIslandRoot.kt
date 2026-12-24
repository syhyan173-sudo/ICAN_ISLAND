package com.icansoft.island.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.icansoft.island.di.AppGraph
import com.icansoft.island.ui.screens.AboutScreen
import com.icansoft.island.ui.screens.AnimationScreen
import com.icansoft.island.ui.screens.AppearanceScreen
import com.icansoft.island.ui.screens.DashboardScreen
import com.icansoft.island.ui.screens.GameModeScreen
import com.icansoft.island.ui.screens.NotificationSettingsScreen
import com.icansoft.island.ui.screens.PermissionScreen
import com.icansoft.island.ui.screens.SettingsScreen
import com.icansoft.island.ui.screens.VolumeScreen
import com.icansoft.island.ui.theme.Neo

enum class AppScreen(val label: String) {
    DASHBOARD("Beranda"),
    NOTIFICATIONS("Notifikasi"),
    GAME("Game"),
    VOLUME("Volume"),
    SETTINGS("Atur"),
    PERMISSION("Izin"),
    APPEARANCE("Tampilan"),
    ANIMATION("Animasi"),
    ABOUT("Tentang")
}

@Composable
fun IcanIslandRoot(graph: AppGraph) {
    val state by graph.stateStore.state.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var screen by remember { mutableStateOf(AppScreen.DASHBOARD) }

    val goBack = {
        screen = when (screen) {
            AppScreen.PERMISSION, AppScreen.APPEARANCE, AppScreen.ANIMATION, AppScreen.ABOUT -> AppScreen.SETTINGS
            else -> AppScreen.DASHBOARD
        }
    }
    BackHandler(enabled = screen != AppScreen.DASHBOARD) { goBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Neo.OffWhite)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (screen) {
                AppScreen.DASHBOARD -> DashboardScreen(
                    state = state,
                    graph = graph,
                    scope = scope,
                    onNavigate = { screen = it }
                )
                AppScreen.NOTIFICATIONS -> NotificationSettingsScreen(state, graph, scope, context)
                AppScreen.GAME -> GameModeScreen(state, graph, scope, context)
                AppScreen.VOLUME -> VolumeScreen(graph)
                AppScreen.SETTINGS -> SettingsScreen(state = state, onNavigate = { screen = it })
                AppScreen.PERMISSION -> PermissionScreen(state, graph, context)
                AppScreen.APPEARANCE -> AppearanceScreen(state, graph, scope)
                AppScreen.ANIMATION -> AnimationScreen(state, graph, scope)
                AppScreen.ABOUT -> AboutScreen(state)
            }
        }
        NeoBottomBar(current = screen, onSelect = { screen = it })
    }
}

@Composable
private fun NeoBottomBar(current: AppScreen, onSelect: (AppScreen) -> Unit) {
    val tabs = listOf(AppScreen.DASHBOARD, AppScreen.NOTIFICATIONS, AppScreen.GAME, AppScreen.VOLUME, AppScreen.SETTINGS)
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(Neo.Ink)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Neo.Surface)
        ) {
            tabs.forEach { tab ->
                val selected = current == tab ||
                    (tab == AppScreen.SETTINGS && current in setOf(AppScreen.PERMISSION, AppScreen.APPEARANCE, AppScreen.ANIMATION, AppScreen.ABOUT))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(if (selected) Neo.Lime else Neo.Surface)
                        .clickable(role = Role.Tab) { onSelect(tab) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = tab.label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Black else FontWeight.Bold,
                        color = if (selected) Neo.Ink else Neo.Muted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
