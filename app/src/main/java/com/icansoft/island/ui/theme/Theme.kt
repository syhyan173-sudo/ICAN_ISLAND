package com.icansoft.island.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Token desain Neobrutalism (lihat docs/blueprint/06-uiux-neobrutalism.md). */
object Neo {
    val Lime = Color(0xFFC7F45B)
    val DarkGreen = Color(0xFF071D16)
    val Teal = Color(0xFF0B6B6E)
    val OffWhite = Color(0xFFF5F5F0)
    val Ink = Color(0xFF000000)
    val Surface = Color(0xFFFFFFFF)
    val Muted = Color(0xFF5B6B63)
    val Danger = Color(0xFFE5484D)
    val Warning = Color(0xFFFFD166)
    val BorderWidth = 2.5.dp
    val Corner = 16.dp
    val SmallCorner = 10.dp
}

private val NeoFont = FontFamily.SansSerif

private val NeoColors = lightColorScheme(
    primary = Neo.Lime,
    onPrimary = Neo.Ink,
    secondary = Neo.Teal,
    onSecondary = Neo.Surface,
    background = Neo.OffWhite,
    onBackground = Neo.DarkGreen,
    surface = Neo.Surface,
    onSurface = Neo.DarkGreen,
    outline = Neo.Ink,
    error = Neo.Danger,
    onError = Neo.Surface
)

private val NeoTypography = Typography(
    headlineLarge = TextStyle(fontFamily = NeoFont, fontWeight = FontWeight.Black, fontSize = 28.sp, lineHeight = 32.sp, color = Neo.DarkGreen),
    headlineMedium = TextStyle(fontFamily = NeoFont, fontWeight = FontWeight.Black, fontSize = 22.sp, lineHeight = 26.sp, color = Neo.DarkGreen),
    titleLarge = TextStyle(fontFamily = NeoFont, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, lineHeight = 24.sp, color = Neo.DarkGreen),
    titleMedium = TextStyle(fontFamily = NeoFont, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp, color = Neo.DarkGreen),
    bodyLarge = TextStyle(fontFamily = NeoFont, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp, color = Neo.DarkGreen),
    bodyMedium = TextStyle(fontFamily = NeoFont, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp, color = Neo.DarkGreen),
    bodySmall = TextStyle(fontFamily = NeoFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, color = Neo.Muted),
    labelLarge = TextStyle(fontFamily = NeoFont, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = NeoFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp)
)

@Composable
fun IcanIslandTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NeoColors,
        typography = NeoTypography,
        content = content
    )
}
