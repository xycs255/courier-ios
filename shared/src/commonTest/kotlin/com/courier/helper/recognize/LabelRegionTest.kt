package com.courier.helper.recognize

import com.courier.helper.recognize.ppocr.LabelRegion
import com.courier.helper.recognize.ppocr.OcrLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 只留面单上的字（数据全是编的，坐标按 1000 × 1400 的照片） */
class LabelRegionTest {
  /** 横排的一行：左上角 (x, y)，宽 w、高 h；[angle] 阅读方向 */
  private fun line(text: String, x: Float, y: Float, w: Float, h: Float = 20f, angle: Float = 0f) =
      OcrLine(text, 0.95f, floatArrayOf(x, y, x + w, y, x + w, y + h, x, y + h), angle)

  /** 竖排（转了 90°）的一行 */
  private fun vertical(text: String, x: Float, y: Float, len: Float, h: Float = 20f) =
      OcrLine(text, 0.9f, floatArrayOf(x + h, y, x + h, y + len, x, y + len, x, y), 90f)

  private val label =
      listOf(
          line("工号:1001打印:2026-11-24 10:42:53", 300f, 330f, 280f, 16f),
          line("运单号SF0209988776601", 300f, 360f, 300f),
          line("020W-B1-PEAL-040", 300f, 400f, 320f, 44f),
          line("收 林*芳/1*6688", 300f, 470f, 220f),
          line("广东省广州市越秀区", 300f, 500f, 200f),
          line("中山五路88号示例大厦", 300f, 530f, 260f),
          line("寄 张*/1*8008", 300f, 580f, 180f),
          line("计费：1.000KG", 300f, 620f, 160f),
          line("P23", 300f, 660f, 60f, 36f),
      )

  private val outside =
      listOf(
          // 快递袋上的注意事项：紧挨着面单左边
          line("1.按照相关", 150f, 470f, 120f),
          line("In compli", 150f, 500f, 110f),
          // 大字广告
          line("网购退货8元起立即扫码优惠退", 100f, 120f, 800f, 90f),
          // 竖着印的字
          vertical("请勿寄递法律禁止寄递的文件", 700f, 300f, 400f),
          // 相机水印（照片下边缘），地点看着像地址
          line("14:00", 40f, 1200f, 160f, 70f),
          line("2026-11-23", 220f, 1195f, 200f, 30f),
          line("星期一 阴 23℃", 220f, 1230f, 200f, 30f),
          line("广州市越秀区·示例金融大厦", 40f, 1290f, 420f, 30f),
          line("今日水印", 820f, 1280f, 120f, 30f),
      )

  @Test
  fun keepsOnlyLabelLines() {
    val kept = LabelRegion.keep(label + outside, 1000, 1400).map { it.text }
    assertEquals(label.map { it.text }, kept)
  }

  @Test
  fun watermarkAddressIsDroppedEvenWithoutLabel() {
    // 认不出面单：只去掉水印，其余照旧
    val noLabel = listOf(line("随便的字", 100f, 100f, 200f), line("另一行", 100f, 140f, 200f), line("第三行", 100f, 180f, 200f))
    val kept = LabelRegion.keep(noLabel + outside, 1000, 1400).map { it.text }
    assertTrue("广州市越秀区·示例金融大厦" !in kept)
    assertTrue("14:00" !in kept)
    assertTrue("随便的字" in kept && "网购退货8元起立即扫码优惠退" in kept)
  }

  @Test
  fun labelPrintTimeIsNotWatermark() {
    // 面单上的打印时间在照片中间：不是水印
    val kept = LabelRegion.keep(label, 1000, 1400).map { it.text }
    assertTrue(kept.first().startsWith("工号"))
  }

  @Test
  fun anotherLabelFarAwayIsDropped() {
    // 照片角上另一张小面单（另一件的运单号）
    val other = listOf(line("运单号SF1559900112233", 650f, 1000f, 250f, 16f), line("广东省广州市白云区", 650f, 1030f, 180f, 16f))
    val kept = LabelRegion.keep(label + other, 1000, 1400).map { it.text }
    assertEquals(label.map { it.text }, kept)
  }

  @Test
  fun rotatedPhotoStillWorks() {
    // 整张照片转了 90°：面单上的字都是竖的
    val rotated = label.mapIndexed { i, l -> vertical(l.text, 700f - i * 40f, 200f, 300f) } + listOf(line("网购退货8元起", 50f, 900f, 400f, 80f))
    val kept = LabelRegion.keep(rotated, 1000, 1400).map { it.text }
    assertEquals(label.map { it.text }, kept)
  }
}
