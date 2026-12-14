package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NovaDarkColorScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF050505),
    secondary = Color(0x9EEBEBF5),
    onSecondary = Color(0xFF050505),
    tertiary = NovaColors.Link,
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF1C1C1E),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0x9EEBEBF5),
    outline = Color(0xB3545458),
    outlineVariant = Color(0x80545458),
    error = NovaColors.Crit,
    onError = Color(0xFFFFFFFF)
)

private val NovaLightColorScheme = lightColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0x993C3C43),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = NovaColors.AppAccent,
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFF2F2F7),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = Color(0x993C3C43),
    outline = Color(0x4D3C3C43),
    outlineVariant = Color(0x333C3C43),
    error = NovaColors.AppCrit,
    onError = Color(0xFFFFFFFF)
)

@Composable
fun NovaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    NovaColors.applyTheme(darkTheme)
    MaterialTheme(
        colorScheme = if (darkTheme) NovaDarkColorScheme else NovaLightColorScheme,
        typography = NovaTypography,
        content = content
    )
}
