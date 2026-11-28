package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

data class UnblockPalette(
  val id: String,
  val name: String,
  val isDark: Boolean,
  val background: Color,
  val surface: Color,
  val surfaceVariant: Color,
  val onBackground: Color,
  val onSurface: Color,
  val onSurfaceMuted: Color,
  val primary: Color,
  val onPrimary: Color,
  val boardTray: Color,
  val boardFrame: Color,
  val boardCellSocket: Color,
  val boardExitGlow: Color,
  val targetBlock: Color,
  val targetBlockHighlight: Color,
  val targetBlockBorder: Color,
  val blockerHorizontal: Color,
  val blockerVertical: Color,
  val blockerHeavy: Color,
  val blockerBorder: Color,
  val blockerGrain: Color,
  val accentSuccess: Color,
  val accentHint: Color,
  val accentStar: Color,
  val confettiColors: List<Color>,
) {
  fun toMaterialColorScheme(): ColorScheme =
    if (isDark) {
      darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = surfaceVariant,
        onPrimaryContainer = onSurface,
        secondary = accentSuccess,
        onSecondary = Color(0xFF0A140E),
        tertiary = accentHint,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceMuted,
        outline = blockerBorder,
      )
    } else {
      lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = surfaceVariant,
        onPrimaryContainer = onSurface,
        secondary = accentSuccess,
        onSecondary = Color.White,
        tertiary = accentHint,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceMuted,
        outline = blockerBorder,
      )
    }
}

object GameThemes {
  val MinimalistSlate =
    UnblockPalette(
      id = "minimalist_slate",
      name = "Minimalist Slate",
      isDark = true,
      background = Color(0xFF141B26),
      surface = Color(0xFF1D2636),
      surfaceVariant = Color(0xFF263246),
      onBackground = Color(0xFFF2F5FA),
      onSurface = Color(0xFFF2F5FA),
      onSurfaceMuted = Color(0xFF9AA8BE),
      primary = Color(0xFFFF6B5B),
      onPrimary = Color(0xFF1A0907),
      boardTray = Color(0xFF0D131C),
      boardFrame = Color(0xFF283448),
      boardCellSocket = Color(0xFF141C28),
      boardExitGlow = Color(0xFFFF7A6B),
      targetBlock = Color(0xFFFF6B5B),
      targetBlockHighlight = Color(0xFFFF8F82),
      targetBlockBorder = Color(0xFFFFA89E),
      blockerHorizontal = Color(0xFF475B78),
      blockerVertical = Color(0xFF394B64),
      blockerHeavy = Color(0xFF2E3F57),
      blockerBorder = Color(0xFF607696),
      blockerGrain = Color(0x33FFFFFF),
      accentSuccess = Color(0xFF4ADE80),
      accentHint = Color(0xFF38BDF8),
      accentStar = Color(0xFFFBBF24),
      confettiColors =
        listOf(
          Color(0xFFFF6B5B),
          Color(0xFF4ADE80),
          Color(0xFF38BDF8),
          Color(0xFFFBBF24),
          Color(0xFFF2F5FA),
        ),
    )

  val WarmWood =
    UnblockPalette(
      id = "warm_wood",
      name = "Warm Wood",
      isDark = false,
      background = Color(0xFFF5EFE6),
      surface = Color(0xFFEDE3D4),
      surfaceVariant = Color(0xFFE0D2BE),
      onBackground = Color(0xFF2C1E16),
      onSurface = Color(0xFF2C1E16),
      onSurfaceMuted = Color(0xFF6E5847),
      primary = Color(0xFFD94E34),
      onPrimary = Color(0xFFFFFFFF),
      boardTray = Color(0xFF3B271D),
      boardFrame = Color(0xFF5D4031),
      boardCellSocket = Color(0xFF473024),
      boardExitGlow = Color(0xFFEF6C4D),
      targetBlock = Color(0xFFD94E34),
      targetBlockHighlight = Color(0xFFED7158),
      targetBlockBorder = Color(0xFF8C2A17),
      blockerHorizontal = Color(0xFFC89B6B),
      blockerVertical = Color(0xFFB38050),
      blockerHeavy = Color(0xFF936238),
      blockerBorder = Color(0xFF714928),
      blockerGrain = Color(0x333B271D),
      accentSuccess = Color(0xFF2D8A56),
      accentHint = Color(0xFF2A7B9B),
      accentStar = Color(0xFFD98A1A),
      confettiColors =
        listOf(
          Color(0xFFD94E34),
          Color(0xFFD98A1A),
          Color(0xFF2D8A56),
          Color(0xFFC89B6B),
          Color(0xFF2A7B9B),
        ),
    )

  val MidnightNeon =
    UnblockPalette(
      id = "midnight_neon",
      name = "Midnight Neon",
      isDark = true,
      background = Color(0xFF090C14),
      surface = Color(0xFF111625),
      surfaceVariant = Color(0xFF1A2238),
      onBackground = Color(0xFFECF3FF),
      onSurface = Color(0xFFECF3FF),
      onSurfaceMuted = Color(0xFF8695B8),
      primary = Color(0xFFFF3D77),
      onPrimary = Color(0xFFFFFFFF),
      boardTray = Color(0xFF06080E),
      boardFrame = Color(0xFF223052),
      boardCellSocket = Color(0xFF0D1220),
      boardExitGlow = Color(0xFFFF598B),
      targetBlock = Color(0xFFFF3D77),
      targetBlockHighlight = Color(0xFFFF709B),
      targetBlockBorder = Color(0xFFFF9AB8),
      blockerHorizontal = Color(0xFF1B5276),
      blockerVertical = Color(0xFF293B70),
      blockerHeavy = Color(0xFF1B2B52),
      blockerBorder = Color(0xFF38BDF8),
      blockerGrain = Color(0x3838BDF8),
      accentSuccess = Color(0xFF39FF88),
      accentHint = Color(0xFF22D3EE),
      accentStar = Color(0xFFFACC15),
      confettiColors =
        listOf(
          Color(0xFFFF3D77),
          Color(0xFF39FF88),
          Color(0xFF22D3EE),
          Color(0xFFFACC15),
          Color(0xFFA78BFA),
        ),
    )

  val PastelPaper =
    UnblockPalette(
      id = "pastel_paper",
      name = "Pastel Paper",
      isDark = false,
      background = Color(0xFFFAF6F0),
      surface = Color(0xFFF1ECE3),
      surfaceVariant = Color(0xFFE4DDD1),
      onBackground = Color(0xFF2A2D34),
      onSurface = Color(0xFF2A2D34),
      onSurfaceMuted = Color(0xFF6B707C),
      primary = Color(0xFFE76F51),
      onPrimary = Color(0xFFFFFFFF),
      boardTray = Color(0xFFDCD3C6),
      boardFrame = Color(0xFFC2B7A6),
      boardCellSocket = Color(0xFFE7E0D5),
      boardExitGlow = Color(0xFFE76F51),
      targetBlock = Color(0xFFE76F51),
      targetBlockHighlight = Color(0xFFF09179),
      targetBlockBorder = Color(0xFFB5492F),
      blockerHorizontal = Color(0xFF7EA298),
      blockerVertical = Color(0xFF6A8CA2),
      blockerHeavy = Color(0xFF5D768C),
      blockerBorder = Color(0xFF475D6E),
      blockerGrain = Color(0x2E2A2D34),
      accentSuccess = Color(0xFF3B8D68),
      accentHint = Color(0xFF4A7C9B),
      accentStar = Color(0xFFE09F3E),
      confettiColors =
        listOf(
          Color(0xFFE76F51),
          Color(0xFF7EA298),
          Color(0xFFE09F3E),
          Color(0xFF6A8CA2),
          Color(0xFF3B8D68),
        ),
    )

  val all: List<UnblockPalette> = listOf(MinimalistSlate, WarmWood, MidnightNeon, PastelPaper)

  fun byId(id: String): UnblockPalette = all.firstOrNull { it.id == id } ?: MinimalistSlate

  fun randomOtherThan(currentId: String): UnblockPalette =
    all.filter { it.id != currentId }.random()
}
