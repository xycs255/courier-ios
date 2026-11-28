package com.courier.helper.logic

import com.courier.helper.data.TravelMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class LiveRouteTest {
  private val dest = GeoPoint(23.1405, 113.3290)
  /** 往北偏移若干米 */
  private fun north(p: GeoPoint, m: Double) = GeoPoint(p.lat + m / 111_195.0, p.lng)

  @Test
  fun reroutesOnlyAfterMovingFarEnoughAndWaiting() {
    val from = north(dest, 1000.0)
    assertTrue(LiveRoute.shouldReroute(from, null, 0, 0, false))
    // 走了 50 米：不重新规划
    assertFalse(LiveRoute.shouldReroute(north(dest, 950.0), from, 0, 60_000, false))
    // 走了 200 米但距上次只有 5 秒：先不规划
    assertFalse(LiveRoute.shouldReroute(north(dest, 800.0), from, 0, 5_000, false))
    assertTrue(LiveRoute.shouldReroute(north(dest, 800.0), from, 0, 20_000, false))
    // 换了出行方式：立即重新规划
    assertTrue(LiveRoute.shouldReroute(north(dest, 990.0), from, 0, 1_000, true))
  }

  @Test
  fun remainingScalesRoadDistance() {
    val from = north(dest, 1000.0)
    // 道路 1400 米、7 分钟；走到一半时剩约 700 米、3.5 分钟
    val (m, min) = LiveRoute.remaining(north(dest, 500.0), dest, 1400.0, 420.0, from, TravelMode.RIDE)
    assertEquals(700.0, m, 5.0)
    assertEquals(3.5, min, 0.05)
    // 没有道路路线：直线 × 1.3
    val (m2, _) = LiveRoute.remaining(north(dest, 500.0), dest, null, null, null, TravelMode.RIDE)
    assertEquals(650.0, m2, 5.0)
  }

  @Test
  fun arrivalAndAccuracy() {
    assertTrue(LiveRoute.arrived(north(dest, 30.0), dest))
    assertFalse(LiveRoute.arrived(north(dest, 80.0), dest))
    assertTrue(LiveRoute.accept(LocationFix(dest, 500f), hasPosition = false))
    assertFalse(LiveRoute.accept(LocationFix(dest, 500f), hasPosition = true))
    assertTrue(LiveRoute.accept(LocationFix(dest, 20f), hasPosition = true))
  }
}
