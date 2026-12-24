package com.swordfish.lemuroid.app.mobile.shared.compose.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Cobalto = Color(0xFF1D31A8)
private val Hondo = Color(0xFF111C66)
private val Hueso = Color(0xFFF4F2EA)
private val Sol = Color(0xFFFFC62E)
private val Tinta = Color(0xFF161425)
private val Suave = Color(0xFFCBD2FF)

private val Colores =
    darkColorScheme(
        primary = Sol,
        onPrimary = Tinta,
        primaryContainer = Sol,
        onPrimaryContainer = Tinta,
        secondary = Sol,
        onSecondary = Tinta,
        secondaryContainer = Color(0xFF3A52D6),
        onSecondaryContainer = Hueso,
        tertiary = Suave,
        onTertiary = Tinta,
        background = Hondo,
        onBackground = Hueso,
        surface = Hondo,
        onSurface = Hueso,
        surfaceVariant = Cobalto,
        onSurfaceVariant = Suave,
        surfaceTint = Color(0xFF5A70E8),
        surfaceBright = Color(0xFF2B40BC),
        surfaceDim = Hondo,
        surfaceContainerLowest = Hondo,
        surfaceContainerLow = Color(0xFF182580),
        surfaceContainer = Color(0xFF1A2A91),
        surfaceContainerHigh = Cobalto,
        surfaceContainerHighest = Color(0xFF263BBA),
        outline = Color(0xFF8E9AE8),
        outlineVariant = Color(0xFF3A4BB0),
        inverseSurface = Hueso,
        inverseOnSurface = Tinta,
        inversePrimary = Cobalto,
    )

@Composable
fun AppTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = Colores) {
        content()
    }
}
