package com.courier.helper.logic

import com.courier.helper.data.CheckStatus
import com.courier.helper.data.Parcel
import com.courier.helper.data.TravelMode

/** 首页列表筛选 */
enum class HomeFilter {
  ALL,
  PENDING,
  ATTENTION,
  DELIVERED,
}

/**
 * 问题标签：只有需要处理的件才显示。
 * [text] 完整原因（详情页用），[tag] 卡片上的短标签（2–5 个字，样稿 ㉔）。
 */
data class Problem(val text: String, val severe: Boolean, val tag: String = text)

sealed interface HomeRow {
  val key: String

  /** 待派站点（同地址合并），按派送顺序 */
  data class StopRow(val stop: Stop, val number: Int, val next: Boolean, val problem: Problem?) : HomeRow {
    override val key = "stop-${stop.first.id}"
  }

  /** 不在路线里的问题件：异常、未定位 */
  data class ProblemRow(val parcel: Parcel, val problem: Problem) : HomeRow {
    override val key = "problem-${parcel.id}"
  }

  data class DeliveredHeader(val count: Int, val expanded: Boolean) : HomeRow {
    override val key = "delivered-header"
  }

  data class DeliveredRow(val parcel: Parcel) : HomeRow {
    override val key = "delivered-${parcel.id}"
  }
}

data class HomeSummary(
    val total: Int,
    val delivered: Int,
    val pending: Int,
    val attention: Int,
    /** 剩余待派站点的估算距离（米）和预计送完时间 */
    val remainingMeters: Double,
    val finishAt: Long?,
)

object HomeModel {
  /** 某件快件需要处理的原因；没有问题返回 null */
  fun problemOf(p: Parcel, hm: (Long?) -> String = { "" }): Problem? {
    if (p.delivered) return null
    val issues = Verifier.decode(p.checkNotes)
    return when {
      p.exception != null -> Problem("异常 · ${p.exception} ${hm(p.exceptionAt)}".trim(), true, p.exception.orEmpty().take(6))
      !p.located -> Problem("未定位 · 点此校正", true, "未定位")
      p.checkStatus == CheckStatus.ERROR -> {
        val t = issues.firstOrNull { it.level == Level.ERROR }?.text
        Problem("核对异常 · ${t ?: "请检查"}", true, t?.let(::shortLabel) ?: "核对异常")
      }
      !p.geoReliable -> Problem("定位只到道路 · 点此校正", false, "只到道路")
      p.checkStatus == CheckStatus.WARN -> {
        val t = issues.firstOrNull { it.level == Level.WARN }?.text
        Problem("需留意 · ${t ?: "请检查"}", false, t?.let(::shortLabel) ?: "需留意")
      }
      else -> null
    }
  }

  /** 核对问题的短标签：卡片上只写几个字，完整原因放进详情页 */
  fun shortLabel(issue: String): String =
      when {
        issue.contains("缺少运单号") -> "缺运单号"
        issue.contains("运单号格式") -> "运单号存疑"
        issue.contains("可能拍错了面单") -> "运单号不符"
        issue.contains("登记地址的区县") -> "区县不符"
        issue.contains("缺少地址") -> "缺地址"
        issue.contains("缺少城市") -> "缺城市区县"
        issue.contains("缺少路名") -> "缺门牌"
        issue.contains("未定位") -> "未定位"
        issue.contains("只到道路") -> "只到道路"
        issue.startsWith("定位点在") -> "区不一致"
        issue.contains("不在默认城市") -> "不在本市"
        issue.contains("距离当天其他快件") -> "离得太远"
        issue.contains("电话号码") -> "电话有误"
        else -> issue.take(5)
      }

  /** 待派站点：已定位、未送达、无异常的件按地址合并，按派送顺序排列 */
  fun pendingStops(list: List<Parcel>): List<Stop> =
      Stops.group(list.filter { it.pending && it.located })
          .sortedWith(compareBy<Stop> { it.seq ?: Int.MAX_VALUE }.thenBy { it.first.createdAt })

  fun summary(list: List<Parcel>, mode: TravelMode, now: Long): HomeSummary {
    val stops = pendingStops(list)
    // 从第一站开始依次经过各站（不含到第一站的路程，首页没有实时位置）
    val legs = stops.map { it.point }.zipWithNext { a, b -> RoutePlanner.haversine(a, b) * 1.3 }
    val etas = if (stops.isEmpty()) emptyList() else Stops.etas(now, listOf(0.0) + legs, stops.map { it.pendingCount }, mode)
    return HomeSummary(
        total = list.size,
        delivered = list.count { it.delivered },
        pending = list.count { it.pending },
        attention = list.count { problemOf(it) != null },
        remainingMeters = legs.sum(),
        // 最后一站到达后还要停留派件
        finishAt = etas.lastOrNull()?.let { it + (3 + (stops.last().pendingCount - 1)) * 60_000L },
    )
  }

  fun rows(list: List<Parcel>, filter: HomeFilter, deliveredExpanded: Boolean, hm: (Long?) -> String = { "" }): List<HomeRow> {
    val rows = mutableListOf<HomeRow>()
    val stops = pendingStops(list)
    val stopRows =
        stops.mapIndexed { i, st ->
          HomeRow.StopRow(st, i + 1, next = i == 0, problem = st.parcels.firstNotNullOfOrNull { problemOf(it, hm) })
        }
    val problemRows =
        list.filter { !it.delivered && (it.exception != null || !it.located) }
            .map { HomeRow.ProblemRow(it, problemOf(it, hm)!!) }
    val delivered = list.filter { it.delivered }.sortedByDescending { it.deliveredAt ?: 0 }
    when (filter) {
      HomeFilter.ALL -> {
        rows += stopRows
        rows += problemRows
        if (delivered.isNotEmpty()) {
          rows += HomeRow.DeliveredHeader(delivered.size, deliveredExpanded)
          if (deliveredExpanded) rows += delivered.map { HomeRow.DeliveredRow(it) }
        }
      }
      HomeFilter.PENDING -> rows += stopRows
      HomeFilter.ATTENTION -> {
        rows += stopRows.filter { it.problem != null }
        rows += problemRows
      }
      HomeFilter.DELIVERED -> rows += delivered.map { HomeRow.DeliveredRow(it) }
    }
    return rows
  }
}
