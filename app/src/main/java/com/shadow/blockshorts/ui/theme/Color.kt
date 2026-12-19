package com.shadow.blockshorts.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class Accent(
    val name: String,
    val lightPrimary: Color, val lightContainer: Color, val onLightContainer: Color,
    val darkPrimary: Color, val darkContainer: Color, val onDarkContainer: Color,
    val darkOnPrimary: Color
)

val AccentPandan = Accent("Pandan", Color(0xFF4E7A0B), Color(0xFFE3F2C0), Color(0xFF1F3305), Color(0xFFC7F24A), Color(0xFF2F3E10), Color(0xFFDFF59A), Color(0xFF0B0C0F))
val AccentTeal   = Accent("Teal",   Color(0xFF0F766E), Color(0xFFD3F0EB), Color(0xFF053F3A), Color(0xFF2DD4BF), Color(0xFF14403F), Color(0xFFA8F0E4), Color(0xFF04201D))
val AccentBlue   = Accent("Blue",   Color(0xFF1D6FB8), Color(0xFFD6E8F8), Color(0xFF0B3558), Color(0xFF60A5FA), Color(0xFF17324F), Color(0xFFD3E6FC), Color(0xFF0D1214))
val AccentIndigo = Accent("Indigo", Color(0xFF4F46E5), Color(0xFFE0E1FB), Color(0xFF1B1A5E), Color(0xFF818CF8), Color(0xFF25264F), Color(0xFFE0E3FF), Color(0xFF0D1214))
val AccentViolet = Accent("Violet", Color(0xFF6D4AE0), Color(0xFFE6DFFB), Color(0xFF2B1A6B), Color(0xFFA78BFA), Color(0xFF2E2552), Color(0xFFE9E2FF), Color(0xFF0D1214))
val AccentGreen  = Accent("Green",  Color(0xFF15803D), Color(0xFFD5F0DE), Color(0xFF0A3B1D), Color(0xFF4ADE80), Color(0xFF143A22), Color(0xFFD3F8E0), Color(0xFF0D1214))
val AccentAmber  = Accent("Amber",  Color(0xFFB45309), Color(0xFFF8E5CC), Color(0xFF4A2205), Color(0xFFFBBF24), Color(0xFF4A3510), Color(0xFFFDEBC0), Color(0xFF0D1214))
val AccentOrange = Accent("Orange", Color(0xFFC2410C), Color(0xFFFAE0D3), Color(0xFF4F1D07), Color(0xFFFB923C), Color(0xFF4D2713), Color(0xFFFFE0CC), Color(0xFF0D1214))
val AccentRose   = Accent("Rose",   Color(0xFFBE185D), Color(0xFFF9D9E7), Color(0xFF4F0A29), Color(0xFFF472B6), Color(0xFF4D1733), Color(0xFFFFD9EA), Color(0xFF0D1214))

val AccentPalette = listOf(AccentBlue, AccentTeal, AccentPandan, AccentIndigo, AccentViolet, AccentGreen, AccentAmber, AccentOrange, AccentRose)
val DefaultAccent = AccentPandan // Stream default: Pandan lime

@Immutable
data class Tones(
    val teal: Color, val violet: Color, val green: Color,
    val amber: Color, val rose: Color, val blue: Color
)

val StreamDarkTones = Tones(
    teal = Color(0xFF2DD4BF),
    violet = Color(0xFFA78BFA),
    green = Color(0xFF4ADE80),
    amber = Color(0xFFFBBF24),
    rose = Color(0xFFFF6A4D), // coral (attention/critical) per DESIGN.md
    blue = Color(0xFF60A5FA)
)

val Bg = Color(0xFF0B0C0F)
val OnBg = Color(0xFFF5F1E8)
val OnBgMuted = Color(0xFFA3A597)
val Outline = Color(0xFF6E7068)
val OutlineVariant = Color(0xFF262930)
val SurfaceVariant = Color(0xFF1C1F26)
val ContainerLowest = Color(0xFF08090B)
val ContainerLow = Color(0xFF14161B)
val Container = Color(0xFF1A1D23)
val ContainerHigh = Color(0xFF1C1F26)
val ContainerHighest = Color(0xFF252830)
val Secondary = Color(0xFFB8BBA9)
val OnSecondary = Color(0xFF1E2014)
val ErrorColor = Color(0xFFFF8A73)

/** Warm off-white ink for chrome drawn over dark video frames. */
val VideoInk = Color(0xFFF5F1E8)
val VideoInkDim = Color(0xB3F5F1E8)
val VideoInkGhost = Color(0x66F5F1E8)
