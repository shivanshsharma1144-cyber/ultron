package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val UltronDarkColorScheme = darkColorScheme(
    primary = CrimsonCore,
    onPrimary = TitaniumText,
    primaryContainer = EmberDark,
    onPrimaryContainer = ScarletGlow,
    secondary = SteelBorderBright,
    onSecondary = TitaniumText,
    secondaryContainer = GunmetalElevated,
    onSecondaryContainer = SilverText,
    tertiary = SignalAmber,
    onTertiary = VoidBlack,
    background = VoidBlack,
    onBackground = TitaniumText,
    surface = ObsidianSurface,
    onSurface = TitaniumText,
    surfaceVariant = GunmetalPanel,
    onSurfaceVariant = AshText,
    outline = SteelBorder,
    outlineVariant = SteelBorderBright,
    error = SignalCrimson,
    onError = TitaniumText,
    errorContainer = EmberDark,
    onErrorContainer = ScarletGlow
)

private val UltronShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun UltronTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = UltronDarkColorScheme,
        typography = UltronTypography,
        shapes = UltronShapes,
        content = content
    )
}
