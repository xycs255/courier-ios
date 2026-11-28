package com.courier.helper.logic

import com.courier.helper.logic.PlaceMatch.Place
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class PlaceMatchTest {
  @Test
  fun landmarkFromAddress() {
    assertEquals("汇德国际大厦", PlaceMatch.landmarkOf("广东省广州市天河区黄埔大道西100号汇德国际大厦12楼1203"))
    assertEquals("汇德国际大厦", PlaceMatch.landmarkOf("广州市天河区汇德国际大厦A座1203"))
    assertEquals("丽景台西塔", PlaceMatch.landmarkOf("广东省广州市越秀区梅花村街道东兴北路75号丽景台西塔2301"))
    assertEquals("金沙众创中心", PlaceMatch.landmarkOf("广州市白云区环洲二路160号金沙众创中心(食唯鲜广州分公司)"))
    // 只有路名门牌：没有楼宇名
    assertNull(PlaceMatch.landmarkOf("广东省广州市天河区天河北路561号二层"))
    assertNull(PlaceMatch.landmarkOf("广州市越秀区东风西路197号"))
  }

  @Test
  fun differentBuildingsWithSameGenericWords() {
    assertFalse(PlaceMatch.matches("汇德国际大厦", "广州国际大厦"))
    assertTrue(PlaceMatch.matches("汇德国际大厦", "汇德国际大厦"))
    assertTrue(PlaceMatch.matches("汇德国际大厦", "汇德国际大厦(A座)"))
    assertTrue(PlaceMatch.matches("汇德国际大厦", "汇德国际"))
    assertFalse(PlaceMatch.matches("金沙众创中心", "金沙洲"))
  }

  @Test
  fun pickPrefersSameDistrictThenNearest() {
    val geo = GeoPoint(23.13, 113.32)
    val places =
        listOf(
            Place("广州国际大厦", GeoPoint(23.13, 113.32), "天河区"),
            Place("汇德国际大厦", GeoPoint(23.10, 113.20), "海珠区"),
            Place("汇德国际大厦", GeoPoint(23.135, 113.33), "天河区"),
        )
    val p = PlaceMatch.pick("汇德国际大厦", "天河区", places, geo)!!
    assertEquals("天河区", p.district)
    assertEquals(113.33, p.point.lng, 1e-9)
    // 都对不上：不硬挑一个
    assertNull(PlaceMatch.pick("汇德国际大厦", "天河区", places.take(1), geo))
  }
}
