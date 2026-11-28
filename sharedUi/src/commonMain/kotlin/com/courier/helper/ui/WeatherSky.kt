package com.courier.helper.ui

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.courier.helper.logic.Weather
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * 首页顶部的动态天气背景（样稿 ㊻–㊿）：渐变天空 + 太阳 / 云 / 雨 / 闪电 / 风 / 热浪 / 雪 / 雾，最下面渐隐到 [bottom]。
 * 动作都慢、幅度小；[animate] 为 false 时停在一帧静止画面。只在页面前台时动，最多 30 帧。
 * 坐标按样稿（dp，从右边算起），和 scratchpad 的 SVG 样稿一致。
 */
@Composable
fun WeatherSky(
    kind: Weather.Kind,
    bottom: Color,
    animate: Boolean,
    modifier: Modifier = Modifier,
    sparse: Boolean = false,
    /** 不动时停在第几秒（测试逐帧出图用） */
    still: Float = STILL_T,
) {
  val dark = isDark()
  val time = remember { mutableFloatStateOf(still) }
  if (!animate) time.floatValue = still
  if (animate) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
      lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        val base = time.floatValue
        var start = -1L
        var last = 0L
        // 无限动画：测试框架会自动暂停这类帧循环，不会卡住等待
        while (true) {
          withInfiniteAnimationFrameNanos { n ->
            if (start < 0) start = n
            if (n - last >= FRAME_NS) {
              last = n
              time.floatValue = base + (n - start) / 1e9f
            }
          }
        }
      }
    }
  }
  val colors = skyColors(kind, dark)
  // 光晕、云会画出边界：裁掉，不压到下面的列表上
  Canvas(modifier.clipToBounds().clearAndSetSemantics {}) {
    val t = time.floatValue
    drawRect(Brush.verticalGradient(0f to colors.first, 0.62f to colors.second, 1f to bottom))
    Scene(this, kind, dark, t, sparse).draw()
  }
}

/** 静止时停的那一帧（太阳、云在中间，雨丝分布均匀） */
internal const val STILL_T = 1.3f

private const val FRAME_NS = 33_000_000L

private fun skyColors(kind: Weather.Kind, dark: Boolean): Pair<Color, Color> {
  fun c(l1: Long, l2: Long, d1: Long, d2: Long) = if (dark) Color(d1) to Color(d2) else Color(l1) to Color(l2)
  return when (kind) {
    Weather.Kind.SUNNY -> c(0xFFCFE5FF, 0xFFEAF3FF, 0xFF1C2B44, 0xFF151C28)
    Weather.Kind.CLOUDY -> c(0xFFDCE4EE, 0xFFEEF2F6, 0xFF202A38, 0xFF161B23)
    Weather.Kind.OVERCAST, Weather.Kind.FOG -> c(0xFFD5DAE1, 0xFFECEEF1, 0xFF22262D, 0xFF17191E)
    Weather.Kind.RAIN -> c(0xFFC9D6E4, 0xFFE6ECF3, 0xFF18263A, 0xFF131A25)
    Weather.Kind.STORM -> c(0xFFC3C8DA, 0xFFE4E6EF, 0xFF1E1E36, 0xFF15151F)
    Weather.Kind.WIND -> c(0xFFD6E6EA, 0xFFEDF4F6, 0xFF1B2B30, 0xFF141B1E)
    Weather.Kind.HOT -> c(0xFFFFE1C2, 0xFFFFF3E6, 0xFF3A2417, 0xFF1D1712)
    Weather.Kind.COLD, Weather.Kind.SNOW -> c(0xFFDCEBFA, 0xFFF1F7FD, 0xFF1A2838, 0xFF141B24)
  }
}

private fun frac(x: Float) = x - floor(x)

/** 0→1→0 来回（ease-in-out），一个来回 2×[period] 秒；[reverse] 反着走 */
private fun alt(t: Float, period: Float, reverse: Boolean = false): Float {
  val p = frac(t / (2 * period)) * 2
  var x = if (p < 1) p else 2 - p
  if (reverse) x = 1 - x
  return x * x * (3 - 2 * x)
}

private fun smooth(x: Float): Float {
  val c = x.coerceIn(0f, 1f)
  return c * c * (3 - 2 * c)
}

/** 关键帧线性插值：[keys] 是 (进度, 值) */
private fun keyframes(p: Float, vararg keys: Pair<Float, Float>): Float {
  if (p <= keys.first().first) return keys.first().second
  for (i in 1 until keys.size) {
    val (p1, v1) = keys[i]
    val (p0, v0) = keys[i - 1]
    if (p <= p1) return if (p1 == p0) v1 else v0 + (v1 - v0) * (p - p0) / (p1 - p0)
  }
  return keys.last().second
}

private class Scene(val s: DrawScope, val kind: Weather.Kind, val dark: Boolean, val t: Float, val sparse: Boolean) {
  val dp = s.density
  val W = s.size.width / dp
  val H = s.size.height / dp

  fun o(x: Float, y: Float) = Offset(x * dp, y * dp)

  /** 粒子在顶部下半段渐隐，不挡日期切换那一行的字（顶部收起时高度不够，不做） */
  fun fade(y: Float): Float = if (H < 200) 1f else 1f - smooth((y / H - 0.5f) / 0.32f)

  fun draw() {
    when (kind) {
      Weather.Kind.SUNNY -> {
        sun(W - 130, 30f, 20f, Color(0xFFFFC24A), rays = true)
        cloud(W - 120, 104f, 0.6f)
      }
      Weather.Kind.HOT -> {
        sun(W - 130, 30f, 20f, Color(0xFFFF8A3D), rays = false)
        haze()
      }
      Weather.Kind.CLOUDY -> {
        s.drawCircle(Color(0xFFFFC24A).copy(alpha = if (dark) 0.35f else 0.6f), 18 * dp * (1 + 0.08f * alt(t, 4f)), o(W - 120, 30f))
        cloud(W - 170, 34f, 1.1f)
        cloud(W - 300, 80f, 0.7f, reverse = true)
      }
      Weather.Kind.OVERCAST -> {
        cloud(W - 180, 22f, 1.3f, if (dark) Color(0xFF2E343E) else Color(0xFFC4CBD5), 0.8f)
        cloud(W - 320, 70f, 0.9f, if (dark) Color(0xFF2A3038) else Color(0xFFCDD3DB), 0.7f, reverse = true)
      }
      Weather.Kind.FOG -> {
        cloud(W - 180, 14f, 1.1f, if (dark) Color(0xFF2E343E) else Color(0xFFC4CBD5), 0.6f)
        fog()
      }
      Weather.Kind.RAIN, Weather.Kind.STORM -> {
        val storm = kind == Weather.Kind.STORM
        if (storm) flash()
        val cf = if (dark) Color(0xFF2A3546) else Color(0xFFAEB9C8)
        cloud(W - 250, 6f, 1.0f, cf, 0.85f)
        cloud(W - 150, 92f, 0.8f, cf, 0.6f, reverse = true)
        rain()
        if (storm) bolt()
      }
      Weather.Kind.WIND -> wind()
      Weather.Kind.COLD, Weather.Kind.SNOW -> snow()
    }
  }

  fun cloud(x: Float, y: Float, sc: Float, fill: Color = if (dark) Color(0xFF2C3646) else Color.White, alpha: Float = if (dark) 0.55f else 0.75f, reverse: Boolean = false) {
    val dx = -18 + 36 * alt(t, if (reverse) 20f else 14f, reverse)
    val c = fill.copy(alpha = alpha)
    val bx = x + dx
    // 三块叠在一起会叠出深色：先画成一个形状
    val p =
        Path().apply {
          addOval(androidx.compose.ui.geometry.Rect(o(bx, y + 12 * sc), Size(80 * sc * dp, 36 * sc * dp)))
          addOval(androidx.compose.ui.geometry.Rect(o(bx + 28 * sc, y + 20 * sc), 16 * sc * dp))
          addOval(androidx.compose.ui.geometry.Rect(o(bx + 54 * sc, y + 16 * sc), 20 * sc * dp))
        }
    s.drawPath(p, c)
  }

  fun sun(cx: Float, cy: Float, r: Float, col: Color, rays: Boolean) {
    val a = alt(t, 4f)
    val glowR = 110 * (0.92f + 0.18f * a) * dp
    s.drawCircle(
        Brush.radialGradient(listOf(col.copy(alpha = (if (dark) 0.35f else 0.55f) * (0.8f + 0.2f * a)), col.copy(alpha = 0f)), o(cx, cy), glowR), glowR, o(cx, cy))
    if (rays) {
      s.rotate(t * 9f, o(cx, cy)) {
        for (k in 0 until 12) {
          val ang = k * PI.toFloat() / 6
          val a0 = Offset((cx + (r + 8) * sin(ang)) * dp, (cy - (r + 8) * cos(ang)) * dp)
          val a1 = Offset((cx + (r + 18) * sin(ang)) * dp, (cy - (r + 18) * cos(ang)) * dp)
          drawLine(col.copy(alpha = if (dark) 0.3f else 0.45f), a0, a1, 3 * dp, StrokeCap.Round)
        }
      }
    }
    s.drawCircle(col.copy(alpha = if (dark) 0.6f else 0.85f), r * dp * (1 + 0.08f * a), o(cx, cy))
  }

  fun rain() {
    val streak = if (dark) Color(0xFF7FA6D6) else Color(0xFF5F7FA6)
    val n = if (sparse) 11 else 22
    for (i in 0 until n) {
      val x = W - 15 - (i * 29) % 190
      val y = 96f + (i * 41) % 70 - (if (H < 200) 50 else 0)
      val dur = 0.7f + (i % 3) * 0.08f
      val p = frac((t + (i * 0.137f) % 0.8f) / dur)
      val x0 = x - 15 * p
      val y0 = y - 44 + 88 * p
      val env = keyframes(p, 0f to 0f, 0.15f to 1f, 0.85f to 1f, 1f to 0f)
      val alpha = 0.8f * env * fade(y0 + 8)
      if (alpha <= 0.01f) continue
      s.drawLine(streak.copy(alpha = alpha), o(x0, y0), o(x0 - 6, y0 + 16), 2 * dp, StrokeCap.Round)
    }
  }

  fun flash() {
    val p = frac(t / 7f)
    val a = keyframes(p, 0f to 0f, 0.9f to 0f, 0.91f to 0.55f, 0.925f to 0f, 0.94f to 0.35f, 0.96f to 0f)
    if (a > 0f) s.drawRect(Color.White.copy(alpha = a * if (dark) 0.5f else 1f))
  }

  fun bolt() {
    val p = frac(t / 7f)
    val a = keyframes(p, 0f to 0f, 0.9f to 0f, 0.91f to 1f, 0.95f to 1f, 0.97f to 0f)
    if (a <= 0f) return
    val x = W - 110
    val path =
        Path().apply {
          moveTo(x * dp, 66 * dp)
          relativeLineTo(-14 * dp, 30 * dp)
          relativeLineTo(12 * dp, 0f)
          relativeLineTo(-10 * dp, 26 * dp)
          relativeLineTo(26 * dp, -36 * dp)
          relativeLineTo(-12 * dp, 0f)
          relativeLineTo(10 * dp, -20 * dp)
          close()
        }
    s.drawPath(path, Color(0xFFFFD54A).copy(alpha = a * if (dark) 0.7f else 0.8f))
  }

  /** 波浪线：起点 + [n] 段，每段宽 [seg]、起伏 [amp]（二次贝塞尔，后一段的控制点是前一段的镜像） */
  fun wave(x: Float, y: Float, seg: Float, amp: Float, n: Int): Path =
      Path().apply {
        moveTo(x * dp, y * dp)
        for (k in 0 until n) relativeQuadraticTo(seg / 2 * dp, (if (k % 2 == 0) -amp else amp) * dp, seg * dp, 0f)
      }

  fun wind() {
    val sc = if (dark) Color(0xFF5E8791) else Color(0xFF7FA3AE)
    val lines = listOf(0f to 50f, 40f to 84f, -20f to 118f, 60f to 140f)
    lines.forEachIndexed { i, (dx, y) ->
      val path = wave(W - 330 + dx, y, 120f, 14f, 3)
      val m = PathMeasure().apply { setPath(path, false) }
      val len = m.length
      val ph = smooth(frac((t + i * 0.7f) / 2.8f))
      val off = 128 * (1 - ph)
      for (start in listOf(128 - off, -off)) {
        val a = (start / 100f).coerceIn(0f, 1f) * len
        val b = ((start + 28) / 100f).coerceIn(0f, 1f) * len
        if (b - a < 1f) continue
        val seg = Path()
        m.getSegment(a, b, seg, true)
        s.drawPath(seg, sc.copy(alpha = 0.65f), style = Stroke(3 * dp, cap = StrokeCap.Round))
      }
    }
  }

  fun haze() {
    val hc = if (dark) Color(0xFFFF9452) else Color(0xFFE8590C)
    val pts = listOf(W - 230 to 120f, W - 150 to 100f, W - 80 to 130f, W - 300 to 96f, W - 190 to 150f, W - 110 to 160f)
    pts.forEachIndexed { i, (x, y) ->
      val p = frac((t + i * 0.8f) / 3.2f)
      val e = 0.5f - 0.5f * cos(2 * PI.toFloat() * p)
      val dy = 14 - 36 * e
      val a = 0.5f * sin(PI.toFloat() * p)
      s.drawPath(wave(x, y + dy - (if (H < 200) 40 else 0), 20f, 7f, 3), hc.copy(alpha = a), style = Stroke(2.2f * dp, cap = StrokeCap.Round))
    }
  }

  fun snow() {
    val sf = if (dark) Color(0xFF6E95BF) else Color(0xFF8DB3D9)
    val pts = listOf(W - 50 to 10f, W - 120 to 30f, W - 200 to 0f, W - 90 to 50f, W - 260 to 20f, W - 160 to 60f, W - 30 to 40f, W - 230 to 55f)
    val n = if (sparse) 5 else pts.size
    pts.take(n).forEachIndexed { i, (x, y) ->
      val p = frac((t + i * 0.9f) / 7f)
      val dx = if (p < 0.5f) 10 * (p / 0.5f) else 10 - 14 * ((p - 0.5f) / 0.5f)
      val dy = if (p < 0.5f) -30 + 70 * (p / 0.5f) else 40 + 70 * ((p - 0.5f) / 0.5f)
      val cx = x + dx
      val cy = y + dy
      val a = keyframes(p, 0f to 0f, 0.1f to 1f, 0.9f to 1f, 1f to 0f) * fade(cy) * 0.9f
      if (a <= 0.01f) return@forEachIndexed
      val c = sf.copy(alpha = a)
      s.drawLine(c, o(cx, cy - 6), o(cx, cy + 6), 2 * dp, StrokeCap.Round)
      s.drawLine(c, o(cx - 5, cy - 3), o(cx + 5, cy + 3), 2 * dp, StrokeCap.Round)
      s.drawLine(c, o(cx - 5, cy + 3), o(cx + 5, cy - 3), 2 * dp, StrokeCap.Round)
    }
  }

  fun fog() {
    val fc = if (dark) Color(0xFF8A929E) else Color(0xFF9AA3AE)
    listOf(Triple(60f, 16f, 0f), Triple(92f, 22f, 40f), Triple(124f, 28f, -30f)).forEach { (y, period, x0) ->
      val dx = -24 + 48 * alt(t, period)
      if (H < 200 && y > 110) return@forEach
      s.drawRoundRect(fc.copy(alpha = 0.3f * fade(y)), o(W - 260 + x0 + dx, y), Size(220 * dp, 10 * dp), CornerRadius(5 * dp))
    }
  }
}
