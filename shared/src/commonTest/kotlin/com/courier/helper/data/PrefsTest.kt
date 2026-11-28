package com.courier.helper.data

import com.courier.helper.recognize.CloudProvider
import com.courier.helper.ui.ThemeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PrefsTest {
  @Test
  fun defaults() {
    val p = Prefs(MemoryKeyValueStore())
    assertEquals(TravelMode.RIDE, p.travelMode)
    assertEquals(7, p.retentionDays)
    assertTrue(p.autoSave && p.continuousScan && p.scanSound)
    assertFalse(p.privacyAgreed)
    assertEquals(CloudProvider.OFF, p.cloudProvider)
    assertEquals(ThemeMode.SYSTEM, p.ui.themeMode)
    assertTrue(p.ui.weather)
  }

  @Test
  fun amapKeyFallsBackToBuildKey() {
    val p = Prefs(MemoryKeyValueStore(), buildAmapKey = "BUILD")
    assertEquals("BUILD", p.amapKey)
    p.amapKey = "  MINE "
    assertEquals("MINE", p.amapKey)
    p.amapKey = ""
    assertEquals("BUILD", p.amapKey)
    assertEquals("", Prefs(MemoryKeyValueStore(), buildAmapKey = "YOUR_AMAP_KEY").amapKey)
  }

  @Test
  fun roundTrips() {
    val kv = MemoryKeyValueStore()
    val p = Prefs(kv)
    p.ui = p.ui.copy(themeMode = ThemeMode.DARK, uiScale = 5f, weatherMotion = false)
    p.travelMode = TravelMode.WALK
    p.retentionDays = 500
    p.city = " 广州 "
    // 换一个 Prefs 读同一份存储：值都在
    val q = Prefs(kv)
    assertEquals(ThemeMode.DARK, q.ui.themeMode)
    assertEquals(1.1f, q.ui.uiScale)
    assertFalse(q.ui.weatherMotion)
    assertEquals(TravelMode.WALK, q.travelMode)
    assertEquals(90, q.retentionDays)
    assertEquals("广州", q.city)
  }

  @Test
  fun cloudUsageCounts() {
    val p = Prefs(MemoryKeyValueStore())
    repeat(3) { p.countCloudUsage() }
    assertEquals(3, p.cloudUsageThisMonth)
  }
}
