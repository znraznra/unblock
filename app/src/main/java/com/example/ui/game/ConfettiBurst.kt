package com.example.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class ConfettiParticle(
  val angleRad: Float,
  val speed: Float,
  val spinSpeed: Float,
  val widthPx: Float,
  val heightPx: Float,
  val colorIndex: Int,
  val gravity: Float,
)

/**
 * Low-memory Compose Canvas confetti burst (36 primitive particles, zero Bitmap allocations).
 */
@Composable
fun ConfettiBurst(
  active: Boolean,
  colors: List<Color>,
  modifier: Modifier = Modifier,
) {
  if (!active || colors.isEmpty()) return

  val progress = remember { Animatable(0f) }
  val particles = remember {
    val rng = Random(4201)
    Array(36) { idx ->
      val spread = (-155f + rng.nextFloat() * 130f) * (Math.PI.toFloat() / 180f)
      ConfettiParticle(
        angleRad = spread,
        speed = 340f + rng.nextFloat() * 520f,
        spinSpeed = (rng.nextFloat() - 0.5f) * 540f,
        widthPx = 10f + rng.nextFloat() * 10f,
        heightPx = 6f + rng.nextFloat() * 7f,
        colorIndex = idx % colors.size,
        gravity = 620f + rng.nextFloat() * 280f,
      )
    }
  }

  LaunchedEffect(active) {
    progress.snapTo(0f)
    progress.animateTo(
      targetValue = 1f,
      animationSpec = tween(durationMillis = 1500, easing = LinearEasing),
    )
  }

  val t = progress.value
  if (t >= 1f) return

  Canvas(modifier = modifier.fillMaxSize()) {
    val originX = size.width * 0.5f
    val originY = size.height * 0.42f
    val alpha = (1f - t).coerceIn(0f, 1f)

    for (p in particles) {
      val vx = cos(p.angleRad) * p.speed
      val vy = sin(p.angleRad) * p.speed
      val x = originX + vx * t
      val y = originY + vy * t + 0.5f * p.gravity * t * t
      val color = colors[p.colorIndex].copy(alpha = alpha)
      rotate(degrees = p.spinSpeed * t, pivot = Offset(x, y)) {
        drawRect(
          color = color,
          topLeft = Offset(x - p.widthPx * 0.5f, y - p.heightPx * 0.5f),
          size = Size(p.widthPx, p.heightPx),
        )
      }
    }
  }
}
