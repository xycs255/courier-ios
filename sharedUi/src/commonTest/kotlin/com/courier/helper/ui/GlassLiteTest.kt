package com.courier.helper.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 轻量玻璃（iOS）：颜色表要保证字看得清——背景可能是白的、黑的、地图、相机，所以最坏情况也要够 */
class GlassLiteTest {
  private fun over(top: Color, bg: Color): Color {
    val a = top.alpha
    return Color(top.red * a + bg.red * (1 - a), top.green * a + bg.green * (1 - a), top.blue * a + bg.blue * (1 - a))
  }

  private fun contrast(a: Color, b: Color): Float {
    val l1 = a.luminance() + 0.05f
    val l2 = b.luminance() + 0.05f
    return if (l1 > l2) l1 / l2 else l2 / l1
  }

  /** 玻璃上的字色（和 glassContentColor 一致） */
  private fun text(kind: GlassKind, dark: Boolean): Color =
      when (kind) {
        GlassKind.BLUE, GlassKind.GREEN -> Color.White
        GlassKind.AMBER -> if (dark) Color(0xFFFFD27A) else Color(0xFF6B4100)
        else -> if (dark) Color(0xFFF2F4F7) else Ink
      }

  @Test
  fun textIsReadableOverAnyBackground() {
    for (dark in listOf(false, true)) {
      for (kind in GlassKind.entries) {
        val look = glassLiteLook(kind, dark)
        for (bg in listOf(Color.White, Color.Black, Color(0xFF7A8A6A))) {
          val c = contrast(text(kind, dark), over(look.tint, bg))
          assertTrue(c >= 4.5f, "$kind dark=$dark over $bg 对比度 $c < 4.5")
        }
      }
    }
  }

  @Test
  fun thickerGlassIsDenser() {
    for (dark in listOf(false, true)) {
      val thin = glassLiteLook(GlassKind.THIN, dark).tint.alpha
      val regular = glassLiteLook(GlassKind.REGULAR, dark).tint.alpha
      val thick = glassLiteLook(GlassKind.THICK, dark).tint.alpha
      assertTrue(thin < regular && regular < thick, "THIN < REGULAR < THICK ($thin, $regular, $thick)")
    }
  }

  @Test
  fun looksAreCachedAndCoverEveryKind() {
    for (dark in listOf(false, true)) for (kind in GlassKind.entries) {
      val a = glassLiteLook(kind, dark)
      assertTrue(a === glassLiteLook(kind, dark), "每种玻璃只算一次")
      assertTrue(a.tint.alpha > 0.5f)
    }
    // 薄玻璃和厚玻璃不画小高光（和安卓一样，这两种不折射）
    assertEquals(0f, glassLiteLook(GlassKind.THIN, false).glint.alpha)
    assertEquals(0f, glassLiteLook(GlassKind.THICK, true).glint.alpha)
  }
}
