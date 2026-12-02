package com.argo.photoswipe

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// ============================================================
//  GRAFICA ARGO — per cambiare l'aspetto dell'app basta modificare questi colori.
// ============================================================
object ArgoColors {
    val Background = Color(0xFF0E1116)
    val Surface = Color(0xFF171B22)
    val SurfaceHigh = Color(0xFF222833)
    val Primary = Color(0xFF4F8CFF)
    val OnPrimary = Color(0xFFFFFFFF)
    val OnSurface = Color(0xFFE8EAEE)
    val OnSurfaceMuted = Color(0xFF9AA3B2)
    val Keep = Color(0xFF3DDC84)
    val Delete = Color(0xFFFF5A5F)
}

private val darkScheme = darkColorScheme(
    primary = ArgoColors.Primary,
    onPrimary = ArgoColors.OnPrimary,
    background = ArgoColors.Background,
    onBackground = ArgoColors.OnSurface,
    surface = ArgoColors.Surface,
    onSurface = ArgoColors.OnSurface,
    surfaceVariant = ArgoColors.SurfaceHigh,
    onSurfaceVariant = ArgoColors.OnSurfaceMuted,
    error = ArgoColors.Delete,
)

private val lightScheme = lightColorScheme(
    primary = ArgoColors.Primary,
    onPrimary = ArgoColors.OnPrimary,
    background = Color(0xFFF6F7FA),
    onBackground = Color(0xFF14171C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14171C),
    surfaceVariant = Color(0xFFE6E9EF),
    onSurfaceVariant = Color(0xFF5B6472),
    error = ArgoColors.Delete,
)

@Composable
fun ArgoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkScheme else lightScheme,
        content = content,
    )
}
