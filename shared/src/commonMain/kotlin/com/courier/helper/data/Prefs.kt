package com.courier.helper.data

/**
 * 本机设置项。安卓存在 SharedPreferences（settings.xml，和以前的版本一样），iOS 存在 NSUserDefaults。
 * @param buildAmapKey 构建时写进 APP 的高德 Key（安卓来自 .env 的 AMAP_KEY），设置页没填时用它
 */
class Prefs(private val sp: KeyValueStore, private val buildAmapKey: String = "") {

  /** 上次自动检查更新的时间 */
  var lastUpdateCheck: Long
    get() = sp.getLong("lastUpdateCheck", 0L)
    set(v) = sp.edit { putLong("lastUpdateCheck", v) }

  /** 用户点了「忽略此版本」的版本（UpdateInfo.key） */
  var ignoredUpdate: String
    get() = sp.getString("ignoredUpdateKey", "") ?: ""
    set(v) = sp.edit { putString("ignoredUpdateKey", v) }

  /** 上次用的签收方式（签收页默认选中它） */
  var lastSignType: String
    get() = sp.getString("lastSignType", "") ?: ""
    set(v) = sp.edit { putString("lastSignType", v) }

  /** 网点查询：最近查过的网点代码（新的在前，最多 12 个） */
  var outletRecent: List<String>
    get() = (sp.getString("outletRecent", "") ?: "").split(',').filter { it.isNotBlank() }
    set(v) = sp.edit { putString("outletRecent", v.distinct().take(12).joinToString(",")) }

  /** 新手引导看完（或跳过）了 */
  var onboardingDone: Boolean
    get() = sp.getBoolean("onboardingDone", false)
    set(v) = sp.edit { putBoolean("onboardingDone", v) }

  var privacyAgreed: Boolean
    get() = sp.getBoolean("privacyAgreed", false)
    set(v) = sp.edit { putBoolean("privacyAgreed", v) }

  /** 设置页填写的 Key 优先，否则使用构建时 .env 中的 AMAP_KEY */
  var amapKey: String
    get() = sp.getString("amapKey", null)?.takeIf { it.isNotBlank() } ?: buildAmapKey.takeUnless { it == "YOUR_AMAP_KEY" }.orEmpty()
    set(v) = sp.edit { putString("amapKey", v.trim()) }

  /** 主题设置（主题模式、模糊、悬浮底栏、液态玻璃、返回手势、界面缩放） */
  var ui: com.courier.helper.ui.UiSettings
    get() {
      val d = com.courier.helper.ui.UiSettings()
      return com.courier.helper.ui.UiSettings(
          themeMode = runCatching { com.courier.helper.ui.ThemeMode.valueOf(sp.getString("ui.theme", d.themeMode.name)!!) }.getOrDefault(d.themeMode),
          blur = sp.getBoolean("ui.blur", d.blur),
          floatingBar = sp.getBoolean("ui.floatingBar", d.floatingBar),
          liquidGlass = sp.getBoolean("ui.liquidGlass", d.liquidGlass),
          predictiveBack = sp.getBoolean("ui.predictiveBack", d.predictiveBack),
          swipeBack = sp.getBoolean("ui.swipeBack", d.swipeBack),
          uiScale = com.courier.helper.ui.UiSettings.normalizeScale(sp.getFloat("ui.scale", d.uiScale)),
          outdoor = sp.getBoolean("ui.outdoor", d.outdoor),
          weather = sp.getBoolean("ui.weather", d.weather),
          weatherMotion = sp.getBoolean("ui.weatherMotion", d.weatherMotion))
    }
    set(v) =
        sp.edit {
          putString("ui.theme", v.themeMode.name)
          putBoolean("ui.blur", v.blur)
          putBoolean("ui.floatingBar", v.floatingBar)
          putBoolean("ui.liquidGlass", v.liquidGlass)
          putBoolean("ui.predictiveBack", v.predictiveBack)
          putBoolean("ui.swipeBack", v.swipeBack)
          putFloat("ui.scale", com.courier.helper.ui.UiSettings.normalizeScale(v.uiScale))
          putBoolean("ui.outdoor", v.outdoor)
          putBoolean("ui.weather", v.weather)
          putBoolean("ui.weatherMotion", v.weatherMotion)
        }

  /** 首页天气的本机缓存（JSON，见 WeatherStore） */
  var weatherCache: String
    get() = sp.getString("weatherCache", "") ?: ""
    set(v) = sp.edit { putString("weatherCache", v) }

  /** 「我的」页显示的称呼（如：张师傅），只存本机 */
  var courierName: String
    get() = sp.getString("courierName", "") ?: ""
    set(v) = sp.edit { putString("courierName", v.trim()) }

  /** 所在网点（如：天河北网点），只存本机 */
  var stationName: String
    get() = sp.getString("stationName", "") ?: ""
    set(v) = sp.edit { putString("stationName", v.trim()) }

  /** 默认城市，用于提高地址解析准确度 */
  var city: String
    get() = sp.getString("city", "") ?: ""
    set(v) = sp.edit { putString("city", v.trim()) }

  var travelMode: TravelMode
    get() = runCatching { TravelMode.valueOf(sp.getString("travelMode", "RIDE")!!) }.getOrDefault(TravelMode.RIDE)
    set(v) = sp.edit { putString("travelMode", v.name) }

  var retentionDays: Int
    get() = sp.getInt("retentionDays", 7)
    set(v) = sp.edit { putInt("retentionDays", v.coerceIn(1, 90)) }

  /** 扫码识别后信息完整、预核对通过时自动保存并继续扫下一件 */
  var autoSave: Boolean
    get() = sp.getBoolean("autoSave", true)
    set(v) = sp.edit { putBoolean("autoSave", v) }

  var continuousScan: Boolean
    get() = sp.getBoolean("continuousScan", true)
    set(v) = sp.edit { putBoolean("continuousScan", v) }

  /** 连续扫码时的提示音 */
  var scanSound: Boolean
    get() = sp.getBoolean("scanSound", true)
    set(v) = sp.edit { putBoolean("scanSound", v) }

  // ---------------- 云端识别（可选，每人用自己申请的 Key） ----------------

  var cloudProvider: com.courier.helper.recognize.CloudProvider
    get() = runCatching { com.courier.helper.recognize.CloudProvider.valueOf(sp.getString("cloudProvider", "OFF")!!) }.getOrDefault(com.courier.helper.recognize.CloudProvider.OFF)
    set(v) = sp.edit { putString("cloudProvider", v.name) }

  var baiduApiKey: String
    get() = sp.getString("baiduApiKey", "").orEmpty()
    set(v) = sp.edit { putString("baiduApiKey", v.trim()) }

  var baiduSecretKey: String
    get() = sp.getString("baiduSecretKey", "").orEmpty()
    set(v) = sp.edit { putString("baiduSecretKey", v.trim()) }

  var tencentSecretId: String
    get() = sp.getString("tencentSecretId", "").orEmpty()
    set(v) = sp.edit { putString("tencentSecretId", v.trim()) }

  var tencentSecretKey: String
    get() = sp.getString("tencentSecretKey", "").orEmpty()
    set(v) = sp.edit { putString("tencentSecretKey", v.trim()) }

  /** 百度 access_token 缓存 */
  val baiduToken =
      object : com.courier.helper.recognize.TokenStore {
        override var token: String
          get() = sp.getString("baiduToken", "").orEmpty()
          set(v) = sp.edit { putString("baiduToken", v) }

        override var expiresAt: Long
          get() = sp.getLong("baiduTokenExpires", 0)
          set(v) = sp.edit { putLong("baiduTokenExpires", v) }
      }

  /** 本月云端识别成功次数（按自然月重新计数，只做参考，以服务商控制台为准） */
  val cloudUsageThisMonth: Int
    get() = if (sp.getString("cloudUsageMonth", "") == month()) sp.getInt("cloudUsageCount", 0) else 0

  fun countCloudUsage() {
    val m = month()
    val n = if (sp.getString("cloudUsageMonth", "") == m) sp.getInt("cloudUsageCount", 0) else 0
    sp.edit {
      putString("cloudUsageMonth", m)
      putInt("cloudUsageCount", n + 1)
    }
  }

  private fun month() = com.courier.helper.logic.Dates.day(0).substring(0, 7)
}
