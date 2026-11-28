package com.courier.helper.logic

import com.courier.helper.data.Parcel
import com.courier.helper.data.TravelMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class StopsTest {
  private fun p(id: Long, addr: String, lat: Double?, lng: Double?, delivered: Boolean = false) =
      Parcel(id = id, waybillNo = "SF$id", address = addr, deliveryDate = "2026-11-24", lat = lat, lng = lng, delivered = delivered)

  @Test
  fun groupsSameAddressAndNearbyPoints() {
    val stops =
        Stops.group(
            listOf(
                p(1, "天河北路561号二层", 23.140, 113.330),
                p(2, "天河北路 561号 二层", 23.1405, 113.3305),
                p(3, "天河北路561号旁边", 23.14001, 113.33001), // 不同写法但 30 米内
                p(4, "越秀区梅花村", 23.130, 113.290),
                p(5, "未定位", null, null)))
    assertEquals(listOf(3, 1), stops.map { it.parcels.size })
    assertEquals(3, stops[0].pendingCount)
  }

  @Test
  fun etas() {
    val e = Stops.etas(0, listOf(2500.0, 500.0), listOf(4, 1), TravelMode.RIDE)
    // 2500m / 250m/min = 10 分钟；停留 3+3 分钟；500m = 2 分钟
    assertEquals(listOf(10 * 60_000L, 18 * 60_000L), e)
  }

  @Test
  fun bearing() {
    assertEquals(0.0, Stops.bearing(GeoPoint(23.0, 113.0), GeoPoint(24.0, 113.0)), 0.5)
    assertEquals(90.0, Stops.bearing(GeoPoint(23.0, 113.0), GeoPoint(23.0, 114.0)), 0.5)
  }

  @Test
  fun curveEndsAtPoints() {
    val a = GeoPoint(23.0, 113.0)
    val b = GeoPoint(23.0, 113.1)
    val c = Stops.curve(a, b)
    assertEquals(a, c.first())
    assertEquals(b.lat, c.last().lat, 1e-12)
    // 向东行进，弧线向右（南）弯
    assertTrue(c[c.size / 2].lat < 23.0)
  }
}

class FormatTest {
  @kotlin.test.Test
  fun fixedMatchesJvmFormat() {
    for (x in listOf(0.0, 1.25, 1.35, 2.449, 12.05, -3.14159, 999.95, 0.04, 1234.5678)) {
      for (d in 0..2) {
        val expected = when (d) { 0 -> listOf("0","1","1","2","12","-3","1000","0","1235"); 1 -> listOf("0.0","1.3","1.4","2.4","12.1","-3.1","1000.0","0.0","1234.6"); else -> listOf("0.00","1.25","1.35","2.45","12.05","-3.14","999.95","0.04","1234.57") }
        kotlin.test.assertEquals(expected[listOf(0.0, 1.25, 1.35, 2.449, 12.05, -3.14159, 999.95, 0.04, 1234.5678).indexOf(x)], fixed(x, d), "$x / $d")
      }
    }
  }
}
