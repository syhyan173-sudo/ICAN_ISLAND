package com.icansoft.island.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.icansoft.island.ui.theme.Neo

@Composable
fun NeoPage(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, fontSize = 26.sp, fontWeight = FontWeight.Black, color = Neo.DarkGreen)
            if (subtitle != null) {
                Text(text = subtitle, fontSize = 13.sp, color = Neo.Muted)
            }
        }
        content()
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun NeoCard(
    modifier: Modifier = Modifier,
    background: Color = Neo.Surface,
    borderColor: Color = Neo.Ink,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(Neo.Corner)
    Box(modifier.padding(end = 4.dp, bottom = 4.dp)) {
        Box(
            Modifier
                .matchParentSize()
                .offset(4.dp, 4.dp)
                .background(Neo.Ink, shape)
        )
        val clickModifier = if (onClick != null) {
            Modifier.clickable(role = Role.Button, onClick = onClick)
        } else {
            Modifier
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(background, shape)
                .border(Neo.BorderWidth, borderColor, shape)
                .then(clickModifier)
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
fun NeoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Neo.Lime,
    textColor: Color = Neo.Ink,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.padding(end = 3.dp, bottom = 3.dp).alpha(if (enabled) 1f else 0.45f)) {
        Box(
            Modifier
                .matchParentSize()
                .offset(3.dp, 3.dp)
                .background(Neo.Ink, shape)
        )
        Box(
            modifier = Modifier
                .background(background, shape)
                .border(Neo.BorderWidth, Neo.Ink, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(
                    horizontal = if (compact) 10.dp else 16.dp,
                    vertical = if (compact) 6.dp else 11.dp
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = textColor,
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 13.sp else 15.sp,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun NeoToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .size(54.dp, 30.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .background(if (checked) Neo.Lime else Neo.Surface, shape)
            .border(Neo.BorderWidth, Neo.Ink, shape)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            Modifier
                .size(20.dp)
                .background(Neo.Ink, shape)
        )
    }
}

@Composable
fun NeoSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Neo.DarkGreen)
            if (subtitle != null) {
                Text(text = subtitle, fontSize = 12.sp, color = Neo.Muted)
            }
        }
        NeoToggle(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
fun NeoBadge(
    text: String,
    background: Color = Neo.Lime,
    textColor: Color = Neo.Ink
) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .background(background, shape)
            .border(1.5.dp, Neo.Ink, shape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = textColor, maxLines = 1)
    }
}

@Composable
fun NeoSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null
) {
    Slider(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = Neo.Lime,
            activeTrackColor = Neo.Teal,
            inactiveTrackColor = Neo.OffWhite,
            disabledThumbColor = Neo.Muted,
            disabledActiveTrackColor = Neo.Muted,
            disabledInactiveTrackColor = Neo.OffWhite
        )
    )
}

@Composable
fun NeoOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (selected) Neo.Lime else Neo.Surface, RoundedCornerShape(12.dp))
            .border(Neo.BorderWidth, Neo.Ink, RoundedCornerShape(12.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .size(16.dp)
                .background(if (selected) Neo.Ink else Neo.Surface, RoundedCornerShape(999.dp))
                .border(2.dp, Neo.Ink, RoundedCornerShape(999.dp))
        )
        Text(text = label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp, color = Neo.DarkGreen)
    }
}

@Composable
fun NeoNotice(text: String, background: Color = Neo.Warning) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .background(background, shape)
            .border(2.dp, Neo.Ink, shape)
            .padding(12.dp)
    ) {
        Text(text = text, fontSize = 12.sp, color = Neo.Ink)
    }
}
