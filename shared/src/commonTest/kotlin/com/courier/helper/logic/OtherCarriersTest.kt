package com.courier.helper.logic

import kotlin.test.assertEquals
import kotlin.test.Test

/** 通达系、极兔等常见面单格式（按真实面单版式构造的 OCR 行） */
class OtherCarriersTest {
  @Test
  fun ztoMarkOnOwnLine() {
    val c =
        AddressParser.fromOcr(
            listOf(
                "中通快递",
                "73512345678901",
                "杭州转运中心 杭州余杭五常",
                "收",
                "李四 15800001111",
                "浙江省杭州市余杭区五常街道",
                "文一西路998号海创园5号楼",
                "寄",
                "王五 13900002222",
                "上海市青浦区华新镇华志路123号"))
    assertEquals(Contact("李四", "15800001111", "浙江省杭州市余杭区五常街道文一西路998号海创园5号楼"), c)
  }

  @Test
  fun ytoLabelColon() {
    val c =
        AddressParser.fromOcr(
            listOf(
                "YT7512345678901",
                "收件人：王小二 186****5678",
                "北京市朝阳区建国路88号SOHO现代城A座1203",
                "寄件人：某某旗舰店 400-123-4567",
                "浙江省金华市义乌市"))
    assertEquals(Contact("王小二", "186****5678", "北京市朝阳区建国路88号SOHO现代城A座1203"), c)
  }

  @Test
  fun stoSingleLine() {
    val c = AddressParser.fromOcr(listOf("申通快递 773098765432109", "收 赵** 139****8888 江苏省苏州市工业园区星湖街328号", "寄 钱* 137****0000 广州市白云区"))
    assertEquals(Contact("赵**", "139****8888", "江苏省苏州市工业园区星湖街328号"), c)
  }

  @Test
  fun jtVirtualNumber() {
    val c =
        AddressParser.fromOcr(
            listOf("JT0001234567890", "收：孙七 18800001111-2345", "四川省成都市武侯区天府大道北段1700号", "环球中心W6区", "寄：周八 广东省深圳市"))
    assertEquals(Contact("孙七", "18800001111-2345", "四川省成都市武侯区天府大道北段1700号环球中心W6区"), c)
    assertEquals("JT0001234567890", AddressParser.findWaybill(listOf("JT0001234567890")))
  }
}
