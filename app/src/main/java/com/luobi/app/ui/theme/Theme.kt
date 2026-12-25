package com.luobi.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.luobi.app.ui.motion.LocalReduceMotion
import com.luobi.app.ui.motion.readSystemReduceMotion

/**
 * 全应用统一的 OutlinedTextField 配色：
 * 将占位提示（placeholder）统一调为半透明弱化色，避免用户误以为输入框已有填写内容。
 */
@Composable
fun luobiOutlinedTextFieldColors(
    containerColor: Color = Color.Transparent,
): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = LuoBiColors.InkPrimary,
    unfocusedTextColor = LuoBiColors.InkPrimary,
    disabledTextColor = LuoBiColors.InkMuted,
    focusedBorderColor = LuoBiColors.AccentPine,
    unfocusedBorderColor = LuoBiColors.DividerStroke,
    focusedContainerColor = containerColor,
    unfocusedContainerColor = containerColor,
    focusedPlaceholderColor = LuoBiColors.InputPlaceholder,
    unfocusedPlaceholderColor = LuoBiColors.InputPlaceholder,
    disabledPlaceholderColor = LuoBiColors.InputPlaceholder,
    focusedLabelColor = LuoBiColors.AccentPine,
    unfocusedLabelColor = LuoBiColors.InkSecondary.copy(alpha = 0.55f),
    disabledLabelColor = LuoBiColors.InputPlaceholder,
    cursorColor = LuoBiColors.AccentPine,
)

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
