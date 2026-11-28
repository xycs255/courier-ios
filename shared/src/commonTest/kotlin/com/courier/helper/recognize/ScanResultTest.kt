package com.courier.helper.recognize

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScanResultTest {
  @Test
  fun roundTrip() {
    val r =
        ScanResult(
            barcode = "SF0000000000001",
            lines = listOf("收 测试人", "测试市测试区测试路1号", "带\"引号\"和\\斜杠"),
            photo = "/data/photos/a.jpg",
            boxes = listOf(floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f)),
            cloudError = "额度用完",
            source = "local",
            waybillWeak = true,
            mode = "BARCODE",
            tag = "sign",
            review = "定位只到道路",
            geo = 23.1 to 113.3,
            geoReliable = true,
            geoText = "测试路1号（门牌号）")
    val b = ScanResult.parse(r.toJson())!!
    assertEquals(r.barcode, b.barcode)
    assertEquals(r.lines, b.lines)
    assertEquals(r.photo, b.photo)
    assertContentEquals(r.boxes[0], b.boxes[0])
    assertEquals(r.cloudError, b.cloudError)
    assertTrue(b.waybillWeak && b.geoReliable)
    assertEquals(listOf(r.mode, r.tag, r.review, r.geoText), listOf(b.mode, b.tag, b.review, b.geoText))
    assertEquals(r.geo, b.geo)
  }

  @Test
  fun minimalAndBroken() {
    val b = ScanResult.parse(ScanResult(photo = "/p.jpg").toJson())!!
    assertEquals("/p.jpg", b.photo)
    assertNull(b.barcode)
    assertEquals(emptyList(), b.lines)
    assertNull(ScanResult.parse(null))
    assertNull(ScanResult.parse("不是 JSON"))
  }
}
