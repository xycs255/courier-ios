package com.courier.helper.logic

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * 扫码时判断面单有没有对准，对准并拿稳了才自动拍照识别。
 *
 * 只看条码在画面里的样子（坐标已按画面方向摆正，0~1 之外的单位是像素）：
 * - 歪了：条码上边和水平线的夹角超过 [maxTiltDeg]（倒着拿 180° 也算正）；
 * - 太小 / 太大：条码宽度占画面宽度的比例不在 [minWidth]~[maxWidth]（整张面单要在框里）；
 * - 偏了：条码中心不在画面中间区域；
 * - 都没问题后，同一个条码基本不动保持 [holdMs] 毫秒（至少 [holdFrames] 帧）才拍。
 */
class ScanAim(
    val maxTiltDeg: Double = 10.0,
    val minWidth: Double = 0.30,
    val maxWidth: Double = 0.85,
    val holdMs: Long = 500,
    val holdFrames: Int = 3,
    /** 拿稳的判定：中心移动不超过画面宽度的这个比例 */
    val maxDrift: Double = 0.04,
) {
  enum class Problem(val hint: String) {
    TILTED("面单歪了，请摆正"),
    TOO_SMALL("靠近一点"),
    TOO_LARGE("离远一点，让整张面单进框"),
    OFF_CENTER("把面单移到框中间"),
  }

  sealed interface Verdict {
    /** 没对准：提示怎么调 */
    data class Adjust(val problem: Problem) : Verdict

    /** 对准了，正在等拿稳（0~1） */
    data class Hold(val progress: Float) : Verdict

    /** 可以拍了 */
    data object Go : Verdict
  }

  data class Pt(val x: Double, val y: Double)

  private var code: String? = null
  private var since = 0L
  private var frames = 0
  private var anchor: Pt? = null

  fun reset() {
    code = null
    frames = 0
    anchor = null
  }

  /** 条码四个角（左上、右上、右下、左下），画面宽 [w]、高 [h]，当前时间 [now] */
  fun judge(value: String, corners: List<Pt>, w: Int, h: Int, now: Long): Verdict {
    if (corners.size < 4 || w <= 0 || h <= 0) return Verdict.Adjust(Problem.OFF_CENTER).also { reset() }
    problemOf(corners, w, h)?.let {
      reset()
      return Verdict.Adjust(it)
    }
    val c = Pt(corners.sumOf { it.x } / 4, corners.sumOf { it.y } / 4)
    val a = anchor
    if (value != code || a == null || hypot(c.x - a.x, c.y - a.y) > maxDrift * w) {
      // 换了一件或者手在动：重新计时
      code = value
      since = now
      frames = 1
      anchor = c
      return Verdict.Hold(0f)
    }
    frames++
    val held = now - since
    if (held >= holdMs && frames >= holdFrames) {
      reset()
      return Verdict.Go
    }
    return Verdict.Hold((held.toFloat() / holdMs).coerceIn(0f, 0.99f))
  }

  fun problemOf(corners: List<Pt>, w: Int, h: Int): Problem? {
    val (tl, tr) = corners[0] to corners[1]
    // 条码上边的倾斜角，按 180° 取模（倒着拿也算正）
    var deg = deg(atan2(tr.y - tl.y, tr.x - tl.x))
    deg = ((deg % 180) + 180) % 180
    val tilt = minOf(deg, 180 - deg)
    if (tilt > maxTiltDeg) return Problem.TILTED
    val xs = corners.map { it.x }
    val ys = corners.map { it.y }
    val width = (xs.max() - xs.min()) / w
    if (width < minWidth) return Problem.TOO_SMALL
    if (width > maxWidth) return Problem.TOO_LARGE
    val cx = xs.average() / w
    val cy = ys.average() / h
    if (abs(cx - 0.5) > 0.2 || cy < 0.1 || cy > 0.9) return Problem.OFF_CENTER
    return null
  }
}

private fun rad(d: Double): Double = d * kotlin.math.PI / 180

private fun deg(r: Double): Double = r * 180 / kotlin.math.PI
