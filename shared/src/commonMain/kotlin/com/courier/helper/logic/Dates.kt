package com.courier.helper.logic

import kotlin.time.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime

object Dates {
  /** 本地日期字符串 yyyy-MM-dd，offsetDays=1 表示明天 */
  fun day(offsetDays: Int = 0): String = Clock.System.todayIn(TimeZone.currentSystemDefault()).plus(DatePeriod(days = offsetDays)).toString()

  fun label(day: String): String =
      when (day) {
        day(-1) -> "昨天"
        day(0) -> "今天"
        day(1) -> "明天"
        day(2) -> "后天"
        else -> day.substring(5)
      }

  private val WEEK =
      mapOf(
          DayOfWeek.MONDAY to "周一", DayOfWeek.TUESDAY to "周二", DayOfWeek.WEDNESDAY to "周三", DayOfWeek.THURSDAY to "周四",
          DayOfWeek.FRIDAY to "周五", DayOfWeek.SATURDAY to "周六", DayOfWeek.SUNDAY to "周日")

  private fun two(n: Int) = n.toString().padStart(2, '0')

  private fun local(ms: Long) = kotlin.time.Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())

  /** 「11月28日 周六」；看不懂的日期原样返回 */
  fun chineseDate(day: String): String =
      runCatching {
            val d = LocalDate.parse(day)
            "${d.month.ordinal + 1}月${d.day}日 ${WEEK.getValue(d.dayOfWeek)}"
          }
          .getOrDefault(day)

  /** 毫秒时间 → 「HH:mm」 */
  fun hm(ms: Long): String = local(ms).let { "${two(it.hour)}:${two(it.minute)}" }

  /** 毫秒时间 → 「M月d日 HH:mm」 */
  fun monthDayHm(ms: Long): String = local(ms).let { "${it.month.ordinal + 1}月${it.day}日 ${two(it.hour)}:${two(it.minute)}" }

  /** 现在是几点（0~23） */
  fun hourNow(): Int = kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).hour
}
