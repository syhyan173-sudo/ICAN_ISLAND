package com.icansoft.island.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.icansoft.island.core.model.VolumeChannel
import com.icansoft.island.di.AppGraph
import com.icansoft.island.ui.components.NeoButton
import com.icansoft.island.ui.components.NeoCard
import com.icansoft.island.ui.components.NeoNotice
import com.icansoft.island.ui.components.NeoPage
import com.icansoft.island.ui.components.NeoSlider
import com.icansoft.island.ui.theme.Neo
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Pengganti tombol volume fisik: atur media, panggilan, dering, notifikasi, alarm, sistem. */
@Composable
fun VolumeScreen(graph: AppGraph) {
    val context = LocalContext.current
    var channels by remember { mutableStateOf(graph.volumeManager.channels()) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(600)
            val fresh = graph.volumeManager.channels()
            if (fresh != channels) channels = fresh
        }
    }

    NeoPage(title = "Volume", subtitle = "Pengganti tombol volume fisik") {
        if (failed) {
            NeoNotice(
                text = "Sistem menolak perubahan. Untuk Dering dan Notifikasi, izinkan akses Jangan Ganggu (DND) bagi Ican Soft Island, lalu coba lagi.",
                background = Neo.Warning
            )
            NeoButton(
                text = "Buka akses Jangan Ganggu",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                compact = true,
                background = Neo.Lime
            )
        }
        NeoNotice(
            text = "Volume Panggilan berlaku saat panggilan telepon/aplikasi berjalan. Perubahan volume Media juga muncul singkat di island. Tombol volume fisik yang rusak tidak diperlukan.",
            background = Neo.OffWhite
        )
        channels.forEach { channel ->
            VolumeChannelCard(
                channel = channel,
                onSetPercent = { percent ->
                    val ok = graph.volumeManager.setStreamPercent(channel.stream, percent)
                    if (!ok) failed = true
                    channels = graph.volumeManager.channels()
                },
                onStep = { raise ->
                    val ok = graph.volumeManager.adjustStream(channel.stream, raise)
                    if (!ok) failed = true
                    channels = graph.volumeManager.channels()
                },
                onToggleMute = {
                    val ok = graph.volumeManager.toggleStreamMute(channel.stream)
                    if (!ok) failed = true
                    channels = graph.volumeManager.channels()
                }
            )
        }
    }
}

@Composable
private fun VolumeChannelCard(
    channel: VolumeChannel,
    onSetPercent: (Int) -> Unit,
    onStep: (Boolean) -> Unit,
    onToggleMute: () -> Unit
) {
    NeoCard {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = channel.label, fontSize = 15.sp, fontWeight = FontWeight.Black, color = Neo.DarkGreen)
                Text(
                    text = when {
                        channel.fixed -> "Dikunci sistem"
                        channel.muted -> "Bisu"
                        else -> "${channel.percent}%"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Neo.Teal
                )
            }
            if (!channel.fixed) {
                NeoButton(
                    text = if (channel.muted) "Unmute" else "Bisu",
                    onClick = onToggleMute,
                    compact = true,
                    background = Neo.Surface
                )
            }
        }
        if (channel.fixed) {
            Text(text = "Volume kanal ini tidak dapat diubah aplikasi.", fontSize = 12.sp, color = Neo.Muted)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NeoButton(text = "\u2212", onClick = { onStep(false) }, compact = true, background = Neo.Surface)
                NeoSlider(
                    value = channel.percent / 100f,
                    onValueChange = { onSetPercent((it * 100f).roundToInt().coerceIn(0, 100)) },
                    modifier = Modifier.weight(1f)
                )
                NeoButton(text = "+", onClick = { onStep(true) }, compact = true, background = Neo.Surface)
            }
        }
    }
}
