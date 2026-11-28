package com.courier.helper.amap

import com.courier.helper.logic.GeoPoint
import kotlinx.coroutines.async

/** 地址定位的结果（高德地理编码 / 地点搜索） */
data class GeocodeResult(val point: GeoPoint, val reliable: Boolean, val level: String, val formatted: String, val city: String = "", val district: String = "")

data class Regeo(val formatted: String, val city: String, val district: String, val adCode: String = "")

/** @param duration 预计用时（秒） */
data class RouteLeg(val points: List<GeoPoint>, val distance: Double, val duration: Double = 0.0)

/** 地理编码精确到门牌这一级（「兴趣点」不算：它可能是模糊匹配到的别的楼） */
private val NUMBER_LEVELS = setOf("门牌号", "单元号", "楼栋", "楼号")

/**
 * 定位顺序（单独成函数，测试时可以换掉高德接口）：
 * 1. 地址里有「道路 + 门牌号」：只拿这部分去定位，高德能精确到门牌就用它；
 * 2. 没有门牌号，或门牌号定位不到：按填写的楼栋 / 小区名搜地点，名字的特征部分对得上才用（同区优先）；
 * 3. 都不行：用整条地址的地理编码结果；搜到了地点却名字都对不上、地理编码又说是「兴趣点」时，标成不可靠让快递员校正。
 */
suspend fun smartLocate(
    address: String,
    city: String,
    geocode: suspend (String, String) -> GeocodeResult,
    searchPoi: suspend (String, String) -> List<com.courier.helper.logic.PlaceMatch.Place>,
): GeocodeResult {
  val roadNumber = com.courier.helper.logic.PlaceMatch.roadNumberOf(address)
  val landmark = com.courier.helper.logic.PlaceMatch.landmarkOf(address)
  // 1. 道路 + 门牌号优先（没有楼栋名时整条地址和它基本一样，直接按整条地址查，省一次调用）。
  //    门牌号和整条地址两次查询同时发出，省掉一次网络等待
  val (byNumber, g) =
      kotlinx.coroutines.coroutineScope {
        val n = if (roadNumber != null && landmark != null) async { runCatching { geocode(roadNumber, city) }.getOrNull() } else null
        val full = async { runCatching { geocode(address, city) } }
        n?.await() to full.await()
      }
  if (byNumber != null && byNumber.level in NUMBER_LEVELS) return byNumber.copy(reliable = true)
  // 没有楼栋名：整条地址就是道路门牌（加楼层房号），按原样用
  if (landmark == null) return g.getOrThrow()
  val geo = g.getOrNull() ?: byNumber
  // 2. 按楼栋 / 小区名搜地点。城市：设置里的默认城市，没有就用地理编码得到的城市
  val searchCity = city.ifBlank { geo?.city.orEmpty() }
  val places = runCatching { searchPoi(landmark, searchCity) }.getOrDefault(emptyList())
  val district = com.courier.helper.logic.Verifier.districtOf(address)
  val p = com.courier.helper.logic.PlaceMatch.pick(landmark, district, places, geo?.point)
  if (p == null) {
    // 3. 整条地址的结果（整条地址查不到时退回门牌号那次的结果）
    val r = g.getOrNull() ?: byNumber ?: g.getOrThrow()
    return if (places.isNotEmpty() && r.level == "兴趣点") r.copy(reliable = false) else r
  }
  return GeocodeResult(
      point = p.point,
      reliable = true,
      level = "兴趣点",
      formatted = listOf(p.address, p.name).filter { it.isNotBlank() }.joinToString(" "),
      city = geo?.city ?: searchCity,
      district = p.district.ifBlank { geo?.district.orEmpty() })
}
