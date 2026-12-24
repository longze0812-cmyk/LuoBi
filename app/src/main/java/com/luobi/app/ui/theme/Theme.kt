package com.luobi.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.luobi.app.ui.motion.LocalReduceMotion
import com.luobi.app.ui.motion.readSystemReduceMotion

private val LuoBiLightColorScheme = lightColorScheme(
    primary = LuoBiColors.AccentPine,
    onPrimary = LuoBiColors.CardIvory,
    primaryContainer = LuoBiColors.AccentPineSoft,
    onPrimaryContainer = LuoBiColors.AccentPine,
    secondary = LuoBiColors.StampVermilion,
    onSecondary = LuoBiColors.CardIvory,
    secondaryContainer = LuoBiColors.StampVermilionSoft,
    onSecondaryContainer = LuoBiColors.StampVermilion,
    background = LuoBiColors.PaperBackground,
    onBackground = LuoBiColors.InkPrimary,
    surface = LuoBiColors.CardIvory,
    onSurface = LuoBiColors.InkPrimary,
    surfaceVariant = LuoBiColors.SecondaryFill,
    onSurfaceVariant = LuoBiColors.InkSecondary,
    outline = LuoBiColors.DividerStroke,
    outlineVariant = LuoBiColors.DividerStroke,
)

private val LuoBiShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun LuoBiTheme(
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { readSystemReduceMotion(context) }
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        MaterialTheme(
            colorScheme = LuoBiLightColorScheme,
            typography = LuoBiTypography,
            shapes = LuoBiShapes,
            content = content,
        )
    }
}
