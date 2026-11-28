package com.courier.helper.recognize

import com.courier.helper.recognize.ppocr.OcrLine

/**
 * 运单号那行认得有没有把握：看每个数字的识别概率。
 * 面单打印的 0 / 8、6 / 9、3 / 8 拍糊了容易认混，这时混淆的那一位概率会明显偏低。
 */
object WaybillCheck {
  /** 数字概率低于它就算没把握 */
  const val MIN_DIGIT = 0.90f

  /** 写着「运单」且带 10 位以上数字的那行里，最没把握的数字的概率；找不到这行或没有逐字概率时为 null */
  fun weakestDigit(lines: List<OcrLine>): Float? {
    val line = lines.firstOrNull { l -> l.text.contains("运单") && l.text.count { it.isDigit() } >= 10 } ?: return null
    val scores = line.charScores?.takeIf { it.size == line.text.length } ?: return null
    return line.text.indices.filter { line.text[it].isDigit() }.minOfOrNull { scores[it] }
  }

  fun weak(lines: List<OcrLine>): Boolean = (weakestDigit(lines) ?: 1f) < MIN_DIGIT
}
