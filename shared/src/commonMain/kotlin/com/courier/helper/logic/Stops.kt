package com.courier.helper.logic

import com.courier.helper.data.Parcel
import com.courier.helper.data.TravelMode
import com.courier.helper.data.metersPerMinute
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** 一个派送站点：同一地址（或相距很近）的多件快件合并派送 */
data class Stop(val parcels: List<Parcel>) {
  val first: Parcel
    get() = parcels.first()

  val point: GeoPoint
    get() = GeoPoint(first.lat!!, first.lng!!)

  /** 全部送达或异常：不再需要派送 */
  val delivered: Boolean
    get() = parcels.none { it.pending }

  val pendingCount: Int
    get() = parcels.count { it.pending }

  val exceptionCount: Int
    get() = parcels.count { !it.delivered && it.exception != null }

  /** 站点顺序：取组内最小的派送序号 */
  val seq: Int?
    get() = parcels.mapNotNull { it.seq }.minOrNull()
}

object Stops {
  /** 同一地点的判定距离（米） */
  private const val SAME_PLACE = 30.0

  private fun norm(a: String) = a.replace(Regex("[\\s,，。.()（）-]"), "")

  /** 把已定位的快件按地址合并成站点，保持输入顺序 */
  fun group(parcels: List<Parcel>): List<Stop> {
    val groups = mutableListOf<MutableList<Parcel>>()
    for (p in parcels.filter { it.located }) {
      val g =
          groups.firstOrNull { g ->
            val q = g.first()
            norm(q.address) == norm(p.address) ||
                RoutePlanner.haversine(GeoPoint(q.lat!!, q.lng!!), GeoPoint(p.lat!!, p.lng!!)) < SAME_PLACE
          }
      if (g != null) g += p else groups += mutableListOf(p)
    }
    return groups.map { Stop(it) }
  }

  /** 平均速度（米/分钟） */
  fun speed(mode: TravelMode) = mode.metersPerMinute

  /**
   * 依次到达各站的预计时间（毫秒时间戳）。
   * @param legs 起点→第 1 站、第 1 站→第 2 站……的距离（米）
   * @param parcelsPerStop 每站件数，每站停留 3 分钟，多一件加 1 分钟
   */
  fun etas(startMs: Long, legs: List<Double>, parcelsPerStop: List<Int>, mode: TravelMode): List<Long> {
    var t = startMs.toDouble()
    return legs.mapIndexed { i, d ->
      t += d / speed(mode) * 60_000
      val arrive = t.toLong()
      t += (3 + (parcelsPerStop.getOrElse(i) { 1 } - 1).coerceAtLeast(0)) * 60_000
      arrive
    }
  }

  /** 从 a 指向 b 的方位角（度，正北为 0，顺时针） */
  fun bearing(a: GeoPoint, b: GeoPoint): Double {
    val la1 = rad(a.lat)
    val la2 = rad(b.lat)
    val dl = rad(b.lng - a.lng)
    val y = sin(dl) * cos(la2)
    val x = cos(la1) * sin(la2) - sin(la1) * cos(la2) * cos(dl)
    return (deg(atan2(y, x)) + 360) % 360
  }

  /** a→b 的二次贝塞尔弧线（向行进方向右侧弯曲），用于路线概览 */
  fun curve(a: GeoPoint, b: GeoPoint, bend: Double = 0.18, n: Int = 24): List<GeoPoint> {
    val mx = (a.lng + b.lng) / 2
    val my = (a.lat + b.lat) / 2
    // 经度按纬度缩放，保证弯曲方向在地图上垂直于连线
    val k = cos(rad(my))
    val dx = (b.lng - a.lng) * k
    val dy = b.lat - a.lat
    val cx = mx + dy * bend / k
    val cy = my - dx * bend
    return (0..n).map { i ->
      val t = i.toDouble() / n
      val u = 1 - t
      GeoPoint(u * u * a.lat + 2 * u * t * cy + t * t * b.lat, u * u * a.lng + 2 * u * t * cx + t * t * b.lng)
    }
  }
}

private fun rad(d: Double): Double = d * kotlin.math.PI / 180

private fun deg(r: Double): Double = r * 180 / kotlin.math.PI
