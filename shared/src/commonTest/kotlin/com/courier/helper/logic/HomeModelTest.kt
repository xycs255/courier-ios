package com.courier.helper.logic

import com.courier.helper.data.CheckStatus
import com.courier.helper.data.Parcel
import com.courier.helper.data.TravelMode
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class HomeModelTest {
  private val d = "2026-11-24"
  private fun p(id: Long, addr: String, seq: Int?, lat: Double? = 23.14, lng: Double? = 113.33, block: Parcel.() -> Parcel = { this }) =
      Parcel(id = id, waybillNo = "SF$id", name = "N$id", address = addr, deliveryDate = d, lat = lat, lng = lng, geoReliable = true, seq = seq, checkStatus = CheckStatus.OK).block()

  private val list =
      listOf(
          p(1, "天河北路561号", 1),
          p(2, "天河北路561号", 1),
          p(3, "东兴北路75号", 2, 23.13, 113.29),
          p(4, "东风西路197号", 3, 23.129, 113.262) { copy(geoReliable = false) },
          p(5, "某小区", null, null, null),
          p(6, "北京路1号", null, 23.125, 113.27) { copy(exception = "联系不上收件人") },
          p(7, "教工路18号", 4, 23.12, 113.28) { copy(delivered = true, deliveredAt = 10) },
      )

  @Test
  fun allRowsOrder() {
    val rows = HomeModel.rows(list, HomeFilter.ALL, deliveredExpanded = false)
    val stops = rows.filterIsInstance<HomeRow.StopRow>()
    assertEquals(listOf(2, 1, 1), stops.map { it.stop.parcels.size })
    assertTrue(stops[0].next)
    assertNull(stops[0].problem)
    assertEquals("定位只到道路 · 点此校正", stops[2].problem!!.text)
    val problems = rows.filterIsInstance<HomeRow.ProblemRow>()
    assertEquals(listOf(5L, 6L), problems.map { it.parcel.id })
    assertTrue(problems[1].problem.text.startsWith("异常 · 联系不上收件人"))
    assertEquals(HomeRow.DeliveredHeader(1, false), rows.last())
  }

  @Test
  fun filters() {
    assertEquals(3, HomeModel.rows(list, HomeFilter.PENDING, false).size)
    val attention = HomeModel.rows(list, HomeFilter.ATTENTION, false)
    assertEquals(3, attention.size) // 定位不准的站 + 未定位 + 异常
    assertEquals(listOf(7L), HomeModel.rows(list, HomeFilter.DELIVERED, false).map { (it as HomeRow.DeliveredRow).parcel.id })
    assertEquals(1, HomeModel.rows(list, HomeFilter.ALL, true).count { it is HomeRow.DeliveredRow })
  }

  @Test
  fun summary() {
    val s = HomeModel.summary(list, TravelMode.RIDE, now = 0)
    assertEquals(7, s.total)
    assertEquals(1, s.delivered)
    assertEquals(5, s.pending)
    assertEquals(3, s.attention)
    assertTrue(s.remainingMeters > 0)
    assertTrue(s.finishAt!! > 0)
  }
}
