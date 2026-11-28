package com.courier.helper.logic

import com.courier.helper.data.TravelMode
import com.courier.helper.data.metersPerMinute

/** 一次定位结果：位置和精度（米） */
data class LocationFix(val point: GeoPoint, val accuracy: Float = 0f)

/**
 * 详情页实时定位：位置每几秒更新一次，但道路路线不必每次都重新请求（省流量、省高德配额）。
 * 走出一段距离后才重新规划；中间按「离终点的直线距离」比例缩放上次的道路距离和用时，数字平滑变化。
 */
object LiveRoute {
  /** 离送货地多近算「已到附近」（米） */
  const val ARRIVED_METERS = 50.0

  /** 离上次规划起点超过这么远才重新规划（米） */
  const val REROUTE_METERS = 100.0

  /** 两次重新规划至少间隔（毫秒） */
  const val REROUTE_INTERVAL_MS = 15_000L

  /** 精度比这还差的定位点不采用（米），第一次定位除外 */
  const val MAX_ACCURACY = 150f

  fun accept(fix: LocationFix, hasPosition: Boolean): Boolean = !hasPosition || fix.accuracy <= MAX_ACCURACY

  fun shouldReroute(me: GeoPoint, routeFrom: GeoPoint?, routeAt: Long, now: Long, modeChanged: Boolean): Boolean =
      routeFrom == null || modeChanged ||
          (RoutePlanner.haversine(me, routeFrom) > REROUTE_METERS && now - routeAt >= REROUTE_INTERVAL_MS)

  /**
   * 剩余距离（米）和用时（分钟）。
   * 有道路路线时：道路距离 × (当前离终点直线距离 / 规划时离终点直线距离)；否则直线 × 1.3 估算。
   */
  fun remaining(me: GeoPoint, dest: GeoPoint, legDistance: Double?, legSeconds: Double?, routeFrom: GeoPoint?, mode: TravelMode): Pair<Double, Double> {
    val straight = RoutePlanner.haversine(me, dest)
    if (legDistance != null && routeFrom != null) {
      val base = RoutePlanner.haversine(routeFrom, dest).coerceAtLeast(1.0)
      val ratio = (straight / base).coerceIn(0.0, 1.5)
      val meters = legDistance * ratio
      val minutes = legSeconds?.takeIf { it > 0 }?.let { it * ratio / 60 } ?: (meters / mode.metersPerMinute)
      return meters to minutes
    }
    val meters = straight * 1.3
    return meters to meters / mode.metersPerMinute
  }

  fun arrived(me: GeoPoint, dest: GeoPoint): Boolean = RoutePlanner.haversine(me, dest) <= ARRIVED_METERS
}
