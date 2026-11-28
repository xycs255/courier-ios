package com.courier.helper.logic

import kotlin.test.assertEquals
import kotlin.test.Test

class AddressParserTest {
  @Test
  fun namePhoneAddress() {
    assertEquals(
        Contact("张三", "13812345678", "浙江省杭州市西湖区文三路100号3栋201"),
        AddressParser.parse("张三 13812345678 浙江省杭州市西湖区文三路100号3栋201"))
  }

  @Test
  fun labelsAndCommas() {
    assertEquals(
        Contact("李四", "13900001111", "广东省深圳市南山区科技园路1号"),
        AddressParser.parse("收货人：李四，手机号码：13900001111，详细地址：广东省深圳市南山区科技园路1号"))
  }

  @Test
  fun maskedPrivacyWaybill() {
    assertEquals(
        Contact("王*", "138****5678", "江苏省南京市鼓楼区中山路8号"),
        AddressParser.parse("王* 138****5678 江苏省南京市鼓楼区中山路8号"))
  }

  @Test
  fun virtualNumberExtension() {
    assertEquals("13800001111-1234", AddressParser.parse("赵六 13800001111转1234 上海市浦东新区世纪大道1号").phone)
  }

  @Test
  fun ocrReceiverBeforeSender() {
    val lines = listOf("YT1234567890123", "收 陈七 13711112222", "湖北省武汉市洪山区珞喻路1037号", "寄 周八 13633334444", "北京市朝阳区建国路1号")
    assertEquals(Contact("陈七", "13711112222", "湖北省武汉市洪山区珞喻路1037号"), AddressParser.fromOcr(lines))
    assertEquals("YT1234567890123", AddressParser.findWaybill(lines))
  }

  @Test
  fun mask() {
    assertEquals("138****5678", AddressParser.maskPhone("13812345678"))
  }
}

class JdWaybillTest {
  // 京东面单 OCR 结果（按阅读顺序），来自实拍面单
  private val jdLines =
      listOf(
          "JD0162495536702-1-1-",
          "半 电 众",
          "广州九龙接货仓",
          "佛山南海散货分拣中心",
          "310-5",
          "F6-★6展⑨6",
          "014 AU 211 午",
          "佛山华艺营业部",
          "在线支付",
          "10月22日 15:00-21:00送达",
          "10月22日 08:26 广州 188号库-在线支付 SF019线",
          "广东佛山市禅城区石湾镇街道永联超市(河",
          "南西街店)到了打电话给我就可以了",
          "泰^_^156^_^3770",
          "JD0162495536702",
          "客服电话：950616",
      )

  @Test
  fun jdLabel() {
    assertEquals(
        Contact(
            name = "泰",
            phone = "156****3770",
            address = "广东佛山市禅城区石湾镇街道永联超市(河南西街店)",
            remark = "到了打电话给我就可以了"),
        AddressParser.fromOcr(jdLines))
  }

  @Test
  fun jdMaskedOcrVariants() {
    assertEquals("156****3770", AddressParser.parse("泰^-^156^-^3770").phone)
    assertEquals("156****3770", AddressParser.parse("泰 ^ ^ 156 ^_^ 3770").phone)
  }

  @Test
  fun phoneNotTakenFromWaybill() {
    val c = AddressParser.fromOcr(listOf("JD0162495536702-1-1-", "广东佛山市禅城区某路1号"))
    assertEquals("", c.phone)
    assertEquals("广东佛山市禅城区某路1号", c.address)
  }

  @Test
  fun waybillNormalize() {
    assertEquals("JD0162495536702-1-1", AddressParser.normalizeWaybill("JD0162495536702-1-1-"))
    assertEquals("JD0162495536702-1-1", AddressParser.findWaybill("x JD0162495536702-1-1- y"))
  }

  @Test
  fun pasteRemarkSplit() {
    val c = AddressParser.parse("张三 13812345678 浙江省杭州市西湖区文三路100号 放门卫")
    assertEquals("浙江省杭州市西湖区文三路100号", c.address)
    assertEquals("放门卫", c.remark)
  }

  @Test
  fun repeatedStreetIsCollapsed() {
    assertEquals("广东省广州市越秀区梅花村街道东兴北路75号", AddressParser.collapseRepeats("广东省广州市越秀区梅花村街道梅花村街道东兴北路75号"))
    assertEquals("天河区林和街道林和西路1号", AddressParser.collapseRepeats("天河区林和街道林和西路1号"))
    val c = AddressParser.parse("张三 13812345678 广州市越秀区梅花村街道梅花村街道东兴北路75号")
    assertEquals("广州市越秀区梅花村街道东兴北路75号", c.address)
  }
}
