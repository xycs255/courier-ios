package com.courier.helper.recognize.ppocr

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 把识别出的文字行排成阅读顺序。面单常被斜着、横着甚至倒着拍：
 * 取各行阅读方向的中位数作为主方向，丢掉方向明显不同的行（如顺丰面单两侧竖印的运单号、
 * 背景上倒着的文字），再沿「下一行」方向（主方向顺时针转 90°）分行，行内沿主方向排序。
 */
object ReadingOrder {
  private const val ANGLE_TOLERANCE = 35f

  /** 两个角度的夹角（0~180） */
  fun angleDiff(a: Float, b: Float): Float {
    val d = ((a - b) % 360 + 540) % 360 - 180
    return abs(d)
  }

  /** 角度中位数（在主方向附近展开，避免 -179 与 179 被当作相差很远） */
  private fun dominantAngle(lines: List<OcrLine>): Float {
    // 先按 90° 分桶投票，再在得票最多的方向附近取中位数
    val buckets = lines.groupBy { (((it.angle + 45 + 360) % 360) / 90).toInt() % 4 }
    val main = buckets.maxBy { (_, v) -> v.sumOf { it.text.length } }.value
    val ref = main.first().angle
    val unwrapped = main.map { ref + ((it.angle - ref + 540) % 360 - 180) }.sorted()
    return unwrapped[unwrapped.size / 2]
  }

  /**
   * 排阅读顺序。照片里可能有几个方向的文字（面单正着、信封上的说明转了 90°）：
   * 每个方向各排一组，文字最多的一组在前，其余成组接在后面（不再丢掉——面单本身有时反而不是最多的那组）。
   * 零散的一两行（面单侧边竖印的运单号等）仍然丢掉。
   */
  fun order(all: List<OcrLine>): List<OcrLine> {
    if (all.isEmpty()) return emptyList()
    val groups = mutableListOf<List<OcrLine>>()
    var rest = all
    while (rest.isNotEmpty()) {
      val angle = dominantAngle(rest)
      val (g, others) = rest.partition { angleDiff(it.angle, angle) < ANGLE_TOLERANCE }
      if (g.isEmpty()) break
      groups += orderGroup(g, angle)
      rest = others
    }
    val primary = groups.first()
    val extra = groups.drop(1).filter { g -> g.size >= 3 && g.sumOf { it.text.length } >= 12 }
    return primary + extra.flatten()
  }

  /** 一组同方向的文字：沿「下一行」方向分行，行内沿阅读方向排序 */
  private fun orderGroup(lines: List<OcrLine>, angle: Float): List<OcrLine> {
    val rad = rad(angle.toDouble())
    val rx = cos(rad)
    val ry = sin(rad)
    // 屏幕坐标 y 向下：下一行方向 = 阅读方向顺时针转 90° = (-sin, cos)
    val nx = -ry
    val ny = rx
    val tol = lines.map { it.lineHeight.toDouble() }.sorted()[lines.size / 2] * 0.5
    data class P(val line: OcrLine, val across: Double, val along: Double)
    val ps = lines.map { l -> P(l, l.centerX * nx + l.centerY * ny, l.centerX * rx + l.centerY * ry) }.sortedBy { it.across }
    // 相邻行在「下一行」方向上相差不到半个行高的，视为同一行
    val rows = mutableListOf<MutableList<P>>()
    for (p in ps) {
      val last = rows.lastOrNull()
      if (last != null && p.across - last.first().across < tol) last += p else rows += mutableListOf(p)
    }
    return rows.flatMap { row -> row.sortedBy { it.along }.map { it.line } }
  }
}

private fun rad(d: Double): Double = d * kotlin.math.PI / 180

private fun deg(r: Double): Double = r * 180 / kotlin.math.PI
