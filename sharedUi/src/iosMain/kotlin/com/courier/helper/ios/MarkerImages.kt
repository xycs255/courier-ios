package com.courier.helper.ios

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.courier.helper.ui.MarkerIcon
import com.courier.helper.ui.theme.Green
import com.courier.helper.ui.toNSData
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.PathDirection
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.TextLine
import org.jetbrains.skia.Typeface
import platform.UIKit.UIImage

/**
 * 地图标记图片（iOS，用 Skia 画；样子和安卓的 MarkerBitmaps 一样）。
 * [scale] 屏幕倍数（1 点多少像素），尺寸按「点」写，画的时候乘上倍数，图片才清楚。
 */
internal class MarkerImages(private val scale: Float) {
  private fun dp(v: Float) = v * scale

  private val bold: Typeface? by lazy { FontMgr.default.matchFamilyStyle("PingFang SC", FontStyle.BOLD) ?: FontMgr.default.matchFamilyStyle(null, FontStyle.BOLD) }
  private val regular: Typeface? by lazy { FontMgr.default.matchFamilyStyle("PingFang SC", FontStyle.NORMAL) ?: FontMgr.default.matchFamilyStyle(null, FontStyle.NORMAL) }

  fun image(icon: MarkerIcon): UIImage? =
      when (icon) {
        is MarkerIcon.Pin -> pin(icon.text, icon.color, icon.done, icon.outline)
        is MarkerIcon.Arrow -> arrow(icon.color, icon.outline)
        MarkerIcon.Me -> me()
        is MarkerIcon.Bubble -> bubble(icon.value, icon.unit, icon.label, icon.accent)
      }

  private fun render(w: Int, h: Int, draw: Canvas.() -> Unit): UIImage? {
    val surface = Surface.makeRasterN32Premul(w, h)
    surface.canvas.draw()
    val png = surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)?.bytes ?: return null
    return UIImage.imageWithData(png.toNSData(), scale.toDouble())
  }

  private fun fill(c: Color) = Paint().apply {
    isAntiAlias = true
    color = c.toArgb()
  }

  private fun fill(argb: Int) = Paint().apply {
    isAntiAlias = true
    color = argb
  }

  /** 文字居中画在 (cx, cy)（cy 是文字竖直中线） */
  private fun Canvas.centerText(text: String, cx: Float, cy: Float, font: Font, paint: Paint) {
    val line = TextLine.make(text, font)
    drawTextLine(line, cx - line.width / 2, cy - (line.ascent + line.descent) / 2, paint)
  }

  /** 带序号的水滴形标记，锚点在底部尖端 */
  private fun pin(text: String, color: Color, done: Boolean, outline: Boolean): UIImage? {
    val w = dp(40f).toInt()
    val h = dp(50f).toInt()
    return render(w, h) {
      val r = dp(15f)
      val cx = w / 2f
      val cy = dp(20f)
      // 投影
      drawOval(Rect(cx - dp(5f), h - dp(4f), cx + dp(5f), h.toFloat()), fill(0x33000000))
      val path = PathBuilder().apply {
        addCircle(cx, cy, r, PathDirection.CLOCKWISE)
        moveTo(cx - r * 0.62f, cy + r * 0.78f)
        lineTo(cx, h - dp(3f))
        lineTo(cx + r * 0.62f, cy + r * 0.78f)
        closePath()
      }.detach()
      if (outline) {
        drawPath(path, fill(Color.White).apply {
          mode = PaintMode.STROKE
          strokeJoin = PaintStrokeJoin.ROUND
          strokeWidth = dp(3f)
        })
      }
      drawPath(path, fill(color))
      centerText(text, cx, cy, Font(bold, dp(if (text.length > 2) 11f else 15f)), fill(Color.White))
      if (done) {
        val bx = cx + r * 0.78f
        val by = cy - r * 0.78f
        val br = dp(7f)
        drawCircle(bx, by, br, fill(Color.White))
        drawCircle(bx, by, br - dp(1.5f), fill(Green))
        val tick = PathBuilder().apply {
          moveTo(bx - br * 0.45f, by)
          lineTo(bx - br * 0.1f, by + br * 0.35f)
          lineTo(bx + br * 0.45f, by - br * 0.3f)
        }.detach()
        drawPath(tick, fill(Color.White).apply {
          mode = PaintMode.STROKE
          strokeWidth = dp(1.6f)
          strokeCap = PaintStrokeCap.ROUND
        })
      }
    }
  }

  /** 路线方向箭头（朝上画），锚点在中心 */
  private fun arrow(color: Color, outline: Color?): UIImage? {
    val pad = if (outline != null) dp(2f) else 0f
    val a = dp(if (outline != null) 18f else 16f)
    val s = (a + pad * 2).toInt()
    return render(s, s) {
      val path = PathBuilder().apply {
        moveTo(pad + a / 2f, pad)
        lineTo(pad + a, pad + a)
        lineTo(pad + a / 2f, pad + a * 0.7f)
        lineTo(pad, pad + a)
        closePath()
      }.detach()
      if (outline != null) {
        drawPath(path, fill(outline).apply {
          mode = PaintMode.STROKE
          strokeJoin = PaintStrokeJoin.ROUND
          strokeWidth = pad * 2
        })
      }
      drawPath(path, fill(color))
    }
  }

  /** 我的位置：蓝色圆点 + 白边，锚点在中心 */
  private fun me(): UIImage? {
    val s = dp(26f).toInt()
    return render(s, s) {
      drawCircle(s / 2f, s / 2f, s / 2f, fill(0x333482FF))
      drawCircle(s / 2f, s / 2f, dp(8f), fill(Color.White))
      drawCircle(s / 2f, s / 2f, dp(6f), fill(0xFF3482FF.toInt()))
    }
  }

  /** 距离气泡「3.1 公里 | 送货地」，锚点在底部中间 */
  private fun bubble(value: String, unit: String, label: String, accent: Color): UIImage? {
    val fv = Font(bold, dp(16f))
    val fu = Font(regular, dp(10f))
    val fl = Font(regular, dp(13f))
    val lv = TextLine.make(value, fv)
    val lu = TextLine.make(unit, fu)
    val ll = TextLine.make(label, fl)
    val pad = dp(12f)
    val left = maxOf(lv.width, lu.width)
    val w = (pad + left + pad + ll.width + pad).toInt()
    val bh = dp(44f)
    val h = (bh + dp(8f)).toInt()
    return render(w, h) {
      val bg = fill(Color.White)
      val shadow = fill(0x33000000).apply { maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, dp(3f) / 2) }
      drawRRect(RRect.makeLTRB(dp(2f), dp(3f), w - dp(2f), bh + dp(1f), bh / 2), shadow)
      drawRRect(RRect.makeLTRB(dp(2f), dp(2f), w - dp(2f), bh, bh / 2), bg)
      drawPath(PathBuilder().apply {
        moveTo(w / 2f - dp(7f), bh - 1)
        lineTo(w / 2f, h.toFloat() - 1)
        lineTo(w / 2f + dp(7f), bh - 1)
        closePath()
      }.detach(), bg)
      val lx = pad + left / 2
      drawTextLine(lv, lx - lv.width / 2, bh * 0.5f, fill(accent))
      drawTextLine(lu, lx - lu.width / 2, bh * 0.5f + dp(12f), fill(accent))
      drawLine(pad + left + pad / 2, bh * 0.28f, pad + left + pad / 2, bh * 0.72f, fill(0xFFDDDDDD.toInt()))
      drawTextLine(ll, pad + left + pad, bh / 2 - (ll.ascent + ll.descent) / 2, fill(0xFF333333.toInt()))
    }
  }
}
