package com.icansoft.island.ui.screens

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.icansoft.island.R
import com.icansoft.island.core.model.DEFAULT_MONITORED_PACKAGES
import com.icansoft.island.core.model.IslandUiState
import com.icansoft.island.data.notification.NotificationParser
import com.icansoft.island.di.AppGraph
import com.icansoft.island.feature.permissions.InstalledApps
import com.icansoft.island.feature.permissions.PermissionManager
import com.icansoft.island.state.IslandEvent
import com.icansoft.island.ui.components.NeoBadge
import com.icansoft.island.ui.components.NeoButton
import com.icansoft.island.ui.components.NeoCard
import com.icansoft.island.ui.components.NeoNotice
import com.icansoft.island.ui.components.NeoPage
import com.icansoft.island.ui.components.NeoSwitchRow
import com.icansoft.island.ui.components.NeoToggle
import com.icansoft.island.ui.theme.Neo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun NotificationSettingsScreen(
    state: IslandUiState,
    graph: AppGraph,
    scope: CoroutineScope,
    context: Context
) {
    val settings = state.settings
    val defaultApps = remember {
        DEFAULT_MONITORED_PACKAGES.map { pkg -> pkg to InstalledApps.labelFor(context, pkg) }
    }
    val otherApps = remember {
        InstalledApps.launcherApps(context).filter { it.packageName !in DEFAULT_MONITORED_PACKAGES }
    }
    var showMore by remember { mutableStateOf(false) }

    NeoPage(title = "Notifikasi", subtitle = "Notifikasi, balasan cepat, dan media") {
        if (!state.permission.notificationAccess) {
            NeoCard(background = Neo.Warning) {
                Text(text = "Akses notifikasi belum aktif", fontSize = 15.sp, fontWeight = FontWeight.Black)
                Text(
                    text = "Akses ini diperlukan untuk membaca notifikasi, Quick Reply, dan MediaSession. Tidak ada data yang dikirim keluar perangkat.",
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeoButton(
                        text = "Buka akses notifikasi",
                        onClick = { PermissionManager.openNotificationAccessSettings(context) },
                        compact = true,
                        background = Neo.Surface
                    )
                    NeoButton(
                        text = "Coba lagi",
                        onClick = { graph.refreshPermissions() },
                        compact = true,
                        background = Neo.OffWhite
                    )
                }
            }
        } else {
            NeoCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Akses notifikasi aktif", fontSize = 15.sp, fontWeight = FontWeight.Black)
                        Text(text = "${state.notificationCount} notifikasi di memori", fontSize = 12.sp, color = Neo.Muted)
                    }
                    NeoBadge(text = "OK", background = Neo.Lime)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeoButton(
                        text = "Kirim notifikasi uji",
                        onClick = { postTestNotification(context) },
                        compact = true,
                        background = Neo.Lime
                    )
                    NeoButton(
                        text = "Bersihkan tampilan",
                        onClick = {
                            graph.notificationRepository.clear()
                            val now = SystemClock.elapsedRealtime()
                            graph.stateStore.dispatchAt(IslandEvent.NotificationsChanged(null, 0, now), now)
                        },
                        compact = true,
                        background = Neo.Surface
                    )
                }
                Text(
                    text = "Notifikasi uji berasal dari aplikasi ini dan memiliki aksi Balas untuk menguji pipeline Quick Reply.",
                    fontSize = 11.sp,
                    color = Neo.Muted
                )
            }
        }

        NeoCard {
            Text(text = "Privasi tampilan", fontSize = 15.sp, fontWeight = FontWeight.Black)
            NeoSwitchRow(
                title = "Sembunyikan pratinjau pesan",
                subtitle = "Tampilkan hanya \u201CPesan baru dari <aplikasi>\u201D",
                checked = settings.hidePreview,
                onCheckedChange = { value ->
                    scope.launch { graph.settingsRepository.update { it.copy(hidePreview = value) } }
                }
            )
            NeoSwitchRow(
                title = "Samarkan notifikasi sensitif",
                subtitle = "Notifikasi VISIBILITY_SECRET disembunyikan",
                checked = settings.hideSensitive,
                onCheckedChange = { value ->
                    scope.launch { graph.settingsRepository.update { it.copy(hideSensitive = value) } }
                }
            )
        }

        NeoCard {
            Text(text = "Aplikasi dipantau", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "Pilih aplikasi yang notifikasinya boleh tampil di island.",
                fontSize = 12.sp,
                color = Neo.Muted
            )
            defaultApps.forEach { (pkg, label) ->
                AppToggleRow(label = label, checked = pkg in settings.monitoredPackages) { checked ->
                    scope.launch {
                        graph.settingsRepository.update { current ->
                            current.copy(
                                monitoredPackages = if (checked) {
                                    current.monitoredPackages + pkg
                                } else {
                                    current.monitoredPackages - pkg
                                }
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            NeoButton(
                text = if (showMore) "Sembunyikan aplikasi lain" else "Tampilkan aplikasi lain (${otherApps.size})",
                onClick = { showMore = !showMore },
                compact = true,
                background = Neo.Surface
            )
            if (showMore) {
                otherApps.forEach { app ->
                    AppToggleRow(
                        label = app.label,
                        checked = app.packageName in settings.monitoredPackages,
                        badge = if (app.isGame) "Game" else null
                    ) { checked ->
                        scope.launch {
                            graph.settingsRepository.update { current ->
                                current.copy(
                                    monitoredPackages = if (checked) {
                                        current.monitoredPackages + app.packageName
                                    } else {
                                        current.monitoredPackages - app.packageName
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        NeoNotice(
            text = "Quick Reply hanya tersedia bila aplikasi menyediakan aksi RemoteInput pada notifikasinya. Selain itu island menampilkan tombol Buka. Status \u201CDiteruskan\u201D berarti PendingIntent berhasil dipanggil, bukan konfirmasi baca dari penerima.",
            background = Neo.OffWhite
        )
    }
}

@Composable
internal fun AppToggleRow(
    label: String,
    checked: Boolean,
    badge: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = Neo.DarkGreen,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (badge != null) {
            NeoBadge(text = badge, background = Neo.OffWhite)
        }
        NeoToggle(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun postTestNotification(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    val channelId = "island_test"
    manager.createNotificationChannel(
        NotificationChannel(channelId, "Uji Notifikasi", NotificationManager.IMPORTANCE_HIGH)
    )
    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()
    val contentIntent = PendingIntent.getActivity(
        context,
        50,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val remoteInput = RemoteInput.Builder("test_reply").setLabel("Tulis balasan").build()
    val replyPending = PendingIntent.getBroadcast(
        context,
        51,
        Intent("com.icansoft.island.TEST_REPLY").setPackage(context.packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
    )
    val replyAction = Notification.Action.Builder(
        Icon.createWithResource(context, R.drawable.ic_island_notification),
        "Balas",
        replyPending
    ).addRemoteInput(remoteInput).build()

    val extras = Bundle().apply {
        putBoolean(NotificationParser.EXTRA_TEST_NOTIFICATION, true)
    }
    val notification = Notification.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_island_notification)
        .setContentTitle("Notifikasi uji")
        .setContentText("Pipeline notifikasi Ican Soft Island berfungsi.")
        .setStyle(
            Notification.BigTextStyle().bigText(
                "Ini notifikasi uji lokal. Balas dari island untuk menguji Quick Reply."
            )
        )
        .setContentIntent(contentIntent)
        .setAutoCancel(true)
        .addAction(replyAction)
        .addExtras(extras)
        .build()
    runCatching { manager.notify(9001, notification) }
}
