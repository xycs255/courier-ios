package com.courier.helper.recognize.ppocr

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * DB（可微分二值化）文字检测后处理，对照 PaddleOCR / RapidOCR 的 DBPostProcess 用纯 Kotlin 实现，
 * 不依赖 OpenCV：二值化 → 2x2 膨胀 → 连通区域 → 最小外接矩形 → 框内平均得分过滤 → 外扩（unclip）。
 */
object DbPostProcess {
  const val THRESH = 0.3f
  const val BOX_THRESH = 0.5f
  const val UNCLIP_RATIO = 1.6f
  private const val MIN_SIZE = 3f
  private const val MAX_CANDIDATES = 1000

  /** 旋转矩形的 4 个角点（x0,y0,…,x3,y3）和短边长度 */
  class Rect(val pts: FloatArray, val shortSide: Float)

  /**
   * @param prob 概率图（h × w）
   * @return 原图坐标下的四边形框（左上、右上、右下、左下）
   */
  fun boxes(prob: FloatArray, w: Int, h: Int, srcW: Int, srcH: Int): List<FloatArray> {
    // 二值化 + 2x2 膨胀（OpenCV 2x2 核的锚点在 (1,1)：取左上方 2x2 邻域的最大值）
    val bin = BooleanArray(w * h) { prob[it] > THRESH }
    val mask = BooleanArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
      mask[y * w + x] =
          bin[y * w + x] || (x > 0 && bin[y * w + x - 1]) || (y > 0 && bin[(y - 1) * w + x]) || (x > 0 && y > 0 && bin[(y - 1) * w + x - 1])
    }
    val result = mutableListOf<FloatArray>()
    var count = 0
    for (points in components(mask, w, h)) {
      if (count++ >= MAX_CANDIDATES) break
      val r = miniBox(hull(points)) ?: continue
      if (r.shortSide < MIN_SIZE) continue
      if (scoreFast(prob, w, h, r.pts) < BOX_THRESH) continue
      val ex = miniBox(hull(unclip(r.pts))) ?: continue
      if (ex.shortSide < MIN_SIZE + 2) continue
      val box = FloatArray(8)
      for (i in 0 until 4) {
        box[2 * i] = (ex.pts[2 * i] / w * srcW).roundToInt().toFloat().coerceIn(0f, srcW.toFloat())
        box[2 * i + 1] = (ex.pts[2 * i + 1] / h * srcH).roundToInt().toFloat().coerceIn(0f, srcH.toFloat())
      }
      val ordered = orderClockwise(box)
      for (i in 0 until 4) {
        ordered[2 * i] = ordered[2 * i].coerceIn(0f, (srcW - 1).toFloat()).toInt().toFloat()
        ordered[2 * i + 1] = ordered[2 * i + 1].coerceIn(0f, (srcH - 1).toFloat()).toInt().toFloat()
      }
      val rw = hypot(ordered[0] - ordered[2], ordered[1] - ordered[3]).toInt()
      val rh = hypot(ordered[0] - ordered[6], ordered[1] - ordered[7]).toInt()
      if (rw <= 3 || rh <= 3) continue
      result += ordered
    }
    return result
  }

  /** 8 连通区域，每个区域只保留每行的最左、最右像素（求凸包足够） */
  internal fun components(mask: BooleanArray, w: Int, h: Int): List<IntArray> {
    val seen = BooleanArray(mask.size)
    val out = mutableListOf<IntArray>()
    val stack = IntArray(mask.size)
    for (start in mask.indices) {
      if (!mask[start] || seen[start]) continue
      var sp = 0
      stack[sp++] = start
      seen[start] = true
      val rowMin = HashMap<Int, Int>()
      val rowMax = HashMap<Int, Int>()
      while (sp > 0) {
        val idx = stack[--sp]
        val x = idx % w
        val y = idx / w
        rowMin[y] = minOf(rowMin[y] ?: x, x)
        rowMax[y] = maxOf(rowMax[y] ?: x, x)
        for (dy in -1..1) for (dx in -1..1) {
          val nx = x + dx
          val ny = y + dy
          if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
          val n = ny * w + nx
          if (mask[n] && !seen[n]) {
            seen[n] = true
            stack[sp++] = n
          }
        }
      }
      val pts = IntArray(rowMin.size * 4)
      var k = 0
      for ((y, x0) in rowMin) {
        pts[k++] = x0
        pts[k++] = y
        pts[k++] = rowMax[y]!!
        pts[k++] = y
      }
      out += pts
    }
    return out
  }

  /** 凸包（Andrew 单调链），输入 x,y 交替 */
  internal fun hull(p: IntArray): FloatArray = hull(FloatArray(p.size) { p[it].toFloat() })

  internal fun hull(p: FloatArray): FloatArray {
    val n = p.size / 2
    if (n < 3) return p
    val idx = (0 until n).sortedWith(compareBy<Int>({ p[2 * it] }, { p[2 * it + 1] }))
    fun cross(o: Int, a: Int, b: Int) =
        (p[2 * a] - p[2 * o]) * (p[2 * b + 1] - p[2 * o + 1]) - (p[2 * a + 1] - p[2 * o + 1]) * (p[2 * b] - p[2 * o])
    val h = IntArray(2 * n)
    var k = 0
    for (i in idx) {
      while (k >= 2 && cross(h[k - 2], h[k - 1], i) <= 0) k--
      h[k++] = i
    }
    val lower = k + 1
    for (i in idx.asReversed().drop(1)) {
      while (k >= lower && cross(h[k - 2], h[k - 1], i) <= 0) k--
      h[k++] = i
    }
    val m = k - 1
    return FloatArray(2 * m) { j -> p[2 * h[j / 2] + j % 2] }
  }

  /**
   * 最小外接矩形（旋转卡壳），并按 PaddleOCR get_mini_boxes 的规则排列 4 个角点。
   * 点数不足或退化为线段时短边为 0。
   */
  internal fun miniBox(hull: FloatArray): Rect? {
    val n = hull.size / 2
    if (n == 0) return null
    var best: FloatArray? = null
    var bestArea = Float.MAX_VALUE
    var bestShort = 0f
    val edges = if (n == 1) 1 else n
    for (i in 0 until edges) {
      val j = (i + 1) % n
      var ex = hull[2 * j] - hull[2 * i]
      var ey = hull[2 * j + 1] - hull[2 * i + 1]
      val len = hypot(ex, ey)
      if (len < 1e-6f) {
        ex = 1f
        ey = 0f
      } else {
        ex /= len
        ey /= len
      }
      var minU = Float.MAX_VALUE
      var maxU = -Float.MAX_VALUE
      var minV = Float.MAX_VALUE
      var maxV = -Float.MAX_VALUE
      for (k in 0 until n) {
        val u = hull[2 * k] * ex + hull[2 * k + 1] * ey
        val v = -hull[2 * k] * ey + hull[2 * k + 1] * ex
        minU = minOf(minU, u)
        maxU = maxOf(maxU, u)
        minV = minOf(minV, v)
        maxV = maxOf(maxV, v)
      }
      val area = (maxU - minU) * (maxV - minV)
      if (area < bestArea) {
        bestArea = area
        bestShort = minOf(maxU - minU, maxV - minV)
        fun pt(u: Float, v: Float) = floatArrayOf(u * ex - v * ey, u * ey + v * ex)
        best = pt(minU, minV) + pt(maxU, minV) + pt(maxU, maxV) + pt(minU, maxV)
      }
    }
    val c = best ?: return null
    // 按 x 排序后：左边两点里 y 小的是左上，右边两点里 y 小的是右上
    val sorted = (0 until 4).sortedBy { c[2 * it] }
    val (i1, i4) = if (c[2 * sorted[1] + 1] > c[2 * sorted[0] + 1]) sorted[0] to sorted[1] else sorted[1] to sorted[0]
    val (i2, i3) = if (c[2 * sorted[3] + 1] > c[2 * sorted[2] + 1]) sorted[2] to sorted[3] else sorted[3] to sorted[2]
    val pts = floatArrayOf(c[2 * i1], c[2 * i1 + 1], c[2 * i2], c[2 * i2 + 1], c[2 * i3], c[2 * i3 + 1], c[2 * i4], c[2 * i4 + 1])
    return Rect(pts, bestShort)
  }

  /** 框内概率平均值（score_mode = fast） */
  internal fun scoreFast(prob: FloatArray, w: Int, h: Int, box: FloatArray): Float {
    val xs = floatArrayOf(box[0], box[2], box[4], box[6])
    val ys = floatArrayOf(box[1], box[3], box[5], box[7])
    val xmin = floor(xs.min()).toInt().coerceIn(0, w - 1)
    val xmax = ceil(xs.max()).toInt().coerceIn(0, w - 1)
    val ymin = floor(ys.min()).toInt().coerceIn(0, h - 1)
    val ymax = ceil(ys.max()).toInt().coerceIn(0, h - 1)
    var sum = 0.0
    var cnt = 0
    for (y in ymin..ymax) for (x in xmin..xmax) {
      if (inside(box, x.toFloat(), y.toFloat())) {
        sum += prob[y * w + x]
        cnt++
      }
    }
    return if (cnt == 0) 0f else (sum / cnt).toFloat()
  }

  /** 点是否在凸四边形内（含边界，容差半个像素） */
  private fun inside(q: FloatArray, x: Float, y: Float): Boolean {
    var pos = 0
    var neg = 0
    for (i in 0 until 4) {
      val j = (i + 1) % 4
      val ex = q[2 * j] - q[2 * i]
      val ey = q[2 * j + 1] - q[2 * i + 1]
      val len = hypot(ex, ey).coerceAtLeast(1e-6f)
      val d = (ex * (y - q[2 * i + 1]) - ey * (x - q[2 * i])) / len
      if (d > 0.5f) pos++ else if (d < -0.5f) neg++
    }
    return pos == 0 || neg == 0
  }

  /**
   * 外扩：距离 = 面积 × 比例 / 周长。矩形按圆角外扩后，其最小外接矩形就是每边各外扩该距离，
   * 这里直接给出外扩后的 4 个角点（结果与 pyclipper 圆角外扩 + minAreaRect 一致）。
   */
  internal fun unclip(r: FloatArray): FloatArray {
    val w = hypot(r[2] - r[0], r[3] - r[1])
    val h = hypot(r[6] - r[0], r[7] - r[1])
    if (w < 1e-6f || h < 1e-6f) return r
    val d = (w * h) * UNCLIP_RATIO / (2 * (w + h))
    val ux = (r[2] - r[0]) / w
    val uy = (r[3] - r[1]) / w
    val vx = (r[6] - r[0]) / h
    val vy = (r[7] - r[1]) / h
    val signs = arrayOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1)
    return FloatArray(8) { k ->
      val i = k / 2
      val (su, sv) = signs[i]
      if (k % 2 == 0) r[2 * i] + d * (su * ux + sv * vx) else r[2 * i + 1] + d * (su * uy + sv * vy)
    }
  }

  /** 左上、右上、右下、左下（imutils order_points 规则） */
  internal fun orderClockwise(b: FloatArray): FloatArray {
    val byX = (0 until 4).sortedBy { b[2 * it] }
    val left = byX.take(2).sortedBy { b[2 * it + 1] }
    val right = byX.drop(2).sortedBy { b[2 * it + 1] }
    val order = listOf(left[0], right[0], right[1], left[1])
    return FloatArray(8) { k -> b[2 * order[k / 2] + k % 2] }
  }
}
