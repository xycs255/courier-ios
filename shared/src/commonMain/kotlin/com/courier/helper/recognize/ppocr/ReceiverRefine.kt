package com.courier.helper.recognize.ppocr

import com.courier.helper.logic.AddressParser
import kotlin.math.roundToInt

/**
 * 收件人区域放大再识别。
 *
 * 整张面单识别时，照片先缩到长边 2000 像素再检测文字，收件人地址这种小字会被压得很小：
 * 漏字、两行粘在一起、旁边栏的字混进来。第一遍认出收件人在哪之后，把这一块裁出来
 * （必要时放大）再识别一遍，用第二遍的结果替换这块区域里第一遍的结果。
 */
object ReceiverRefine {
  /** 检测时一行字至少要有这么高（像素），再小就值得放大重认 */
  const val TARGET_LINE_PX = 36f

  /** 收件人区域第一遍的平均把握度达到这个值就不认第二遍 */
  const val CONFIDENT = 0.95f

  /** 图片里的矩形区域（像素） */
  data class Region(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top

    fun contains(x: Float, y: Float) = x >= left && x <= right && y >= top && y <= bottom
  }

  /**
   * 找收件人区域：与解析出的收件人（地址 + 留言 + 姓名电话）大段重合的行，
   * 外扩两个行高（把漏掉的相邻行——如紧跟地址的电话行——也包进来）。
   * 找不到收件人地址时返回 null。
   */
  fun region(ordered: List<OcrLine>, imgW: Int, imgH: Int): Region? {
    if (ordered.isEmpty()) return null
    val c = AddressParser.fromOcr(ordered.map { it.text })
    val target = (c.address + c.remark).replace(" ", "")
    if (target.length < 6) return null
    val picked =
        ordered.filter { l ->
          val t = l.text.replace(" ", "")
          if (t.length < 2) return@filter false
          val run = longestCommonRun(t, target)
          // 这一行大部分内容都属于收件地址（寄件人地址只会共享「广东省广州市」这类开头）
          run >= 4 && run >= t.length * 0.5f
        }
    if (picked.isEmpty()) return null
    val lh = picked.map { it.lineHeight }.sorted()[picked.size / 2]
    val m = lh * 2f
    var l = Float.MAX_VALUE
    var t = Float.MAX_VALUE
    var r = -Float.MAX_VALUE
    var b = -Float.MAX_VALUE
    picked.forEach { line ->
      for (i in 0 until 4) {
        l = minOf(l, line.box[i * 2])
        r = maxOf(r, line.box[i * 2])
        t = minOf(t, line.box[i * 2 + 1])
        b = maxOf(b, line.box[i * 2 + 1])
      }
    }
    val region =
        Region(
            (l - m).roundToInt().coerceAtLeast(0),
            (t - m).roundToInt().coerceAtLeast(0),
            (r + m).roundToInt().coerceAtMost(imgW),
            (b + m).roundToInt().coerceAtMost(imgH))
    // 区域已经差不多是整张图：放大没有意义
    if (region.width <= 0 || region.height <= 0 || region.width * region.height > imgW * imgH * 0.6f) return null
    return region
  }

  /** 两个字符串最长的公共连续片段长度 */
  fun longestCommonRun(a: String, b: String): Int {
    if (a.isEmpty() || b.isEmpty()) return 0
    var best = 0
    val prev = IntArray(b.length + 1)
    val cur = IntArray(b.length + 1)
    for (i in 1..a.length) {
      for (j in 1..b.length) {
        cur[j] = if (a[i - 1] == b[j - 1]) prev[j - 1] + 1 else 0
        if (cur[j] > best) best = cur[j]
      }
      cur.copyInto(prev)
    }
    return best
  }

  /** 裁出区域并放大 [scale] 倍 */
  fun crop(img: PpImage, r: Region, scale: Float): PpImage {
    val w = (r.width * scale).roundToInt().coerceAtLeast(1)
    val h = (r.height * scale).roundToInt().coerceAtLeast(1)
    val out = IntArray(w * h)
    for (y in 0 until h) {
      val sy = r.top + (y + 0.5f) / scale - 0.5f
      for (x in 0 until w) out[y * w + x] = img.sample(r.left + (x + 0.5f) / scale - 0.5f, sy)
    }
    return PpImage(w, h, out)
  }

  /** 第二遍的结果（裁剪图坐标）换回原图坐标 */
  fun mapBack(lines: List<OcrLine>, r: Region, scale: Float): List<OcrLine> =
      lines.map { l ->
        l.copy(box = FloatArray(8) { i -> if (i % 2 == 0) l.box[i] / scale + r.left else l.box[i] / scale + r.top })
      }

  /** 地址只有省市区、没有街道门牌：多半是下一行没认出来 */
  fun looksIncomplete(address: String): Boolean = address.isNotBlank() && (address.length < 12 || Regex("(区|县|市|镇)$").containsMatchIn(address))

  /** 按字数加权的平均把握度 */
  fun confidence(lines: List<OcrLine>): Float {
    val n = lines.sumOf { it.text.length }
    return if (n == 0) 0f else lines.sumOf { (it.score * it.text.length).toDouble() }.toFloat() / n
  }

  /**
   * 用第二遍替换区域里第一遍的行。只在第二遍更有把握时替换：
   * 模糊的照片放大后并不会更清楚，硬换反而可能把对的字换错。第二遍明显认得更少（丢字）时也不换。
   */
  fun merge(first: List<OcrLine>, second: List<OcrLine>, r: Region): List<OcrLine> {
    val inside = first.filter { r.contains(it.centerX, it.centerY) }
    val chars1 = inside.sumOf { it.text.length }
    val chars2 = second.sumOf { it.text.length }
    if (second.isEmpty() || chars2 < chars1 * 0.7f) return first
    if (confidence(second) <= confidence(inside) + 0.005f) return first
    return first.filterNot { r.contains(it.centerX, it.centerY) } + second
  }

  /**
   * 选放大倍数：让这块区域检测时一行字至少 [TARGET_LINE_PX] 高。
   * 返回 null 表示第一遍的字已经够大，不需要第二遍。
   */
  fun scaleFor(lineHeight: Float, fullDetScale: Float, region: Region, detScale: (Int, Int) -> Float): Float? {
    if (lineHeight * fullDetScale >= TARGET_LINE_PX) return null
    for (s in floatArrayOf(1f, 1.5f, 2f, 3f)) {
      val eff = lineHeight * s * detScale((region.width * s).roundToInt(), (region.height * s).roundToInt())
      if (eff >= TARGET_LINE_PX) return s
    }
    return 3f
  }
}

/** 一张面单的完整识别流程（手机和电脑上的测试用同一套） */
object LabelPipeline {
  /**
   * 整张识别 → 找收件人区域 → 放大再识别 → 合并 → 排阅读顺序。
   * @param refine false 时只做第一遍（评测对比用）
   * @param onlyLabel 只留面单上的字（去掉快递袋上的印刷字、手写、相机水印，见 [LabelRegion]）
   */
  fun recognize(engine: OcrEngine, img: PpImage, refine: Boolean = true, onlyLabel: Boolean = true): List<OcrLine> {
    val all = ReadingOrder.order(engine.recognize(img))
    val first = if (onlyLabel) LabelRegion.keep(all, img.width, img.height) else all
    if (!refine) return first
    val region = ReceiverRefine.region(first, img.width, img.height) ?: return first
    val inside = first.filter { region.contains(it.centerX, it.centerY) }
    if (inside.isEmpty()) return first
    // 地址只认到区（「广东省广州市越秀区」）：下一行多半漏检了，一定要再认一遍
    val firstAddr = AddressParser.fromOcr(first.map { it.text }).address
    val incomplete = ReceiverRefine.looksIncomplete(firstAddr)
    // 第一遍已经很有把握、地址也完整：不再花时间认第二遍
    if (!incomplete && ReceiverRefine.confidence(inside) >= ReceiverRefine.CONFIDENT) return first
    val lh = inside.map { it.lineHeight }.sorted()[inside.size / 2]
    val scale =
        ReceiverRefine.scaleFor(lh, engine.detScale(img.width, img.height), region, engine::detScale)
            ?: if (incomplete) 1.5f else return first
    val second = ReceiverRefine.mapBack(engine.recognize(ReceiverRefine.crop(img, region, scale)), region, scale)
    if (incomplete) {
      // 地址不全时：第二遍让地址变长就采用
      val merged = ReadingOrder.order(first.filterNot { region.contains(it.centerX, it.centerY) } + second)
      val mergedAddr = AddressParser.fromOcr(merged.map { it.text }).address
      return if (mergedAddr.length > firstAddr.length) merged else first
    }
    return ReadingOrder.order(ReceiverRefine.merge(first, second, region))
  }
}
