package com.courier.helper.logic

import com.courier.helper.amap.GeocodeResult
import com.courier.helper.amap.smartLocate
import com.courier.helper.logic.PlaceMatch.Place
import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

/** 地理编码把楼名模糊匹配错时，按名字搜到的地点纠正（高德接口用假的） */
class SmartLocateTest {
  private val wrong = GeocodeResult(GeoPoint(23.140, 113.330), reliable = true, level = "兴趣点", formatted = "广州国际大厦", city = "广州市", district = "天河区")
  private val address = "广东省广州市天河区黄埔大道西100号汇德国际大厦12楼1203"

  @Test
  fun nameSearchFixesFuzzyGeocode() = runBlocking {
    var keyword = ""
    val r =
        smartLocate(address, "广州", { _, _ -> wrong }) { k, _ ->
          keyword = k
          listOf(Place("广州国际大厦", GeoPoint(23.140, 113.330), "天河区"), Place("汇德国际大厦", GeoPoint(23.125, 113.345), "天河区", "黄埔大道西100号"))
        }
    assertEquals("汇德国际大厦", keyword)
    assertEquals(113.345, r.point.lng, 1e-9)
    assertTrue(r.reliable)
  }

  @Test
  fun noMatchingNameMarksUnreliable() = runBlocking {
    val r = smartLocate(address, "广州", { _, _ -> wrong }) { _, _ -> listOf(Place("广州国际大厦", GeoPoint(23.140, 113.330), "天河区")) }
    assertEquals(wrong.point, r.point)
    assertFalse(r.reliable)
  }

  @Test
  fun searchFailureKeepsGeocode() = runBlocking {
    val r = smartLocate(address, "广州", { _, _ -> wrong }) { _, _ -> error("没网") }
    assertEquals(wrong, r)
  }

  @Test
  fun plainStreetAddressSkipsSearch() = runBlocking {
    var searched = false
    val g = wrong.copy(level = "门牌号", formatted = "天河北路561号")
    val r = smartLocate("广州市天河区天河北路561号二层", "广州", { _, _ -> g }) { _, _ ->
      searched = true
      emptyList()
    }
    assertEquals(g, r)
    assertFalse(searched)
  }

  @Test
  fun roadAndNumberComeFirst() = runBlocking {
    // 道路门牌能精确定位：直接用，不再按楼名搜
    val asked = mutableListOf<String>()
    var searched = false
    val exact = GeocodeResult(GeoPoint(23.126, 113.344), reliable = true, level = "门牌号", formatted = "黄埔大道西100号", city = "广州市", district = "天河区")
    val r =
        smartLocate(address, "广州", { a, _ ->
          asked += a
          if (a == "广东省广州市天河区黄埔大道西100号") exact else wrong
        }) { _, _ ->
          searched = true
          emptyList()
        }
    // 门牌号和整条地址同时查，用门牌号那个结果
    assertTrue("广东省广州市天河区黄埔大道西100号" in asked)
    assertEquals(exact.point, r.point)
    assertFalse(searched)
  }

  @Test
  fun buildingNameWhenNoHouseNumber() = runBlocking {
    // 没写门牌号：按楼名搜
    var keyword = ""
    val r =
        smartLocate("广州市天河区汇德国际大厦A座1203", "广州", { _, _ -> wrong }) { k, _ ->
          keyword = k
          listOf(Place("汇德国际大厦", GeoPoint(23.125, 113.345), "天河区"))
        }
    assertEquals("汇德国际大厦", keyword)
    assertEquals(113.345, r.point.lng, 1e-9)
  }

  @Test
  fun roadNumberPart() {
    assertEquals("广东省广州市天河区黄埔大道西100号", PlaceMatch.roadNumberOf(address))
    assertEquals("广州市白云区环洲二路160号", PlaceMatch.roadNumberOf("广州市白云区环洲二路160号金沙众创中心(食唯鲜广州分公司)"))
    assertEquals(null, PlaceMatch.roadNumberOf("广州市天河区汇德国际大厦A座1203"))
  }
}
