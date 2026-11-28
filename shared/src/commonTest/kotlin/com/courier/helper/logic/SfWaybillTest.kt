package com.courier.helper.logic

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test

/** 顺丰面单识别（按实拍面单构造的 OCR 结果，含 OCR 漏识别「收」「寄」圆圈字等情况） */
class SfWaybillTest {
  private val header =
      listOf(
          "EXPRESS 顺丰速运 温馨提示：陌生",
          "二维码别乱扫",
          "资金安全守护",
          "客服热线：95338",
          "6km 即日18:00",
          "工号：98002974 打印：1 2026-11-23 10:11:39 已验视 顺丰半日达",
          "运单号SF 020 579 164 5307",
          "020W-B1-PEAL-040",
          "NA",
      )
  private val receiverAddr = listOf("广东省广州市越秀区", "东风西路197号中国银行", "广东省分行交易银行部")
  private val sender =
      listOf(
          "黎颖妍",
          "1*2283",
          "广东省广州市荔湾区康王北路1083号工会户外",
          "劳动者服务站点(中国银行股份有限公司广州荔",
          "湾支行)",
      )
  private val footer = listOf("计费：1.000KG", "体积：", "寄付现结", "J96", "超时赔付", "包", "JC-JSWB-2609-冬季胶")

  private val expected =
      Contact(name = "陈*梅", phone = "1*0125", address = "广东省广州市越秀区东风西路197号中国银行广东省分行交易银行部")

  @Test
  fun withMarks() {
    val lines = header + "收 陈*梅/1*0125" + receiverAddr + listOf("寄 " + sender[0]) + sender.drop(1) + footer
    assertEquals(expected, AddressParser.fromOcr(lines))
    assertEquals("SF0205791645307", AddressParser.findWaybill(lines))
  }

  @Test
  fun marksNotRecognized() {
    // 圆圈里的「收」「寄」没被识别出来
    val lines = header + "陈*梅/1*0125" + receiverAddr + sender + footer
    assertEquals(expected, AddressParser.fromOcr(lines))
  }

  @Test
  fun receiverMarkOnOwnLine() {
    val lines = header + "收" + "陈*梅/1*0125" + receiverAddr + "寄" + sender + footer
    assertEquals(expected, AddressParser.fromOcr(lines))
  }

  @Test
  fun fullwidthAndSpacing() {
    val lines = header + "收 陈＊梅 / 1＊0125" + receiverAddr + sender + footer
    assertEquals(expected, AddressParser.fromOcr(lines))
  }

  @Test
  fun sideWaybillTextInterleaved() {
    // 两侧竖印的运单号若没被过滤掉，夹在地址行中间也不影响
    val lines =
        header + "收 陈*梅/1*0125" + receiverAddr[0] + "SF 020 579 164 5307" + receiverAddr.drop(1) + sender + footer
    assertEquals(expected, AddressParser.fromOcr(lines))
  }

  @Test
  fun maskedStarMisread() {
    assertEquals("1*0125", AddressParser.parse("陈*梅/1x0125").phone)
    assertEquals("1*0125", AddressParser.parse("陈*梅/1×0125").phone)
  }

  @Test
  fun barcodeAndQr() {
    assertEquals("SF0205791645307", AddressParser.waybillFromCode("SF0205791645307", isQr = false))
    // 二维码是网址/加密数据：忽略
    assertNull(AddressParser.waybillFromCode("https://ucmp.sf-express.com/wxaccess/weixin/a?p=Xk9sd8Fh2", isQr = true))
    // 二维码里带运单号：取出运单号
    assertEquals("SF0205791645307", AddressParser.waybillFromCode("MMM={'k1':'020W','k5':'SF0205791645307'}", isQr = true))
  }

  @Test
  fun fullMobileStillWorks() {
    val c = AddressParser.fromOcr(header + "收 陈小梅 13812340125" + receiverAddr + sender + footer)
    assertEquals("陈小梅", c.name)
    assertEquals("13812340125", c.phone)
    assertEquals(expected.address, c.address)
  }
}
