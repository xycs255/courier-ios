package com.courier.helper.recognize

import kotlin.math.max
import kotlin.math.min

/**
 * 运单号文字行附近的条形码裁剪区域。面单上条形码印在「运单号 SF…」这行的正上方，
 * 宽度和这行差不多。拍得远时条形码在整张图里太小、扫不出来，裁出来放大后通常就能扫。
 */
object BarcodeCrop {
  /** 放大后裁剪图的目标宽度（像素） */
  const val TARGET_WIDTH = 1400

  /**
   * 返回几个候选区域 [left, top, right, bottom]（像素，已夹在图内）：先试正上方，再试上下都包含的大一点的区域。
   * [box] 是文字行四个角的坐标（x0,y0,…,x3,y3）。
   */
  fun regions(box: FloatArray, width: Int, height: Int): List<IntArray> {
    val xs = floatArrayOf(box[0], box[2], box[4], box[6])
    val ys = floatArrayOf(box[1], box[3], box[5], box[7])
    val l = xs.min()
    val r = xs.max()
    val t = ys.min()
    val b = ys.max()
    val lh = max(b - t, 1f)
    val lw = r - l
    // 竖着的行（宽比高小）：照片拍歪了 90°，这种情况整张图扫码一般已经成功，这里不处理
    if (lw < lh) return emptyList()
    fun rect(x0: Float, y0: Float, x1: Float, y1: Float): IntArray? {
      val a = intArrayOf(max(0, x0.toInt()), max(0, y0.toInt()), min(width, x1.toInt()), min(height, y1.toInt()))
      return a.takeIf { it[2] - it[0] >= 40 && it[3] - it[1] >= 20 }
    }
    return listOfNotNull(
        rect(l - lw * 0.25f, t - lh * 5f, r + lw * 0.25f, t + lh * 0.2f),
        rect(l - lw * 0.4f, t - lh * 8f, r + lw * 0.4f, b + lh * 3f),
    )
  }

  /** 裁剪图放大倍数：宽度放到约 [TARGET_WIDTH]，最多 3 倍 */
  fun scaleFor(cropWidth: Int): Float = (TARGET_WIDTH.toFloat() / max(cropWidth, 1)).coerceIn(1f, 3f)
}
