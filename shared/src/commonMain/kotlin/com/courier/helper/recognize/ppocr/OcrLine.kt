package com.courier.helper.recognize.ppocr

import kotlin.math.hypot

/** 一行识别结果 */
data class OcrLine(
    val text: String,
    val score: Float,
    /** 原图坐标下的四边形：左上、右上、右下、左下 */
    val box: FloatArray,
    /** 文字阅读方向（度，屏幕坐标，0 = 从左到右，90 = 从上到下） */
    val angle: Float,
    /** 每个字的识别概率（与 [text] 逐字对应）；云端识别没有，为 null */
    val charScores: FloatArray? = null,
) {
  val centerX: Float
    get() = (box[0] + box[2] + box[4] + box[6]) / 4

  val centerY: Float
    get() = (box[1] + box[3] + box[5] + box[7]) / 4

  /** 行高（短边） */
  val lineHeight: Float
    get() = minOf(hypot(box[0] - box[6], box[1] - box[7]), hypot(box[0] - box[2], box[1] - box[3]))
}

/** 文字识别引擎：安卓用 PP-OCRv6（ONNX Runtime），iOS 另接 */
interface OcrEngine {
  /** 整张图识别出所有文字行（原图坐标） */
  fun recognize(img: PpImage): List<OcrLine>

  /** 检测时图片会被缩放的比例（长边限制），用于决定放大再认的倍数 */
  fun detScale(width: Int, height: Int): Float
}
