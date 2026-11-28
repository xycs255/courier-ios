package com.courier.helper.logic

import com.courier.helper.recognize.ppocr.OcrLine
import com.courier.helper.recognize.ppocr.ReadingOrder
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

/**
 * 真实顺丰面单照片里出现过的识别问题（数据是编的，只保留问题的样子；真实照片不进仓库）。
 */
class RealLabelPatternsTest {
  private val head = listOf("(SF)", "EXPRESS", "顺丰速运", "运单号SF0201234567890", "020W-B1-PD-001", "NA")

  @Test
  fun qrCodeFragmentsDoNotCutAddress() {
    // 地址旁边的二维码被认成「回」「口O」：跳过，接着找下一行
    val c = AddressParser.fromOcr(head + listOf("收", "张*三/1*1234", "广东省广州市荔湾区", "口O", "某某街某某大道某某明", "回", "苑19号708", "寄", "李四", "1*5678"))
    assertEquals("广东省广州市荔湾区某某街某某大道某某明苑19号708", c.address)
  }

  @Test
  fun envelopeTextBetweenAddressLines() {
    // 信封上的英文说明夹在地址行之间：不占「最多接 3 行」的名额
    val c =
        AddressParser.fromOcr(
            head +
                listOf(
                    "收张*三/1*1234",
                    "广东省广州市越秀区",
                    "regulations,weareunabletoinspectthedocuments",
                    "某某南路72号某某",
                    "aldocumentsofstateorgans).",
                    "国际中心2203",
                    "王五",
                    "某某国际旅行社有限公司",
                    "1*9031"))
    assertEquals("广东省广州市越秀区某某南路72号某某国际中心2203", c.address)
  }

  @Test
  fun singleCharWrapIsKept() {
    // 「院」单独折到下一行
    val c = AddressParser.fromOcr(head + listOf("收 张*三/1*1234", "广东省广州市越秀区", "某某路45号某某中医", "院", "赵六", "1*6072"))
    assertEquals("广东省广州市越秀区某某路45号某某中医院", c.address)
  }

  @Test
  fun senderNameBeforeMisreadMaskedPhone() {
    // 寄件人电话 1*3091 被认成 2*3091：前面的单独姓名仍算寄件人
    val c = AddressParser.fromOcr(head + listOf("张*/1*2468", "广东省广州市荔湾区", "和平中路888号某某银行", "中心首层", "徐某", "2*3091"))
    assertEquals("广东省广州市荔湾区和平中路888号某某银行中心首层", c.address)
  }

  @Test
  fun senderCompanyWithAddressIsNotAppended() {
    // 「寄」没认出来，寄件人是「公司名 + 完整地址」一行
    val c =
        AddressParser.fromOcr(
            head + listOf("王*/1*3690", "广东省广州市荔湾区", "长乐路某某医院", "某某影像中心广东省广州市越秀区某某路29号", "1*7007"))
    assertEquals("广东省广州市荔湾区长乐路某某医院", c.address)
    assertEquals("1*3690", c.phone)
  }

  @Test
  fun sfSlashMisread() {
    // 「/」被认成 1：王*11*3690 → 王* / 1*3690
    val a = AddressParser.fromOcr(head + listOf("王*11*3690", "广东省广州市荔湾区长乐路某某医院"))
    assertEquals("王*", a.name)
    assertEquals("1*3690", a.phone)
    // 「/」前多认出一个字：周*宁干/1*2580 → 周*宁
    val b = AddressParser.fromOcr(head + listOf("周*宁干/1*2580", "广东省广州市越秀区康乐路66号A座1201室"))
    assertEquals("周*宁", b.name)
    assertEquals("1*2580", b.phone)
  }

  @Test
  fun lostFirstCharOfProvinceIsRestored() {
    val c = AddressParser.fromOcr(head + listOf("张*/1*2468", "东省广州市荔湾区", "和平中路888号"))
    assertEquals("广东省广州市荔湾区和平中路888号", c.address)
    assertEquals("广东省深圳市南山区科苑路15号", AddressParser.restorePrefix("省深圳市南山区科苑路15号"))
  }

  @Test
  fun watermarkAndWaybillPreference() {
    // 相机水印的地点行不当地址；运单号优先取写着「运单号」的那行
    val lines = listOf("S110987654321", "运单号SF1234509876543", "收孙*杰/1*4826", "广东省广州市荔湾区", "华林西路18号502B", "今日水印", "广州市荔湾区·某某科工贸园")
    assertEquals("SF1234509876543", AddressParser.findWaybill(lines))
    assertEquals("广东省广州市荔湾区华林西路18号502B", AddressParser.fromOcr(lines).address)
  }

  @Test
  fun labelSurvivesNextToRotatedEnvelopeText() {
    // 信封说明转了 90°、字比面单还多：面单这一组不能被丢掉
    fun line(t: String, x: Float, y: Float, angle: Float): OcrLine {
      val w = 30f * t.length
      val h = 30f
      val box =
          if (angle == 0f) floatArrayOf(x, y, x + w, y, x + w, y + h, x, y + h)
          else floatArrayOf(x + h, y, x + h, y + w, x, y + w, x, y)
      return OcrLine(t, 0.99f, box, angle)
    }
    val envelope = (0 until 6).map { line("Incompliancewithrelevantlawsandregulationsweareunable$it", 1200f - it * 50f, 0f, 90f) }
    val label = listOf(line("收孙*杰/1*4826", 100f, 400f, 0f), line("广东省广州市荔湾区", 100f, 440f, 0f), line("华林西路18号502B", 100f, 480f, 0f))
    val ordered = ReadingOrder.order(envelope + label).map { it.text }
    assertTrue(ordered.containsAll(label.map { it.text }))
    assertEquals("广东省广州市荔湾区华林西路18号502B", AddressParser.fromOcr(ordered).address)
  }

  @Test
  fun maskedLandlineStartsWithZero() {
    // 顺丰把座机打码成「0*8264」：不能把下面寄件人的 1*5513 当成收件电话
    val c = AddressParser.fromOcr(head + listOf("收", "吴*姐/0*8264", "广东省广州市荔湾区", "某某西路36号7楼", "陈某", "广东省广州市天河区某某大厦2期301", "1*5513", "室"))
    assertEquals("吴*姐", c.name)
    assertEquals("0*8264", c.phone)
    assertEquals("广东省广州市荔湾区某某西路36号7楼", c.address)
  }

  @Test
  fun sideCopiesDoNotOverrideMainWaybill() {
    // 两侧竖印的运单号用带斜杠的 0（Ø），常被认成 8 / 2：有「运单号」那行就只听它的
    val lines = listOf("运单号SF0201234567802", "SF2201234567800", "SF8281234567882", "SF8201234567802", "SF8201234567882")
    val r = AddressParser.readWaybill(lines)!!
    assertEquals("SF0201234567802", r.code)
    assertTrue(r.sure)
  }

  @Test
  fun sideCopyOnlyWaybillIsUnsure() {
    // 「运单号」那行没认出来，只剩两侧的小字且互相矛盾：要快递员核对
    val r = AddressParser.readWaybill(listOf("运单区", "SF8201234567802", "SF8201234567882"))!!
    assertEquals(false, r.sure)
    // 几处副本一字不差：有把握
    assertTrue(AddressParser.readWaybill(listOf("SF0209876543215", "SF0209876543215"))!!.sure)
    // 只有一处：没把握
    assertEquals(false, AddressParser.readWaybill(listOf("SF0209876543215"))!!.sure)
  }
}
