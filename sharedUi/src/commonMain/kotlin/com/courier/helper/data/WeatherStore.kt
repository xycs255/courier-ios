package com.courier.helper.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.courier.helper.logic.Weather
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * 首页天气：高德天气（同一个高德 Key）。怎么查（城市、定位）由各平台传进来的 [fetch] 决定。
 * 打开 APP、回到首页时刷新，30 分钟内不重复请求；结果存在本机，没网时显示上次的（6 小时内）。
 */
class WeatherStore(
    private val prefs: Prefs,
    /** 查天气；拿不到（没定位、没填城市）返回 null，网络等出错抛异常（测试时换掉） */
    var fetch: suspend () -> Weather.Report?,
    /** 自动刷新；单元测试里不联网 */
    var auto: Boolean = true,
) {
  /** 最近一次结果（可能过期，显示前用 [Weather.fresh] 判断） */
  var report by mutableStateOf(load())
    private set

  /** 正在刷新（详情里的刷新按钮显示「正在刷新」） */
  var loading by mutableStateOf(false)
    private set

  private val lock = Mutex()

  /** 测试、预览用：直接放一份结果 */
  fun set(r: Weather.Report?) {
    report = r
    save(r)
  }

  /** 需要时刷新；[force] 忽略 30 分钟的间隔（详情里点刷新） */
  suspend fun refresh(force: Boolean = false) {
    if (prefs.amapKey.isBlank()) return
    if (!force && !Weather.needsRefresh(report, nowMillis())) return
    if (!lock.tryLock()) return
    try {
      loading = true
      val r = runCatching { fetch() }.getOrNull() ?: return
      report = r
      save(r)
    } finally {
      loading = false
      lock.unlock()
    }
  }

  private fun load(): Weather.Report? = runCatching { parse(prefs.weatherCache) }.getOrNull()

  private fun save(r: Weather.Report?) {
    prefs.weatherCache = r?.let(::toJson).orEmpty()
  }

  companion object {
    private val json = Json { ignoreUnknownKeys = true }

    fun toJson(r: Weather.Report): String =
        buildJsonObject {
              put("place", r.place)
              put("fetchedAt", r.fetchedAt)
              put("reportTime", r.reportTime)
              r.live?.let { l ->
                put(
                    "live",
                    buildJsonObject {
                      put("weather", l.weather)
                      put("temp", l.temp)
                      put("windDir", l.windDir)
                      put("windPower", l.windPower)
                      put("humidity", l.humidity)
                    })
              }
              put(
                  "days",
                  buildJsonArray {
                    r.days.forEach { d ->
                      add(
                          buildJsonObject {
                            put("date", d.date)
                            put("day", d.dayWeather)
                            put("night", d.nightWeather)
                            put("high", d.high)
                            put("low", d.low)
                            put("windDir", d.windDir)
                            put("windPower", d.windPower)
                          })
                    }
                  })
            }
            .toString()

    private fun JsonObject.prim(k: String): JsonPrimitive? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }

    private fun JsonObject.str(k: String) = prim(k)?.content.orEmpty()

    private fun JsonObject.int(k: String) = prim(k)?.intOrNull

    fun parse(s: String): Weather.Report? {
      if (s.isBlank()) return null
      val o = json.parseToJsonElement(s).jsonObject
      val live = (o["live"] as? JsonObject)?.let { l -> Weather.Live(l.str("weather"), l.int("temp"), l.str("windDir"), l.str("windPower"), l.str("humidity")) }
      val days =
          (o["days"]?.jsonArray ?: emptyList()).map { e ->
            val d = e.jsonObject
            Weather.Day(d.str("date"), d.str("day"), d.str("night"), d.int("high"), d.int("low"), d.str("windDir"), d.str("windPower"))
          }
      return Weather.Report(o.str("place"), live, days, o.prim("fetchedAt")?.longOrNull ?: 0L, o.str("reportTime"))
    }
  }
}
