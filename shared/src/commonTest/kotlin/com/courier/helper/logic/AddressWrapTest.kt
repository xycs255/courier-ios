package com.courier.helper.logic

import kotlin.test.assertEquals
import kotlin.test.Test

/** 面单地址折成两三行时，后面几行都要接上 */
class AddressWrapTest {
  private fun addr(vararg lines: String) = AddressParser.fromOcr(lines.toList()).address

  private val head = arrayOf("顺丰速运", "运单号SF 020 579 164 5307", "收 陈*梅/1*0125")
  private val tail = arrayOf("寄 黎颖妍 1*2283", "广东省广州市荔湾区康王北路1083号")

  @Test fun secondLineStartsWithDigit() =
      assertEquals("广东省深圳市南山区粤海街道科技园10栋501室", addr(*head, "广东省深圳市南山区粤海街道科技园", "10栋501室", *tail))

  @Test fun secondLineBuildingLetter() =
      assertEquals("北京市朝阳区建国路88号SOHO现代城B座1203", addr(*head, "北京市朝阳区建国路88号SOHO现代城", "B座1203", *tail))

  @Test fun secondLineShortUnit() =
      assertEquals("广东省广州市天河区黄埔大道西100号2栋", addr(*head, "广东省广州市天河区黄埔大道西100号", "2栋", *tail))

  @Test fun secondLineLooksLikeName() =
      assertEquals("广东省深圳市龙华区民治街道碧桂园", addr(*head, "广东省深圳市龙华区民治街道", "碧桂园", *tail))

  @Test fun secondLineHasCityWord() =
      assertEquals("浙江省杭州市西湖区文三路新城市花园小区3幢", addr(*head, "浙江省杭州市西湖区文三路", "新城市花园小区3幢", *tail))

  @Test fun threeLinesNoMarks() =
      assertEquals(
          "广东省佛山市南海区桂城街道南海大道北88号恒大御景半岛3座1802",
          addr("陈小梅 13812340125", "广东省佛山市南海区桂城街道", "南海大道北88号恒大御景半岛", "3座1802", "黎颖妍", "1*2283", "广东省广州市荔湾区"))

  @Test fun productNameNotAppended() =
      assertEquals("广东省深圳市南山区科技园10栋", addr(*head, "广东省深圳市南山区科技园", "顺丰标快", "10栋", *tail))

  @Test fun senderNameStops() =
      assertEquals("广东省深圳市南山区科技园10栋", addr("陈小梅 13812340125", "广东省深圳市南山区科技园", "10栋", "黎颖妍", "13900002222", "广东省广州市荔湾区"))

  @Test fun maskedNameStuckToPhone() {
    // OCR 把打码姓名和电话之间的空格丢了
    val c = AddressParser.fromOcr(listOf("收 李*15010015838", "广东省广州市番禺区南村镇", "万博中心B座1806", "寄 黎** 1*2283"))
    assertEquals("李*", c.name)
    assertEquals("15010015838", c.phone)
    val d = AddressParser.fromOcr(listOf("收 王**16010023757", "广东省广州市白云区京溪街道", "云景花园3栋2单元701"))
    assertEquals("王**", d.name)
    assertEquals("16010023757", d.phone)
    // 打码号码本身不受影响
    assertEquals("138****5678", AddressParser.parse("张三 138****5678 广州").phone)
  }
}
