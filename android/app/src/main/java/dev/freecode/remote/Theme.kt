package dev.freecode.remote

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

object Spacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 24.dp
}

val ControlShape = RoundedCornerShape(8.dp)
val CardShape = RoundedCornerShape(12.dp)

val PocketShapes =
    Shapes(
        small = ControlShape,
        medium = ControlShape,
        large = CardShape,
        extraLarge = CardShape,
    )

private val PocketColorScheme =
    darkColorScheme(
        primary = AppColors.Accent,
        onPrimary = AppColors.OnAccent,
        primaryContainer = AppColors.Raised,
        onPrimaryContainer = AppColors.Text,
        secondary = AppColors.Accent,
        onSecondary = AppColors.OnAccent,
        secondaryContainer = AppColors.Raised,
        onSecondaryContainer = AppColors.Text,
        tertiary = AppColors.Warning,
        onTertiary = AppColors.OnAccent,
        background = AppColors.Background,
        onBackground = AppColors.Text,
        surface = AppColors.Surface,
        onSurface = AppColors.Text,
        surfaceVariant = AppColors.Raised,
        onSurfaceVariant = AppColors.Muted,
        surfaceContainerLowest = AppColors.Background,
        surfaceContainerLow = AppColors.Surface,
        surfaceContainer = AppColors.Surface,
        surfaceContainerHigh = AppColors.Raised,
        surfaceContainerHighest = AppColors.Raised,
        surfaceTint = AppColors.Surface,
        outline = AppColors.Border,
        outlineVariant = AppColors.Border,
        error = AppColors.Error,
        onError = AppColors.OnAccent,
        inverseSurface = AppColors.Raised,
        inverseOnSurface = AppColors.Text,
        inversePrimary = AppColors.Accent,
    )

@Composable
fun PocketTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PocketColorScheme,
        typography = PocketTypography,
        shapes = PocketShapes,
        content = content,
    )
}
