package com.courier.helper.recognize.ppocr

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 与平台无关的 RGB 图像（ARGB 像素），手机上从 Bitmap 构造，单元测试里从 ImageIO 构造，
 * 这样同一套识别流程可以在电脑上用真实面单照片测试。
 */
class PpImage(val width: Int, val height: Int, val argb: IntArray) {
  init {
    require(argb.size == width * height)
  }

  /** 双线性采样，越界按边缘像素复制（等同 OpenCV BORDER_REPLICATE） */
  fun sample(x: Float, y: Float): Int {
    val xf = x.coerceIn(0f, (width - 1).toFloat())
    val yf = y.coerceIn(0f, (height - 1).toFloat())
    val x0 = floor(xf).toInt()
    val y0 = floor(yf).toInt()
    val x1 = minOf(x0 + 1, width - 1)
    val y1 = minOf(y0 + 1, height - 1)
    val fx = xf - x0
    val fy = yf - y0
    val p00 = argb[y0 * width + x0]
    val p10 = argb[y0 * width + x1]
    val p01 = argb[y1 * width + x0]
    val p11 = argb[y1 * width + x1]
    fun ch(shift: Int): Int {
      val a = (p00 shr shift) and 0xFF
      val b = (p10 shr shift) and 0xFF
      val c = (p01 shr shift) and 0xFF
      val d = (p11 shr shift) and 0xFF
      val top = a + (b - a) * fx
      val bottom = c + (d - c) * fx
      return (top + (bottom - top) * fy).roundToInt().coerceIn(0, 255)
    }
    return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
  }

  /** 缩放到指定尺寸（像素中心对齐，与 OpenCV INTER_LINEAR 一致） */
  fun resize(w: Int, h: Int): PpImage {
    if (w == width && h == height) return this
    val out = IntArray(w * h)
    val sx = width.toFloat() / w
    val sy = height.toFloat() / h
    for (y in 0 until h) {
      val fy = (y + 0.5f) * sy - 0.5f
      for (x in 0 until w) out[y * w + x] = sample((x + 0.5f) * sx - 0.5f, fy)
    }
    return PpImage(w, h, out)
  }

  /** 逆时针旋转 90°（等同 numpy.rot90） */
  fun rot90ccw(): PpImage {
    val out = IntArray(width * height)
    // new[i][j] = old[j][W-1-i]，新图宽 = 旧高，新图高 = 旧宽
    for (i in 0 until width) for (j in 0 until height) out[i * height + j] = argb[j * width + (width - 1 - i)]
    return PpImage(height, width, out)
  }

  fun rot180(): PpImage {
    val out = IntArray(argb.size)
    for (k in argb.indices) out[k] = argb[argb.size - 1 - k]
    return PpImage(width, height, out)
  }

  /**
   * 按四边形（左上、右上、右下、左下）抠出文字行并拉正。
   * 检测框是旋转矩形，所以用仿射变换即可精确还原。
   */
  fun cropQuad(q: FloatArray, outW: Int, outH: Int): PpImage {
    val out = IntArray(outW * outH)
    // 单位向量：沿上边（x 方向）和沿左边（y 方向）
    val ux = (q[2] - q[0]) / outW
    val uy = (q[3] - q[1]) / outW
    val vx = (q[6] - q[0]) / outH
    val vy = (q[7] - q[1]) / outH
    for (y in 0 until outH) {
      for (x in 0 until outW) {
        val px = q[0] + ux * (x + 0.5f) + vx * (y + 0.5f) - 0.5f
        val py = q[1] + uy * (x + 0.5f) + vy * (y + 0.5f) - 0.5f
        out[y * outW + x] = sample(px, py)
      }
    }
    return PpImage(outW, outH, out)
  }

  /**
   * 转成模型输入：CHW、BGR 通道顺序（PaddleOCR 训练时用 OpenCV 读图），(x/255 - mean) / std。
   * @param padToW 右侧补零到指定宽度（识别模型批量输入时用）
   */
  fun toChwBgr(mean: Float, std: Float, padToW: Int = width, into: FloatArray? = null, offset: Int = 0): FloatArray {
    val plane = height * padToW
    val buf = into ?: FloatArray(3 * plane)
    for (y in 0 until height) {
      for (x in 0 until width) {
        val p = argb[y * width + x]
        val idx = offset + y * padToW + x
        buf[idx] = (((p and 0xFF) / 255f) - mean) / std // B
        buf[idx + plane] = ((((p shr 8) and 0xFF) / 255f) - mean) / std // G
        buf[idx + 2 * plane] = ((((p shr 16) and 0xFF) / 255f) - mean) / std // R
      }
    }
    return buf
  }
}
