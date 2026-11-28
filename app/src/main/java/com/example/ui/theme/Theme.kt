package com.example.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LocalUnblockPalette = staticCompositionLocalOf { GameThemes.MinimalistSlate }

val UnblockShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
  )

@Composable
fun UnblockTheme(
  palette: UnblockPalette = GameThemes.MinimalistSlate,
  content: @Composable () -> Unit,
) {
  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window ?: return@SideEffect
      val controller = WindowCompat.getInsetsController(window, view)
      controller.isAppearanceLightStatusBars = !palette.isDark
      controller.isAppearanceLightNavigationBars = !palette.isDark
    }
  }

  CompositionLocalProvider(LocalUnblockPalette provides palette) {
    MaterialTheme(
      colorScheme = palette.toMaterialColorScheme(),
      typography = UnblockTypography,
      shapes = UnblockShapes,
      content = content,
    )
  }
}
