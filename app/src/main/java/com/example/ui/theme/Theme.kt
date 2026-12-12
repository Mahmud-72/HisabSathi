package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class HisabSemanticColors(
    val receivable: Color,
    val receivableContainer: Color,
    val onReceivableContainer: Color,
    val payable: Color,
    val payableContainer: Color,
    val onPayableContainer: Color,
    val pending: Color,
    val pendingContainer: Color,
    val onPendingContainer: Color,
    val cardBorder: Color
)

val LocalHisabColors = staticCompositionLocalOf {
    HisabSemanticColors(
        receivable = EmeraldPrimary,
        receivableContainer = EmeraldContainer,
        onReceivableContainer = OnEmeraldContainer,
        payable = TerracottaRed,
        payableContainer = TerracottaContainer,
        onPayableContainer = OnTerracottaContainer,
        pending = AmberGold,
        pendingContainer = AmberContainer,
        onPendingContainer = OnAmberContainer,
        cardBorder = SoftBorder
    )
}

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = OnEmeraldContainer,
    secondary = AmberGold,
    onSecondary = Color.White,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = OnAmberContainer,
    tertiary = EmeraldDark,
    onTertiary = Color.White,
    background = CreamCanvas,
    onBackground = DeepInk,
    surface = PureCard,
    onSurface = DeepInk,
    surfaceVariant = WarmCreamSurface,
    onSurfaceVariant = MutedInk,
    outline = SoftBorder,
    error = TerracottaRed,
    onError = Color.White,
    errorContainer = TerracottaContainer,
    onErrorContainer = OnTerracottaContainer
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkEmeraldPrimary,
    onPrimary = Color(0xFF003827),
    primaryContainer = DarkEmeraldContainer,
    onPrimaryContainer = Color(0xFFA8F5D8),
    secondary = DarkAmber,
    onSecondary = Color(0xFF3E2400),
    secondaryContainer = DarkAmberContainer,
    onSecondaryContainer = Color(0xFFFFE0A8),
    tertiary = EmeraldContainer,
    onTertiary = DeepInk,
    background = DarkCanvas,
    onBackground = LightInk,
    surface = DarkCard,
    onSurface = LightInk,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = LightMutedInk,
    outline = Color(0xFF2D4036),
    error = DarkTerracotta,
    onError = Color(0xFF5A1109),
    errorContainer = DarkTerracottaContainer,
    onErrorContainer = Color(0xFFFFDAD5)
)

private val HisabShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HisabSathiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) {
        HisabSemanticColors(
            receivable = DarkEmeraldPrimary,
            receivableContainer = DarkEmeraldContainer,
            onReceivableContainer = Color(0xFFA8F5D8),
            payable = DarkTerracotta,
            payableContainer = DarkTerracottaContainer,
            onPayableContainer = Color(0xFFFFDAD5),
            pending = DarkAmber,
            pendingContainer = DarkAmberContainer,
            onPendingContainer = Color(0xFFFFE0A8),
            cardBorder = Color(0xFF2D4036)
        )
    } else {
        HisabSemanticColors(
            receivable = EmeraldPrimary,
            receivableContainer = EmeraldContainer,
            onReceivableContainer = OnEmeraldContainer,
            payable = TerracottaRed,
            payableContainer = TerracottaContainer,
            onPayableContainer = OnTerracottaContainer,
            pending = AmberGold,
            pendingContainer = AmberContainer,
            onPendingContainer = OnAmberContainer,
            cardBorder = SoftBorder
        )
    }

    CompositionLocalProvider(LocalHisabColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = HisabShapes,
            content = content
        )
    }
}
