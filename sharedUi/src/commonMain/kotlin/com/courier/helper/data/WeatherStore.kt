package com.courier.helper.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.courier.helper.logic.Weather
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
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
    /** 一次刷新最长等多久（测试时缩短） */
    private val timeoutMs: Long = FETCH_TIMEOUT_MS,
) {
  /** 最近一次结果（可能过期，显示前用 [Weather.fresh] 判断） */
  var report by mutableStateOf(load())
    private set

  /** 正在刷新（详情里的刷新按钮显示「正在刷新」） */
  var loading by mutableStateOf(false)
    private set

  /**
   * 最近一次刷新失败的原因（给人看的一句话）；成功清空。
   * 以前失败被整个吞掉，首页上没有任何提示：用户只看到「没有天气」，分不清是 Key、定位、网络还是别的。
   */
  var error by mutableStateOf<String?>(null)
    private set

  /**
   * 首页要不要把失败原因亮出来（[error] 非空时在首页给一个可点重试的提示）。
   * 默认关：安卓没取到天气时首页保持原样；iOS 的服务打开它（iOS 上天气没取到是最常见的「动画不显示」原因）。
   */
  var showFailureOnHome: Boolean = false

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
      // 外面再套一层超时：平台那边的查询挂住（高德回调一直不来）时，锁和「正在刷新」也会放开，下次还能再试。
      // 安卓自己的查询有 20 秒超时，比这里短，所以安卓的行为不变
      val r =
          try {
            withTimeoutOrNull(timeoutMs) { fetch() ?: throw NoPlaceException() }
          } catch (e: TimeoutCancellationException) {
            // 平台里自己的超时（安卓高德查询 20 秒）也是 CancellationException，但不是本协程被取消：当作失败记下原因
            error = TIMEOUT_MSG
            return
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            error = describe(e)
            return
          }
      if (r == null) {
        error = TIMEOUT_MSG
        return
      }
      error = null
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

  /** 没拿到查询的城市：没给定位权限、设置里也没填派送城市 */
  private class NoPlaceException : Exception(NO_PLACE)

  companion object {
    /** 一次刷新最长等多久 */
    const val FETCH_TIMEOUT_MS = 30_000L

    const val TIMEOUT_MSG = "查询超时，请检查网络（iPhone：设置 → 蜂窝网络 里要允许派件助手使用）"

    const val NO_PLACE = "没有可查的城市：请允许定位，或在设置里填派送城市"

    /** 失败原因的文案（高德的错误本来就带中文说明，其余给一句通用的） */
    internal fun describe(e: Throwable): String = e.message?.takeIf { it.isNotBlank() } ?: "天气没取到，请检查网络和高德 Key"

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
