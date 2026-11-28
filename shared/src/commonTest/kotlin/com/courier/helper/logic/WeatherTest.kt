package com.courier.helper.logic

import com.courier.helper.logic.Weather.Day
import com.courier.helper.logic.Weather.Kind
import com.courier.helper.logic.Weather.Level
import com.courier.helper.logic.Weather.Live
import com.courier.helper.logic.Weather.Report
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class WeatherTest {
  private val today = Dates.day(0)
  private val tomorrow = Dates.day(1)

  private fun report(live: Live?, vararg days: Day, at: Long = 1_000_000L) = Report("测试区", live, days.toList(), at)

  @Test
  fun kinds() {
    assertEquals(Kind.SUNNY, Weather.kindOf("晴"))
    assertEquals(Kind.CLOUDY, Weather.kindOf("多云"))
    assertEquals(Kind.CLOUDY, Weather.kindOf("晴间多云"))
    assertEquals(Kind.OVERCAST, Weather.kindOf("阴"))
    assertEquals(Kind.RAIN, Weather.kindOf("小雨-中雨"))
    assertEquals(Kind.RAIN, Weather.kindOf("阵雨"))
    assertEquals(Kind.STORM, Weather.kindOf("雷阵雨"))
    assertEquals(Kind.STORM, Weather.kindOf("大暴雨"))
    assertEquals(Kind.SNOW, Weather.kindOf("雨夹雪"))
    assertEquals(Kind.FOG, Weather.kindOf("中度霾"))
    assertEquals(Kind.FOG, Weather.kindOf("浓雾"))
    assertEquals(Kind.WIND, Weather.kindOf("大风"))
    assertEquals(Kind.HOT, Weather.kindOf("热"))
    assertEquals(Kind.CLOUDY, Weather.kindOf("未知"))
  }

  @Test
  fun windLevels() {
    assertEquals(3, Weather.windLevel("≤3"))
    assertEquals(5, Weather.windLevel("4-5"))
    assertEquals(6, Weather.windLevel("6"))
    assertNull(Weather.windLevel(""))
  }

  @Test
  fun todayUsesLiveAndRange() {
    val r = report(Live("晴", 26, "东南", "≤3", "62"), Day(today, "晴", "多云", 30, 22, "东南", "≤3"))
    val v = Weather.view(r, today, today)!!
    assertEquals(Kind.SUNNY, v.kind)
    assertEquals("晴 26° · 今天 22~30°", v.text)
    assertEquals("26°", v.short)
    // 普通天气不提示
    assertNull(v.hint)
  }

  @Test
  fun tomorrowUsesForecastAndRainHint() {
    val r = report(Live("晴", 26), Day(today, "晴", "晴", 30, 22), Day(tomorrow, "中雨", "小雨", 22, 17))
    val v = Weather.view(r, tomorrow, today)!!
    assertEquals(Kind.RAIN, v.kind)
    assertEquals("明天 中雨 17~22°", v.text)
    assertEquals("明天有雨，备好防水袋", v.hint!!.short)
    assertEquals(Level.INFO, v.hint!!.level)
  }

  @Test
  fun todayRainLaterStillHints() {
    // 现在晴，夜里有雨：背景按现在画，提示照样给
    val r = report(Live("晴", 25), Day(today, "晴", "小雨", 28, 20))
    val v = Weather.view(r, today, today)!!
    assertEquals(Kind.SUNNY, v.kind)
    assertEquals("今天有雨，记得给快件套防水袋", v.hint!!.short)
  }

  @Test
  fun hotColdWind() {
    val hot = Weather.view(report(Live("晴", 33), Day(today, "晴", "晴", 36, 27)), today, today)!!
    assertEquals(Kind.HOT, hot.kind)
    assertEquals("高温，注意防暑多喝水", hot.hint!!.short)
    assertEquals(Level.WARN, hot.hint!!.level)

    val cold = Weather.view(report(null, Day(tomorrow, "晴", "晴", 9, 2)), tomorrow, today)!!
    assertEquals(Kind.COLD, cold.kind)
    assertTrue(cold.hint!!.short.startsWith("天冷"))

    val windy = Weather.view(report(Live("多云", 20, "北", "6"), Day(today, "多云", "多云", 22, 15, "北", "5-6")), today, today)!!
    assertEquals(Kind.WIND, windy.kind)
    assertTrue(windy.hint!!.short.startsWith("风大"))
  }

  @Test
  fun stormIsDangerAndWinsOverHeat() {
    val v = Weather.view(report(Live("雷阵雨", 31), Day(today, "雷阵雨", "多云", 36, 26)), today, today)!!
    assertEquals(Kind.STORM, v.kind)
    assertEquals(Level.DANGER, v.hint!!.level)
    assertTrue(v.hint!!.short.startsWith("雷阵雨"))
    val heavy = Weather.view(report(null, Day(tomorrow, "暴雨", "大雨", 26, 22)), tomorrow, today)!!
    assertEquals(Level.DANGER, heavy.hint!!.level)
    assertTrue(heavy.hint!!.short.startsWith("暴雨"))
  }

  @Test
  fun noDataForDay() {
    val r = report(Live("晴", 26), Day(today, "晴", "晴", 30, 22))
    assertNull(Weather.view(r, Dates.day(5), today))
    // 昨天：没有实时，也没有预报
    assertNull(Weather.view(r, Dates.day(-1), today))
  }

  @Test
  fun freshness() {
    val r = report(null, at = 10_000_000L)
    assertFalse(Weather.needsRefresh(r, 10_000_000L + 29 * 60_000L))
    assertTrue(Weather.needsRefresh(r, 10_000_000L + 31 * 60_000L))
    assertTrue(Weather.needsRefresh(null, 0))
    assertTrue(Weather.fresh(r, 10_000_000L + 5 * 3_600_000L))
    assertFalse(Weather.fresh(r, 10_000_000L + 7 * 3_600_000L))
    // 手机时间被往回调：别把将来时间的结果当新的
    assertTrue(Weather.needsRefresh(r, 1_000L))
  }

  @Test
  fun dayTags() {
    assertEquals("有雨" to Level.INFO, Weather.dayTag(Day(today, "多云", "小雨", 22, 17)))
    assertEquals("高温" to Level.WARN, Weather.dayTag(Day(today, "晴", "晴", 35, 26)))
    assertEquals("雷雨" to Level.DANGER, Weather.dayTag(Day(today, "雷阵雨", "阴", 30, 24)))
    assertNull(Weather.dayTag(Day(today, "多云", "阴", 25, 18)))
  }
}
