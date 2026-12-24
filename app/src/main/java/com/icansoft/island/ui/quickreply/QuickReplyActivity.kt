package com.icansoft.island.ui.quickreply

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.icansoft.island.IcanIslandApp
import com.icansoft.island.core.model.QuickReplyStatus
import com.icansoft.island.core.model.QuickReplyUi
import com.icansoft.island.di.AppGraph
import com.icansoft.island.feature.overlay.OverlayActions
import com.icansoft.island.feature.quickreply.QuickReplyManager
import com.icansoft.island.ui.components.NeoBadge
import com.icansoft.island.ui.components.NeoButton
import com.icansoft.island.ui.components.NeoCard
import com.icansoft.island.ui.theme.IcanIslandTheme
import com.icansoft.island.ui.theme.Neo
import kotlinx.coroutines.delay

/** Fallback Quick Reply saat IME pada overlay tidak didukung ROM (POC-02). */
class QuickReplyActivity : ComponentActivity() {

    private lateinit var graph: AppGraph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        graph = (application as IcanIslandApp).graph
        setContent {
            IcanIslandTheme {
                val state by graph.stateStore.state.collectAsState()
                val quick = state.quickReply
                val scope = rememberCoroutineScope()
                val actions = remember { OverlayActions(graph, scope) }

                LaunchedEffect(quick?.key, quick?.status) {
                    val current = quick
                    if (current == null) {
                        finish()
                        return@LaunchedEffect
                    }
                    if (current.status != QuickReplyStatus.EDITING && current.status != QuickReplyStatus.SENDING) {
                        delay(1200)
                        finish()
                    }
                }

                if (quick != null) {
                    QuickReplySheet(
                        ui = quick,
                        onSend = actions::sendReply,
                        onCancel = {
                            actions.cancelReply()
                            finish()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickReplySheet(ui: QuickReplyUi, onSend: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember(ui.key) { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val editing = ui.status == QuickReplyStatus.EDITING

    LaunchedEffect(ui.key, editing) {
        if (editing) {
            delay(180)
            runCatching { focusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .padding(12.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        NeoCard(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding(),
            background = Neo.Lime,
            contentPadding = PaddingValues(14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Balas ke ${ui.sender}", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Neo.DarkGreen, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(text = ui.appLabel, fontSize = 12.sp, color = Neo.DarkGreen)
                }
                NeoBadge(text = "Quick Reply", background = Neo.Surface)
            }
            if (ui.quote.isNotBlank()) {
                Text(text = "\u201C${ui.quote}\u201D", fontSize = 12.sp, color = Neo.DarkGreen.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val fieldShape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Neo.Surface, fieldShape)
                    .border(2.dp, Neo.Ink, fieldShape)
                    .padding(12.dp)
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { value ->
                        if (value.length <= QuickReplyManager.MAX_CHARS) text = value
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    enabled = editing,
                    textStyle = TextStyle(color = Neo.DarkGreen, fontSize = 15.sp),
                    cursorBrush = SolidColor(Neo.Ink),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (editing && text.isNotBlank()) onSend(text)
                    }),
                    decorationBox = { inner ->
                        Box {
                            if (text.isEmpty()) {
                                Text(text = "Tulis balasan\u2026", color = Neo.Muted, fontSize = 15.sp)
                            }
                            inner()
                        }
                    }
                )
            }
            when (ui.status) {
                QuickReplyStatus.EDITING -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeoButton(text = "Kirim", onClick = { onSend(text) }, enabled = text.isNotBlank(), background = Neo.Surface)
                    NeoButton(text = "Batal", onClick = onCancel, background = Neo.Surface)
                }
                QuickReplyStatus.SENDING -> Text(text = "Mengirim\u2026", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Neo.DarkGreen)
                QuickReplyStatus.DELIVERED -> Text(text = ui.message ?: "Diteruskan ke ${ui.appLabel}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Neo.DarkGreen)
                QuickReplyStatus.FAILED, QuickReplyStatus.EXPIRED -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = ui.message ?: QuickReplyManager.EXPIRED_MESSAGE, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Neo.DarkGreen)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NeoButton(text = "Tutup", onClick = onCancel, background = Neo.Surface)
                    }
                }
            }
            Spacer(Modifier.width(1.dp))
        }
    }
}
