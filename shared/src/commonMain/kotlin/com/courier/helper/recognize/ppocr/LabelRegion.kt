package com.courier.helper.recognize.ppocr

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 只留面单上的文字：照片里常有面单以外的字——快递袋上印的「网购退货 8 元起」和注意事项、手写的号码、
 * 「今日水印」这类相机水印（时间、天气、地点，地点像地址，最容易被当成收件地址）。
 *
 * 做法（不靠颜色：白面单常贴在白色快递袋上）：
 * 1. 去掉照片上下边缘的水印块（今日水印 / 相机真实可验 / 防伪码 / 日期 / 星期 / 天气，至少两行）；
 * 2. 以面单上一定有的行为种子：运单号、收件人电话（含打码的 1*6688）、带省市区或门牌的地址；
 *    取种子里挨得最近的一群（另一张面单、袋子上的字离得远）；
 * 3. 按种子的方向把面单「摆正」：方向一致、字号相近的行，横向落在种子的左右范围内、
 *    纵向和已选的行挨着，才算面单上的（面单上各行左边齐，袋子上的字在面单外面）。
 *
 * 认不出面单（种子不到两行）或者筛完剩得太少时，只去掉水印、其余照旧，保证不会把面单内容丢掉。
 */
object LabelRegion {
  private val WAYBILL = Regex("""(SF|JD|YT|ZT|JT|ZTO|YTO|STO)\s?\d[\d\s]{9,}|^\d{3}\s?\d{3}\s?\d{3}\s?\d{3,4}$""")
  private val PHONE = Regex("""1[3-9]\d{9}|1\*{2,}\d{2,4}|\d{3}\*{2,4}\d{4}|\*{3,}\d{4}""")
  private val ADDRESS = Regex("""(省|市).{0,8}(区|县|市)|(路|街|道|巷|村).{0,8}号""")
  private val WATERMARK =
      Regex("""今日水印|相机真实|防伪[A-Z0-9]|星期[一二三四五六日天]|\d{4}-\d{1,2}-\d{1,2}|^\d{1,2}:\d{2}\|?$|[多晴阴雨云]+\s?-?\d+\s?°?[C℃]|水印""")

  /** 方向相差多少度以内算同一张面单上的字 */
  private const val MAX_ANGLE = 15f

  fun keep(lines: List<OcrLine>, width: Int, height: Int): List<OcrLine> {
    if (lines.size < 3) return lines
    val noMark = lines - watermark(lines, height).toSet()
    val seeds0 = noMark.filter { WAYBILL.containsMatchIn(it.text) || PHONE.containsMatchIn(it.text) || ADDRESS.containsMatchIn(it.text) }
    if (seeds0.size < 2) return noMark
    val angle = seeds0.map { it.angle }.sorted()[seeds0.size / 2]
    val sameDir = seeds0.filter { angleDiff(it.angle, angle) <= MAX_ANGLE }
    if (sameDir.size < 2) return noMark
    val h = median(sameDir.map { it.lineHeight })
    val seeds = mainCluster(sameDir, 8 * h)
    if (seeds.size < 2) return noMark

    // 摆正后的外接矩形
    val c = cos(-angle * kotlin.math.PI / 180).toFloat()
    val s = sin(-angle * kotlin.math.PI / 180).toFloat()
    fun rect(l: OcrLine): FloatArray {
      var x0 = Float.MAX_VALUE
      var y0 = Float.MAX_VALUE
      var x1 = -Float.MAX_VALUE
      var y1 = -Float.MAX_VALUE
      for (k in 0 until 4) {
        val x = l.box[k * 2]
        val y = l.box[k * 2 + 1]
        val rx = x * c - y * s
        val ry = x * s + y * c
        x0 = minOf(x0, rx)
        y0 = minOf(y0, ry)
        x1 = maxOf(x1, rx)
        y1 = maxOf(y1, ry)
      }
      return floatArrayOf(x0, y0, x1, y1)
    }
    val rects = noMark.associateWith(::rect)
    val left = seeds.minOf { rects.getValue(it)[0] } - 0.8f * h
    val right = seeds.maxOf { rects.getValue(it)[2] } + 0.8f * h
    fun insideX(r: FloatArray): Boolean {
      val w = maxOf(r[2] - r[0], 1f)
      return (minOf(r[2], right) - maxOf(r[0], left)).coerceAtLeast(0f) / w >= 0.8f
    }
    val candidates = noMark.filter { angleDiff(it.angle, angle) <= MAX_ANGLE && it.lineHeight in 0.4f * h..3.5f * h && insideX(rects.getValue(it)) }
    val kept = seeds.toMutableSet()
    while (true) {
      val top = kept.minOf { rects.getValue(it)[1] }
      val bottom = kept.maxOf { rects.getValue(it)[3] }
      val add = candidates.filter { it !in kept && rects.getValue(it)[1] <= bottom + 1.6f * h && rects.getValue(it)[3] >= top - 1.6f * h }
      if (add.isEmpty()) break
      kept += add
    }
    // 剩得太少（认错了面单）：不筛
    if (kept.size < 3) return noMark
    return noMark.filter { it in kept }
  }

  /** 照片上下边缘的相机水印块（至少两行像水印的字），连同块里的地点一起去掉 */
  internal fun watermark(lines: List<OcrLine>, height: Int): List<OcrLine> {
    val looks = lines.filter { WATERMARK.containsMatchIn(it.text) }
    // 上边缘、下边缘分开算（面单上的打印时间不能和下面的水印连成一块）
    return block(looks.filter { it.centerY > height * 0.7f }, lines) + block(looks.filter { it.centerY < height * 0.25f }, lines)
  }

  private fun block(marks: List<OcrLine>, lines: List<OcrLine>): List<OcrLine> {
    if (marks.size < 2) return emptyList()
    val m = marks.maxOf { it.lineHeight } * 0.8f
    val xs = marks.flatMap { l -> listOf(l.box[0], l.box[2], l.box[4], l.box[6]) }
    val ys = marks.flatMap { l -> listOf(l.box[1], l.box[3], l.box[5], l.box[7]) }
    val x0 = xs.min() - m
    val x1 = xs.max() + m * 6
    val y0 = ys.min() - m
    val y1 = ys.max() + m
    return lines.filter { it.centerX in x0..x1 && it.centerY in y0..y1 }
  }

  /** 两两相距不超过 [gap] 的连成一群，取最大的一群 */
  private fun mainCluster(lines: List<OcrLine>, gap: Float): List<OcrLine> {
    val groups = mutableListOf<MutableList<OcrLine>>()
    for (l in lines) {
      val near = groups.filter { g -> g.any { hypot(it.centerX - l.centerX, it.centerY - l.centerY) <= gap } }
      val merged = mutableListOf(l)
      near.forEach {
        merged += it
        groups.remove(it)
      }
      groups += merged
    }
    return groups.maxByOrNull { it.size }.orEmpty()
  }

  private fun angleDiff(a: Float, b: Float): Float = abs(((a - b + 540f) % 360f) - 180f)

  private fun median(v: List<Float>): Float = v.sorted()[v.size / 2]
}
