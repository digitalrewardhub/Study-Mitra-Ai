package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudyMitraDarkColorScheme = darkColorScheme(
    primary = BrandOrange,
    onPrimary = BrandWhite,
    primaryContainer = BrandNavyLight,
    onPrimaryContainer = BrandGoldBright,
    secondary = BrandGold,
    onSecondary = BrandNavyDeep,
    secondaryContainer = BrandSurfaceElevatedDark,
    onSecondaryContainer = BrandGoldBright,
    tertiary = BrandOrangeBright,
    onTertiary = BrandNavyDeep,
    background = BrandNavyDeep,
    onBackground = BrandWhite,
    surface = BrandSurfaceDark,
    onSurface = BrandWhite,
    surfaceVariant = BrandSurfaceCardDark,
    onSurfaceVariant = BrandGoldSoft,
    surfaceContainerLowest = BrandNavyDeep,
    surfaceContainerLow = BrandSurfaceDark,
    surfaceContainer = BrandSurfaceCardDark,
    surfaceContainerHigh = BrandSurfaceElevatedDark,
    outline = BrandOutlineDark,
    error = StatusError,
    onError = BrandWhite
)

private val StudyMitraLightColorScheme = lightColorScheme(
    primary = BrandNavy,
    onPrimary = BrandWhite,
    primaryContainer = BrandOrangeSoft,
    onPrimaryContainer = BrandNavyDeep,
    secondary = BrandOrange,
    onSecondary = BrandWhite,
    secondaryContainer = BrandGoldSoft,
    onSecondaryContainer = BrandNavyDeep,
    tertiary = BrandGold,
    onTertiary = BrandNavyDeep,
    background = BrandSurfaceLight,
    onBackground = BrandNavyDeep,
    surface = BrandWhite,
    onSurface = BrandNavyDeep,
    surfaceVariant = BrandSurfaceLight,
    onSurfaceVariant = BrandNavyMid,
    surfaceContainerLowest = BrandWhite,
    surfaceContainerLow = BrandSurfaceLight,
    surfaceContainer = BrandSurfaceCardLight,
    surfaceContainerHigh = BrandGoldSoft,
    outline = BrandOutlineLight,
    error = StatusError,
    onError = BrandWhite
)

val StudyMitraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun StudyMitraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) StudyMitraDarkColorScheme else StudyMitraLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = StudyMitraTypography,
        shapes = StudyMitraShapes,
        content = content
    )
}
