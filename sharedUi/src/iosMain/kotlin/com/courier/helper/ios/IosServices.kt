package com.courier.helper.ios

import com.courier.helper.CourierCore
import com.courier.helper.data.AppDatabase
import com.courier.helper.data.Backup
import com.courier.helper.data.Prefs
import com.courier.helper.data.UserDefaultsStore
import com.courier.helper.data.WeatherStore
import com.courier.helper.data.create
import com.courier.helper.data.nowMillis
import com.courier.helper.logic.AmapKey
import com.courier.helper.recognize.RecognizeStats
import com.courier.helper.ui.AppServices
import com.courier.helper.ui.GeoServices
import com.courier.helper.ui.LabelRecognizer
import com.courier.helper.ui.UpdateFeature
import kotlin.experimental.ExperimentalNativeApi
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSBundle
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIDevice

/** APP 的 Documents 目录（数据库、照片、自动备份都在这里） */
internal fun documentsDir(): Path {
  val dir = NSFileManager.defaultManager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first() as NSURL
  return requireNotNull(dir.path).toPath()
}

/**
 * iOS 版的 APP 级对象（安卓是 CourierApp）：数据库、设置、核对逻辑、天气、面单识别、高德服务。
 * [amap] 由 iOS 工程里的 Swift 代码提供（高德 iOS SDK）。
 */
class IosServices(private val amap: AmapBridge) : AppServices {
  private val fs = FileSystem.SYSTEM
  private val docs = documentsDir()
  private val crashFile = docs / "last_crash.txt"

  /** 后台任务出现意外异常时只记下来，不让整个 APP 崩掉 */
  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> println("后台任务失败：$e") })

  override val db: AppDatabase by lazy { AppDatabase.create() }

  /** Info.plist 里可以放一个内置高德 Key（AmapKey），没有就让用户自己填 */
  override val prefs: Prefs by lazy { Prefs(UserDefaultsStore(), (NSBundle.mainBundle.objectForInfoDictionaryKey("AmapKey") as? String).orEmpty()) }

  private val iosGeo = IosGeo(amap)

  override val geo: GeoServices get() = iosGeo

  override val recognizer: LabelRecognizer by lazy { IosRecognizer(docs / "photos") }

  val backup by lazy { Backup(db, docs) }

  override val core: CourierCore by lazy {
    CourierCore(
        db = db,
        prefs = prefs,
        backup = backup,
        photoDir = docs / "photos",
        scope = appScope,
        appVersion = appVersion,
        geocoder = { a, c -> iosGeo.locate(a, c) },
        regeo = { iosGeo.regeo(it) })
  }

  override val weather: WeatherStore by lazy { WeatherStore(prefs, fetch = { fetchWeather() }).also { it.showFailureOnHome = true } }

  /** 有定位权限按当前位置的区县，否则用设置里的派送城市 */
  private suspend fun fetchWeather(): com.courier.helper.logic.Weather.Report? {
    val status = platform.CoreLocation.CLLocationManager().authorizationStatus
    val granted = status == platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse || status == platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
    val city =
        (if (granted) runCatching { kotlinx.coroutines.withTimeout(12_000) { iosGeo.regeo(iosGeo.currentLocation(coarse = true)).adCode } }.getOrNull()?.takeIf { it.isNotBlank() } else null)
            ?: prefs.city.takeIf { it.isNotBlank() }
            ?: return null
    return iosGeo.weather(city)
  }

  override val appVersion: String get() = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String) ?: "0"

  override val appBuild: Int get() = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion") as? String)?.toIntOrNull() ?: 0

  /** 给个人的打赏在 App Store 要走应用内购买，iOS 版不显示捐赠入口 */
  override val canDonate: Boolean = false

  /** 高德 iOS Key 绑定 Bundle ID */
  override val keyPlatform: AmapKey.KeyPlatform by lazy { AmapKey.ios(NSBundle.mainBundle.bundleIdentifier.orEmpty()) }

  override fun applyAmapKey(key: String) = amap.setApiKey(key)

  override suspend fun checkAmapKey(): Int? = iosGeo.checkKey()

  override fun onPrivacyAgreed() {
    amap.updatePrivacy(true)
    amap.setApiKey(prefs.amapKey)
  }

  override fun readCrashLog(): String? = runCatching { if (fs.exists(crashFile)) fs.read(crashFile) { readUtf8() } else null }.getOrNull()

  override fun clearCrashLog() {
    fs.delete(crashFile, mustExist = false)
  }

  override val openSource =
      listOf(
          "Kotlin Multiplatform、Compose Multiplatform、Room" to "Apache-2.0",
          "miuix（HyperOS 风格界面组件）" to "Apache-2.0",
          "Okio、kotlinx-serialization、kotlinx-datetime" to "Apache-2.0",
          "Apple Vision（文字、条码识别）" to "系统自带",
          "高德开放平台 地图 / 定位 / 搜索 iOS SDK" to "高德开放平台服务协议",
      )

  /** iOS 用系统自己的返回手势，不显示安卓的返回设置 */
  override val backGestureSettings = false

  override val predictiveBackSupported = false

  /** 云端识别目前只在安卓上做了，iOS 先用本机识别（Apple Vision） */
  override suspend fun testCloudOcr(): String? = null

  override fun scanStats(): String? = RecognizeStats.summary()

  /** iOS 由 App Store / TestFlight 负责更新 */
  override val updates: UpdateFeature? = null

  /** APP 启动时调一次：记录闪退、高德隐私和 Key、清理、自动备份 */
  @OptIn(ExperimentalNativeApi::class)
  fun start() {
    val previous = setUnhandledExceptionHook { e ->
      runCatching {
        fs.write(crashFile) {
          writeUtf8("时间：${com.courier.helper.ui.monthDayTime(nowMillis())}\n版本：$appVersion\n机型：${UIDevice.currentDevice.model} iOS ${UIDevice.currentDevice.systemVersion}\n\n${e.stackTraceToString()}")
        }
      }
    }
    @Suppress("UNUSED_VARIABLE") val keep = previous
    // 合规：用户同意隐私政策之前不初始化高德 SDK
    if (prefs.privacyAgreed) onPrivacyAgreed()
    appScope.launch {
      core.startup { cutoff ->
        // 拍照、选图时的临时文件
        val tmp = NSTemporaryDirectory().toPath()
        fs.listOrNull(tmp).orEmpty()
            .filter { (it.name.startsWith("capture-") || it.name.startsWith("picked-")) && (fs.metadataOrNull(it)?.lastModifiedAtMillis ?: Long.MAX_VALUE) < cutoff }
            .forEach { fs.delete(it, mustExist = false) }
      }
    }
    appScope.launch { core.autoSnapshot { println("自动备份失败：$it") } }
  }
}
