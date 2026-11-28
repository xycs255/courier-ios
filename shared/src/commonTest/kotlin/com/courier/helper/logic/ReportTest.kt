package com.courier.helper.logic

import com.courier.helper.data.Parcel
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class ReportTest {
  private val d = "2026-11-24"
  private val parcels =
      listOf(
          Parcel(id = 1, waybillNo = "SF1", name = "张三", phone = "13812345678", address = "天河北路561号", deliveryDate = d, lat = 23.14, lng = 113.33, seq = 1),
          Parcel(id = 2, waybillNo = "SF2", name = "李四", phone = "13900001111", address = "天河北路561号", deliveryDate = d, lat = 23.14, lng = 113.33, seq = 1, remark = "放门卫"),
          Parcel(id = 3, waybillNo = "SF3", name = "王五", address = "东风西路197号", deliveryDate = d, lat = 23.13, lng = 113.26, seq = 2, exception = "收件人拒收"),
          Parcel(id = 4, waybillNo = "SF4", name = "赵六", address = "北京路1号", deliveryDate = d, lat = 23.12, lng = 113.27, delivered = true, deliveredAt = 1_000),
          Parcel(id = 5, waybillNo = "SF5", name = "孙七", address = "某小区, \"A\"座", deliveryDate = d),
      )

  @Test
  fun textGroupsStopsAndMasksPhones() {
    val t = Report.text(d, parcels)
    assertTrue(t.startsWith("【11-24"), t)
    assertTrue(t.contains("共 5 件：待派 3、已送 1、异常 1"), t)
    assertTrue(t.contains("1. 天河北路561号（2 单）"), t)
    assertTrue(t.contains("138****5678"), t)
    assertFalse(t.contains("13812345678"), t)
    assertTrue(t.contains("备注：放门卫"), t)
    assertTrue(t.contains("未定位：\n- 孙七"), t)
    assertTrue(t.contains("（收件人拒收）"), t)
    assertTrue(t.contains("已送达：\n- 赵六"), t)
    assertTrue(Report.text(d, parcels, maskPhone = false).contains("13812345678"))
  }

  @Test
  fun csvEscapesAndHasBom() {
    val c = Report.csv(parcels)
    assertTrue(c.startsWith("\uFEFF派送日期,顺序,状态,运单号"))
    val lines = c.trimEnd().split("\r\n")
    assertEquals(6, lines.size)
    assertTrue(lines[1].contains(",13812345678,"))
    assertTrue(lines[5].contains("\"某小区, \"\"A\"\"座\""), lines[5])
    assertTrue(lines[3].contains(",异常,"))
  }
}
