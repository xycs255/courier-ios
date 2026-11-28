package com.courier.helper.recognize

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class BarcodeCropTest {
  @Test
  fun cropsAreaAboveWaybillLine() {
    // 「运单号 SF…」这行：x 300–1000，y 600–640
    val box = floatArrayOf(300f, 600f, 1000f, 600f, 1000f, 640f, 300f, 640f)
    val rs = BarcodeCrop.regions(box, 1500, 2000)
    assertEquals(2, rs.size)
    val r = rs[0]
    // 正上方：包含这行上面 5 倍行高的区域，左右各放宽 1/4
    assertEquals(125, r[0])
    assertEquals(400, r[1])
    assertEquals(1175, r[2])
    assertTrue(r[3] in 600..650)
    // 第二个区域更大，且夹在图内
    assertTrue(rs[1][0] >= 0 && rs[1][1] >= 0 && rs[1][2] <= 1500 && rs[1][3] <= 2000)
  }

  @Test
  fun verticalLineIsSkipped() {
    val box = floatArrayOf(100f, 100f, 130f, 100f, 130f, 800f, 100f, 800f)
    assertTrue(BarcodeCrop.regions(box, 1500, 2000).isEmpty())
  }

  @Test
  fun scaleUpSmallCrops() {
    assertEquals(2f, BarcodeCrop.scaleFor(700), 0.01f)
    assertEquals(3f, BarcodeCrop.scaleFor(200), 0.01f)
    assertEquals(1f, BarcodeCrop.scaleFor(2000), 0.01f)
  }
}
