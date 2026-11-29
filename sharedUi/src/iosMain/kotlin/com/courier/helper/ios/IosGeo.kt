package com.courier.helper.ios

import com.courier.helper.amap.GeocodeResult
import com.courier.helper.amap.Regeo
import com.courier.helper.amap.RouteLeg
import com.courier.helper.amap.smartLocate
import com.courier.helper.data.TravelMode
import com.courier.helper.data.nowMillis
import com.courier.helper.logic.GeoPoint
import com.courier.helper.logic.LocationFix
import com.courier.helper.logic.PlaceMatch
import com.courier.helper.logic.Weather
import com.courier.helper.ui.GeoServices
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** 高德错误码 → 给快递员看的说明（和安卓一样） */
internal fun amapError(code: Int, msg: String?): String =
    when (code) {
      1001, 1002, 1008, 1012 -> "高德 Key 无效或与 Bundle ID 不匹配，请在设置中检查 Key"
      1013, 1903 -> "高德 Key 被禁用或无此服务权限"
      1802, 1806, 1902 -> "网络异常，请检查网络连接"
      1007, 1810 -> "高德接口调用超出配额"
      else -> "地图服务错误（$code）${msg.orEmpty()}"
    }

/** 高德返回的地址级别里能精确到楼的（和安卓的 RELIABLE_LEVELS 一样） */
private val RELIABLE_LEVELS = setOf("门牌号", "兴趣点", "单元号", "楼栋", "楼号")

/** 高德搜索的错误（带错误码，检测 Key 时要用） */
internal class AmapException(val code: Int, message: String) : IllegalStateException(message)

/** 把高德的回调接口包成挂起函数（在主线程调用高德） */
private suspend fun <T> amapCall(start: ((T) -> Unit, (Int, String?) -> Unit) -> Unit): T =
    withContext(Dispatchers.Main) {
      suspendCancellableCoroutine { cont ->
        start({ if (cont.isActive) cont.resume(it) }, { code, msg -> if (cont.isActive) cont.resumeWith(Result.failure(AmapException(code, amapError(code, msg)))) })
      }
    }

/** iOS 的定位、路线、搜索、天气：都经过 [AmapBridge] 调高德 iOS SDK */
internal class IosGeo(private val bridge: AmapBridge) : GeoServices {
  suspend fun geocode(address: String, city: String): GeocodeResult =
      amapCall { ok, fail ->
        bridge.geocode(address, city) { list, code, msg ->
          if (code != 0) fail(code, msg)
          else {
            val a = list.firstOrNull()
            if (a == null) fail(-2, null) else ok(GeocodeResult(GeoPoint(a.lat, a.lng), a.level in RELIABLE_LEVELS, a.level, a.formatted, a.city, a.district))
          }
        }
      }

  suspend fun searchPoi(keyword: String, city: String): List<PlaceMatch.Place> =
      amapCall { ok, fail ->
        bridge.searchPoi(keyword, city) { list, code, msg ->
          if (code != 0) fail(code, msg) else ok(list.map { PlaceMatch.Place(it.name, GeoPoint(it.lat, it.lng), it.district, it.address) })
        }
      }

  override suspend fun searchPlaces(keyword: String, city: String) = searchPoi(keyword, city)

  override suspend fun locate(address: String, city: String): GeocodeResult =
      try {
        smartLocate(address, city, { a, c -> geocode(a, c) }, { k, c -> searchPoi(k, c) })
      } catch (e: AmapException) {
        if (e.code == -2) throw IllegalStateException("没有找到这个地址，请补充或在地图上选点") else throw e
      }

  suspend fun regeo(p: GeoPoint): Regeo =
      amapCall { ok, fail ->
        bridge.regeo(p.lat, p.lng) { r, code, msg ->
          // 直辖市的 city 为空，用省份代替
          if (code != 0 || r == null) fail(code, msg) else ok(Regeo(r.formatted, r.city.ifBlank { r.province }, r.district, r.adCode))
        }
      }

  override suspend fun reverseGeocode(p: GeoPoint): String = runCatching { regeo(p).formatted }.getOrDefault("")

  override suspend fun currentLocation(): GeoPoint = currentLocation(coarse = false)

  suspend fun currentLocation(coarse: Boolean): GeoPoint =
      amapCall { ok, fail ->
        bridge.locateOnce(coarse) { lat, lng, _, code, msg -> if (code != 0) fail(code, msg ?: "定位失败") else ok(GeoPoint(lat, lng)) }
      }

  override fun locationFixes(): Flow<LocationFix> = callbackFlow {
    val handle = withContext(Dispatchers.Main) { bridge.startLocationUpdates { lat, lng, acc -> trySend(LocationFix(GeoPoint(lat, lng), acc.toFloat())) } }
    awaitClose { com.courier.helper.ui.onMain { handle.cancel() } }
  }

  override suspend fun route(from: GeoPoint, to: GeoPoint, mode: TravelMode): RouteLeg =
      amapCall { ok, fail ->
        val m = when (mode) {
          TravelMode.DRIVE -> 0
          TravelMode.WALK -> 1
          TravelMode.RIDE -> 2
        }
        bridge.route(from.lat, from.lng, to.lat, to.lng, m) { pts, dist, dur, code, msg ->
          if (code != 0) fail(code, msg)
          else if (pts.size < 4) fail(-3, "未找到路线")
          else ok(RouteLeg(pts.chunked(2).map { GeoPoint(it[0], it[1]) }, dist, dur))
        }
      }

  /** 道路距离矩阵：每个终点一次请求，点太多时返回 null（改用直线距离，和安卓一样） */
  override suspend fun distanceMatrix(nodes: List<GeoPoint>): Array<DoubleArray>? {
    if (nodes.size < 2 || nodes.size > MATRIX_MAX_POINTS + 1) return null
    val n = nodes.size
    val m = Array(n) { DoubleArray(n) }
    val origins = nodes.flatMap { listOf(it.lat, it.lng) }
    for (j in 0 until n) {
      val meters = amapCall<List<Double>> { ok, fail -> bridge.distances(origins, nodes[j].lat, nodes[j].lng) { d, code, msg -> if (code != 0) fail(code, msg) else ok(d) } }
      if (meters.size < n) return null
      for (i in 0 until n) m[i][j] = if (i == j) 0.0 else if (meters[i] >= 0) meters[i] else 1e9
    }
    return m
  }

  /** 天气（实时 + 4 天预报），两个都失败才抛异常 */
  suspend fun weather(city: String): Weather.Report {
    val live = runCatching { amapCall<AmapWeather> { ok, fail -> bridge.weather(city, false) { r, code, msg -> if (code != 0 || r == null) fail(code, msg) else ok(r) } } }
    val fc = runCatching { amapCall<AmapWeather> { ok, fail -> bridge.weather(city, true) { r, code, msg -> if (code != 0 || r == null) fail(code, msg) else ok(r) } } }
    val l = live.getOrNull()?.live
    val f = fc.getOrNull()
    if (l == null && f == null) throw fc.exceptionOrNull() ?: IllegalStateException("没有拿到天气")
    fun int(s: String?) = s?.trim()?.toDoubleOrNull()?.let { kotlin.math.round(it).toInt() }
    return Weather.Report(
        place = listOfNotNull(live.getOrNull()?.city, f?.city).firstOrNull { it.isNotBlank() }.orEmpty(),
        live = l?.let { Weather.Live(it.weather, int(it.temperature), it.windDirection, it.windPower, it.humidity) },
        days = f?.days.orEmpty().map { Weather.Day(it.date, it.dayWeather, it.nightWeather, int(it.dayTemp), int(it.nightTemp), it.dayWindDirection, it.dayWindPower) },
        fetchedAt = nowMillis(),
        reportTime = l?.reportTime ?: f?.reportTime.orEmpty())
  }

  /** 查一次地址看 Key 能不能用：null 可以用；否则高德错误码（拿不到时为 -1） */
  suspend fun checkKey(): Int? =
      try {
        geocode("天安门", "北京")
        null
      } catch (e: AmapException) {
        if (e.code > 0) e.code else -1
      } catch (e: Exception) {
        -1
      }

  companion object {
    /** 和安卓一样：超过这么多点就不算道路距离 */
    const val MATRIX_MAX_POINTS = 40
  }
}
