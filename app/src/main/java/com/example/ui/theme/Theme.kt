package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val SagarDarkColorScheme = darkColorScheme(
    primary = BiolumCyanDark,
    onPrimary = OnBiolumCyanDark,
    primaryContainer = DeepLagoonContainerDark,
    onPrimaryContainer = OnDeepLagoonContainerDark,
    secondary = LuminousCoralDark,
    onSecondary = OnLuminousCoralDark,
    secondaryContainer = CoralContainerDark,
    onSecondaryContainer = OnCoralContainerDark,
    tertiary = DeepSapphireDark,
    onTertiary = OnDeepSapphireDark,
    background = AbyssBackgroundDark,
    onBackground = SeaFoamInkDark,
    surface = AbyssSurfaceDark,
    onSurface = SeaFoamInkDark,
    surfaceVariant = AbyssSurfaceVariantDark,
    onSurfaceVariant = SeaSlateInkDark,
    surfaceContainerLow = AbyssSurfaceLowDark,
    surfaceContainer = AbyssSurfaceContainerDark,
    surfaceContainerHigh = AbyssSurfaceHighDark,
    outline = AbyssOutlineDark,
    outlineVariant = AbyssOutlineVariantDark,
    error = ErrorRedDark,
    onError = OnErrorRedDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

private val SagarLightColorScheme = lightColorScheme(
    primary = OceanTealLight,
    onPrimary = OnOceanTealLight,
    primaryContainer = SeafoamContainerLight,
    onPrimaryContainer = OnSeafoamContainerLight,
    secondary = ReefCoralLight,
    onSecondary = OnReefCoralLight,
    secondaryContainer = CoralContainerLight,
    onSecondaryContainer = OnCoralContainerLight,
    tertiary = CoastalSapphireLight,
    onTertiary = OnCoastalSapphireLight,
    background = SeaMistBackgroundLight,
    onBackground = InkNavyLight,
    surface = SeaMistSurfaceLight,
    onSurface = InkNavyLight,
    surfaceVariant = SeaMistSurfaceVariantLight,
    onSurfaceVariant = InkSlateLight,
    surfaceContainerLow = SeaMistSurfaceLowLight,
    surfaceContainer = SeaMistSurfaceContainerLight,
    surfaceContainerHigh = SeaMistSurfaceHighLight,
    outline = MistOutlineLight,
    outlineVariant = MistOutlineVariantLight,
    error = ErrorRedLight,
    onError = OnOceanTealLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

val SagarShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SagarAiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) SagarDarkColorScheme else SagarLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SagarTypography,
        shapes = SagarShapes,
        content = content
    )
}
