package de.herrweigt.arbeitszeit

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

object AppColors {
    val green = Color(0xFF22A06B)
    val red = Color(0xFFE5484D)
    val blue = Color(0xFF3B6EF5)
    val teal = Color(0xFF12B5A6)
    val orange = Color(0xFFF08A3C)
}

private val LightScheme = lightColorScheme(
    primary = Color(0xFF3B6EF5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EBFF),
    onPrimaryContainer = Color(0xFF14264D),
    secondaryContainer = Color(0xFFDCE7FF),
    onSecondaryContainer = Color(0xFF14264D),
    background = Color(0xFFF3F6FB),
    onBackground = Color(0xFF111827),
    surface = Color.White,
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE8EDF5),
    onSurfaceVariant = Color(0xFF4B5563),
    outline = Color(0xFF9CA3AF),
    error = Color(0xFFE5484D),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF7DA2FF),
    onPrimary = Color(0xFF0B1B45),
    primaryContainer = Color(0xFF22346B),
    onPrimaryContainer = Color(0xFFDCE6FF),
    secondaryContainer = Color(0xFF2A3A66),
    onSecondaryContainer = Color(0xFFDCE6FF),
    background = Color(0xFF0E1320),
    onBackground = Color(0xFFE6EAF2),
    surface = Color(0xFF182033),
    onSurface = Color(0xFFE6EAF2),
    surfaceVariant = Color(0xFF232C42),
    onSurfaceVariant = Color(0xFFA9B3C7),
    outline = Color(0xFF6B7488),
    error = Color(0xFFFF6B6F),
)

/** mode: 0 = System, 1 = hell, 2 = dunkel */
@Composable
fun AppTheme(mode: Int, content: @Composable () -> Unit) {
    val dark = when (mode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}
