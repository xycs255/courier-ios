package com.courier.helper.recognize

import com.courier.helper.logic.fixed
import kotlin.concurrent.Volatile

/**
 * 最近一次扫码识别各步用时（毫秒），显示在「面单识别」设置页，方便在手机上看实际快慢。
 */
object RecognizeStats {
  @Volatile var captureMs: Long = 0
  @Volatile var decodeMs: Long = 0
  @Volatile var ocrMs: Long = 0
  @Volatile var ocrSource: String = ""
  @Volatile var recognizeMs: Long = 0
  @Volatile var geocodeMs: Long = 0
  @Volatile var at: Long = 0

  private fun sec(ms: Long) = "${fixed(ms / 1000.0, 1)} 秒"

  /** 例：拍照 0.4 秒 · 读取照片 0.2 秒 · 识别文字 1.8 秒（本机）· 定位 0.5 秒 */
  fun summary(): String? {
    if (at == 0L) return null
    return listOfNotNull(
            "拍照 ${sec(captureMs)}".takeIf { captureMs > 0 },
            "读取照片 ${sec(decodeMs)}".takeIf { decodeMs > 0 },
            "识别文字 ${sec(ocrMs)}" + (if (ocrSource.isNotBlank()) "（$ocrSource）" else ""),
            "定位 ${sec(geocodeMs)}".takeIf { geocodeMs > 0 })
        .joinToString(" · ")
  }
}
