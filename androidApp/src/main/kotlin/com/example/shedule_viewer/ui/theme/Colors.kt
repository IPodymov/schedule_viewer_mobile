package com.example.shedule_viewer.ui.theme

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

val Pine = Color(0xFF10583F)
val Green = Color(0xFF117552)
val Mint = Color(0xFFDCF5E7)
val Mist = Color(0xFFF3F6F4)
val Ink = Color(0xFF142821)
val Muted = Color(0xFF60736C)
val Line = Color(0xFFE4EBE7)

val Lime = Color(0xFFB7F5BD)
val Amber = Color(0xFF98500E)
val Cream = Color(0xFFFFF3DF)
val palette = lightColorScheme(
    primary = Green, onPrimary = Color.White, primaryContainer = Mint, onPrimaryContainer = Pine,
    background = Color.White, surface = Color.White, onBackground = Ink, onSurface = Ink,
    surfaceVariant = Mist, onSurfaceVariant = Muted, outlineVariant = Line,
    secondaryContainer = Mint, onSecondaryContainer = Pine, outline = Muted
)
