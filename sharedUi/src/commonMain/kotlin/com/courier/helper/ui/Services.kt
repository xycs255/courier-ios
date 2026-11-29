package com.courier.helper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.datetime.toLocalDateTime
import androidx.compose.runtime.staticCompositionLocalOf
import com.courier.helper.data.AppDatabase
import com.courier.helper.data.TravelMode
import com.courier.helper.logic.GeoPoint
import com.courier.helper.data.Prefs
import com.courier.helper.data.WeatherStore

/**
 * 页面要用到的 APP 级对象（数据库、设置、天气等）。安卓由 CourierApp 提供，iOS 由 iOS 的入口提供。
 * 共享页面里用 [services] 取，不直接碰安卓的 Application / Context。
 */
interface AppServices {
  val db: AppDatabase
  val prefs: Prefs
  val weather: WeatherStore

  /** 核对、删除、常送地址库、备份 */
  val core: com.courier.helper.CourierCore

  /** APP 版本号（如 1.18.0） */
  val appVersion: String

  /** 安装包里有收款码时显示「支持开发者」 */
  val canDonate: Boolean

  /** 高德 Key 绑定的平台和 APP 身份（安卓：签名 SHA1 + 包名；iOS：Bundle ID） */
  val keyPlatform: com.courier.helper.logic.AmapKey.KeyPlatform

  /** 让高德 SDK 用上 [key]（存设置由调用方做） */
  fun applyAmapKey(key: String)

  /** 查一次地址看 Key 能不能用：null 可以用；否则高德错误码（拿不到错误码时为 -1） */
  suspend fun checkAmapKey(): Int?

  /** 用户同意隐私政策后初始化地图 SDK */
  fun onPrivacyAgreed()

  /** 上次闪退的错误信息（没有为 null），首页显示方便反馈 */
  fun readCrashLog(): String?

  fun clearCrashLog()

  /** 版本号（数字，关于页显示） */
  val appBuild: Int

  /** 「关于 → 开源组件」：名称 → 许可 */
  val openSource: List<Pair<String, String>>

  /** 安卓的预测性返回 / 横移返回设置（iOS 用系统自己的返回手势，不显示） */
  val backGestureSettings: Boolean

  /** 预测性返回手势：系统支持（安卓 14+） */
  val predictiveBackSupported: Boolean

  /** 云端识别测试连接：没填 Key 返回 null；成功返回「百度智能云，识别出 N 行」；失败抛异常 */
  suspend fun testCloudOcr(): String?

  /** 上次扫码用时（没有扫过为 null） */
  fun scanStats(): String?

  /** 应用内更新（iOS 由 App Store / TestFlight 负责，为 null） */
  val updates: UpdateFeature?

  /** 定位、路线、逆地理 */
  val geo: GeoServices

  /** 面单识别（条码 + 文字） */
  val recognizer: LabelRecognizer
}

/** 面单识别（安卓：ML Kit 条码 + PP-OCRv6 / 云端；iOS：第 4 步实现） */
interface LabelRecognizer {
  /** 后台预加载识别模型（首次约 1 秒），第一次识别不用等 */
  fun warmUp()

  /**
   * 识别相机拍下的临时照片（识别后删掉临时文件，只保留压缩后的面单照片）。
   * [knownBarcode] 预览里已经扫出的运单号：不用再在照片里扫条码。
   */
  suspend fun recognizeCapture(path: String, knownBarcode: String? = null): com.courier.helper.recognize.WaybillScan

  /** 识别相册里选的图片（[image] 是 [PlatformViews.rememberImagePicker] 给的） */
  suspend fun recognizePicked(image: String): com.courier.helper.recognize.WaybillScan

  /** 只扶正、压缩保存照片，不识别（送达留证）；返回保存后的路径，临时文件删除 */
  suspend fun savePhoto(path: String): String
}

/** 扫码预览里的一帧：认出的运单号和它的条码四个角（摆正后的画面坐标），画面宽高 */
class CameraFrame(val waybill: String?, val corners: List<com.courier.helper.logic.ScanAim.Pt>?, val width: Int, val height: Int)

/** 打开的相机 */
interface CameraControl {
  /** 能拍照（少数设备不支持预览 + 扫码 + 拍照同时开，只能扫码） */
  val canCapture: Boolean

  fun setTorch(on: Boolean)

  /** 拍一张：成功回调临时照片路径，失败回调原因（都在主线程） */
  fun capture(onSaved: (path: String) -> Unit, onError: (String) -> Unit)
}

/** 应用内更新 */
interface UpdateFeature {
  /** 这个安装包配置了更新地址 */
  val enabled: Boolean

  /** 现在检查：有新版本时弹出更新窗口并返回 true；已是最新返回 false；网络等出错抛异常 */
  suspend fun checkNow(): Boolean
}

/** 申请的系统权限 */
enum class Permission {
  CAMERA,
  LOCATION,
}

/** 一项权限：现在有没有、怎么申请（申请完 [granted] 会更新） */
class PermissionState(val granted: Boolean, val request: () -> Unit)

/**
 * 和系统深度绑定的界面（相机扫码、权限弹窗等）：安卓用 CameraX / ML Kit / ActivityResult，iOS 用 AVFoundation 等。
 * 共享页面里用 [platformViews] 取。
 */
interface PlatformViews {
  /** 全屏扫二维码（只认二维码），扫到一个就回调 */
  @Composable fun QrScanDialog(onResult: (String) -> Unit, onDismiss: () -> Unit)

  /** 权限：页面回到前台时重新读取；申请结果在 [onResult] 里回调 */
  @Composable fun rememberPermission(kind: Permission, onResult: (Boolean) -> Unit = {}): PermissionState

  /** 导出备份文件：弹出系统「保存到」，完成后回调导出的件数 */
  @Composable fun rememberBackupExport(onResult: (Result<Int>) -> Unit): () -> Unit

  /** 从备份文件恢复：弹出系统文件选择，完成后回调恢复结果 */
  @Composable fun rememberBackupImport(onResult: (Result<com.courier.helper.data.RestoreResult>) -> Unit): () -> Unit

  /**
   * 地图（深色模式自动用夜间地图）。地图准备好后 [onReady] 给出控制器；页面离开、地图销毁前先调 [onRelease]，
   * 之后不要再用那个控制器。地图加载失败时显示错误文字。
   */
  @Composable fun Map(modifier: androidx.compose.ui.Modifier, onRelease: () -> Unit, onReady: (MapController) -> Unit)

  /**
   * 后置相机预览。[scanBarcodes] 时逐帧扫条码，结果在 [onFrame] 回调（主线程）；[paused] 为 true 时不扫。
   * 相机打开后 [onReady] 给出控制器；打不开（被占用、不支持）时 [onError] 带原因。
   * [forGlass] 液态玻璃要记录预览画面（安卓要用 TextureView 模式）。
   */
  @Composable
  fun CameraPreview(
      modifier: androidx.compose.ui.Modifier,
      scanBarcodes: Boolean,
      paused: Boolean,
      forGlass: Boolean,
      onFrame: (CameraFrame) -> Unit,
      onReady: (CameraControl) -> Unit,
      onError: (String) -> Unit,
  )

  /** 从相册选一张图片（不需要存储权限）：选好回调图片（交给 [LabelRecognizer.recognizePicked]），没选回调 null */
  /** 选一个 Excel 表格（.xlsx）读出来：(文件名, 内容)；取消时不回调 */
  @Composable fun rememberSpreadsheetPicker(onResult: (Result<Pair<String, ByteArray>>) -> Unit): () -> Unit

  @Composable fun rememberImagePicker(onResult: (String?) -> Unit): () -> Unit
}

/** 定位、路线、逆地理（安卓、iOS 都用高德各自的 SDK） */
interface GeoServices {
  /** 当前位置（一次） */
  suspend fun currentLocation(): com.courier.helper.logic.GeoPoint

  /** 持续定位：收集时开始，停止收集时结束（页面在前台时才收集） */
  fun locationFixes(): kotlinx.coroutines.flow.Flow<com.courier.helper.logic.LocationFix>

  /** 两点间的道路路线 */
  suspend fun route(from: com.courier.helper.logic.GeoPoint, to: com.courier.helper.logic.GeoPoint, mode: com.courier.helper.data.TravelMode): com.courier.helper.amap.RouteLeg

  /** 道路距离矩阵（nodes[0] 为起点），点太多时返回 null 改用直线距离 */
  suspend fun distanceMatrix(nodes: List<com.courier.helper.logic.GeoPoint>): Array<DoubleArray>?

  /** 坐标 → 地址文字（拿不到返回空） */
  suspend fun reverseGeocode(p: com.courier.helper.logic.GeoPoint): String

  /** 地址 → 坐标（地理编码 + 楼宇名核对）；失败抛异常 */
  suspend fun locate(address: String, city: String): com.courier.helper.amap.GeocodeResult

  /** 按名字搜地点（关键字搜索，[city] 为空时全国），最多 10 个；网点导航用 */
  suspend fun searchPlaces(keyword: String, city: String): List<com.courier.helper.logic.PlaceMatch.Place>
}

val LocalPlatformViews = staticCompositionLocalOf<PlatformViews> { error("没有提供 PlatformViews") }

@Composable fun platformViews(): PlatformViews = LocalPlatformViews.current

/** 有权限就直接执行 [onGranted]，没有就先申请（拒绝时提示 [deniedMsg]） */
@Composable
fun rememberPermissionRunner(kind: Permission, deniedMsg: String, onDenied: () -> Unit = {}, onGranted: () -> Unit): () -> Unit {
  val pf = platform()
  val state =
      platformViews().rememberPermission(kind) { ok ->
        if (ok) onGranted()
        else {
          pf.toast(deniedMsg)
          onDenied()
        }
      }
  return { if (state.granted) onGranted() else state.request() }
}

/** 生成二维码图片（白底黑码，[size] 像素见方） */
expect fun qrImage(text: String, size: Int = 720): androidx.compose.ui.graphics.ImageBitmap?

/** 全 APP 的小标记（「我的」页的新版本提示等），由平台写入 */
object AppBadges {
  /** 检查到的新版本号；没有新版本、或这个平台不支持应用内更新时为 null */
  var newerVersion by androidx.compose.runtime.mutableStateOf<String?>(null)
}

/** 毫秒时间 → 本地「MM-dd HH:mm」 */
fun monthDayTime(ms: Long): String {
  val t = kotlin.time.Instant.fromEpochMilliseconds(ms).toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault())
  fun two(n: Int) = n.toString().padStart(2, '0')
  return "${two(t.month.ordinal + 1)}-${two(t.day)} ${two(t.hour)}:${two(t.minute)}"
}

val LocalServices = staticCompositionLocalOf<AppServices> { error("没有提供 AppServices") }

@Composable fun services(): AppServices = LocalServices.current

/**
 * 跳出 APP 的动作（提示、分享、拨号、导航）：安卓用 Intent，iOS 用 UIApplication / UIActivityViewController。
 * 共享页面里用 [platform] 取。
 */
interface PlatformActions {
  /** 短暂提示（安卓 Toast，iOS 顶部提示条）；任意线程都可调用 */
  fun toast(msg: String)

  /** 分享纯文本（微信等） */
  fun shareText(title: String, text: String)

  /** 把内容写成文件再分享（CSV 等） */
  fun shareFile(fileName: String, mime: String, content: String)

  /** 打开拨号（不需要电话权限）；虚拟号分机 138xxxx-1234 自动拨分机 */
  fun dial(phone: String)

  /** 优先调起高德地图 App 导航，没装就打开高德网页版 */
  fun navigateTo(p: GeoPoint, name: String, mode: TravelMode)

  /** 直接在地图 App 里搜 [keyword]（高德优先，没装用百度，都没有用网页），不经过浏览器 */
  fun searchInMap(keyword: String)

  /** 用浏览器打开网址 */
  fun openUrl(url: String)

  /** 扫码提示音：成功短促一声，重复 / 需核对低沉一声 */
  fun beep(ok: Boolean)

  /** 扫到码时轻震一下 */
  fun vibrate()

  /** 剪贴板里的文字（没有为空） */
  fun clipboardText(): String
}

val LocalPlatform = staticCompositionLocalOf<PlatformActions> { error("没有提供 PlatformActions") }

@Composable fun platform(): PlatformActions = LocalPlatform.current

/** 系统允许背景动画：没开「移除动画 / 减弱动态效果」，也不在省电模式 */
@Composable expect fun systemAllowsMotion(): Boolean
