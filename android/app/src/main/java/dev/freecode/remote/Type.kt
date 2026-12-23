package dev.freecode.remote

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object AppType {
    val Mono = FontFamily.Monospace

    val ScreenTitle =
        TextStyle(
            fontWeight = FontWeight.SemiBold,
            fontSize = 24.sp,
            lineHeight = 32.sp,
            color = AppColors.Text,
        )

    val SectionTitle =
        TextStyle(
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            color = AppColors.Text,
        )

    val CardTitle =
        TextStyle(
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            color = AppColors.Text,
        )

    val Body =
        TextStyle(
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            color = AppColors.Text,
        )

    val BodySecondary =
        TextStyle(
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = AppColors.Muted,
        )

    val Control =
        TextStyle(
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            color = AppColors.Text,
        )

    val Caption =
        TextStyle(
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = AppColors.Muted,
        )

    val Code =
        TextStyle(
            fontFamily = Mono,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            color = AppColors.Text,
        )

    val CodeSmall =
        TextStyle(
            fontFamily = Mono,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = AppColors.Muted,
            fontFeatureSettings = "tnum",
        )
}

val PocketTypography =
    Typography(
        headlineMedium = AppType.ScreenTitle,
        titleLarge = AppType.SectionTitle,
        titleMedium = AppType.CardTitle,
        bodyLarge = AppType.Body,
        bodyMedium = AppType.BodySecondary,
        labelLarge = AppType.Control,
        labelMedium = AppType.Caption,
        labelSmall = AppType.CodeSmall,
    )
