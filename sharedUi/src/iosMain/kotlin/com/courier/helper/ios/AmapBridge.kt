package com.courier.helper.ios

import platform.UIKit.UIImage
import platform.UIKit.UIView

/**
 * 高德 iOS SDK 的桥接。高德只提供 iOS 原生库（AMapFoundationKit、MAMapKit、AMapSearchKit、AMapLocationKit），
 * 由 iOS 工程（iosApp）里的 Swift 代码实现这个接口，共享代码只通过它用地图、搜索和定位。
 *
 * 约定：所有回调都在主线程；[code] 为 0 表示成功，否则是高德错误码（网络错误也有错误码），[message] 是高德给的说明。
 * 坐标都是高德坐标（GCJ-02）。
 */
interface AmapBridge {
  /** 隐私合规：用户同意隐私政策后才能调用高德的其他接口（[agreed] 为 false 时高德 SDK 不工作） */
  fun updatePrivacy(agreed: Boolean)

  /** 设置 Key（iOS 平台的 Key，绑定 Bundle ID） */
  fun setApiKey(key: String)

  // ---------- 搜索 ----------

  /** 地理编码：地址 → 坐标，按匹配程度排序 */
  fun geocode(address: String, city: String, done: (results: List<AmapGeocode>, code: Int, message: String?) -> Unit)

  /** 关键字搜地点（限定在 [city]，最多 10 个） */
  fun searchPoi(keyword: String, city: String, done: (results: List<AmapPoi>, code: Int, message: String?) -> Unit)

  /** 逆地理：坐标 → 地址、城市、区县 */
  fun regeo(lat: Double, lng: Double, done: (result: AmapRegeo?, code: Int, message: String?) -> Unit)

  /**
   * 两点间的道路路线，取第一条。[mode]：0 驾车、1 步行、2 骑行。
   * [points] 依次是 纬度、经度、纬度、经度……；[distance] 米，[duration] 秒。
   */
  fun route(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double, mode: Int, done: (points: List<Double>, distance: Double, duration: Double, code: Int, message: String?) -> Unit)

  /**
   * 驾车道路距离：多个起点（依次是 纬度、经度……）到一个终点。
   * [meters] 和起点一一对应，某个起点算不出来时为 -1。
   */
  fun distances(origins: List<Double>, toLat: Double, toLng: Double, done: (meters: List<Double>, code: Int, message: String?) -> Unit)

  /** 天气：[city] 城市名或区县 adcode；[forecast] 为 false 查实时，true 查 4 天预报 */
  fun weather(city: String, forecast: Boolean, done: (result: AmapWeather?, code: Int, message: String?) -> Unit)

  // ---------- 定位 ----------

  /** 定位一次（[coarse] 只要城市级别，快一些）；失败时 [code] 不为 0 */
  fun locateOnce(coarse: Boolean, done: (lat: Double, lng: Double, accuracy: Double, code: Int, message: String?) -> Unit)

  /** 持续定位（约 3 秒一次），返回的对象 [AmapCancellable.cancel] 时停止 */
  fun startLocationUpdates(onFix: (lat: Double, lng: Double, accuracy: Double) -> Unit): AmapCancellable

  // ---------- 地图 ----------

  /** 新建一张地图（MAMapView） */
  fun createMap(): AmapMap
}

interface AmapCancellable {
  fun cancel()
}

class AmapGeocode(val lat: Double, val lng: Double, val level: String, val formatted: String, val city: String, val district: String)

class AmapPoi(val name: String, val lat: Double, val lng: Double, val district: String, val address: String)

class AmapRegeo(val formatted: String, val province: String, val city: String, val district: String, val adCode: String)

class AmapWeatherLive(val weather: String, val temperature: String, val windDirection: String, val windPower: String, val humidity: String, val reportTime: String)

class AmapWeatherDay(val date: String, val dayWeather: String, val nightWeather: String, val dayTemp: String, val nightTemp: String, val dayWindDirection: String, val dayWindPower: String)

class AmapWeather(val city: String, val live: AmapWeatherLive?, val days: List<AmapWeatherDay>, val reportTime: String)

/**
 * 一张地图。尺寸单位都是「点」（iOS 的 point，不是像素）。
 * 标记和线返回的对象用来改位置、删除。
 */
interface AmapMap {
  val view: UIView

  /** 夜间地图（深色模式） */
  fun setNight(night: Boolean)

  /** 地图中心（纬度、经度），地图还没准备好时为 null */
  fun center(): List<Double>?

  /** 加标记：[anchorX]、[anchorY] 图片上对准坐标点的位置（0~1）；[rotation] 顺时针角度；[flat] 贴地（跟着地图转）；[id] 点击时带回 */
  fun addMarker(lat: Double, lng: Double, image: UIImage, anchorX: Double, anchorY: Double, z: Int, rotation: Double, flat: Boolean, id: Int): AmapOverlay

  /** 加线：[points] 依次是 纬度、经度……；[argb] 颜色；[width] 线宽（点） */
  fun addLine(points: List<Double>, argb: Long, width: Double, z: Int, dotted: Boolean): AmapOverlay

  /** 视野装下这个范围，四周留出边距（点） */
  fun fit(minLat: Double, minLng: Double, maxLat: Double, maxLng: Double, left: Double, top: Double, right: Double, bottom: Double, animate: Boolean)

  /** 镜头移到这个点，[zoom] 缩放级别（3~20） */
  fun moveTo(lat: Double, lng: Double, zoom: Double, animate: Boolean)

  fun setControls(zoomButtons: Boolean, rotate: Boolean, myLocationButton: Boolean)

  /** 显示系统的「我的位置」蓝点 */
  fun showMyLocation()

  /** 地图事件 */
  fun setListener(listener: AmapMapListener?)

  /**
   * 地图加载状态：地图报告「加载完成 / 失败」时回调 [listener]（主线程）。
   * 返回 true 表示这张地图会报告状态（真机的高德地图）；返回 false 表示不会（模拟器的替代地图），
   * 共享代码此时不会因为「一直没收到完成」而误判。
   */
  fun setStatusListener(listener: AmapMapStatusListener?): Boolean

  /** 页面离开：释放地图 */
  fun destroy()
}

/**
 * 地图加载状态：[LOADED] 底图画出来了（高德 mapViewDidFinishLoadingMap，或用户动过地图）、[FAILED] 高德报告加载失败、
 * [INIT] 引擎初始化完成（高德 mapInitComplete，比底图出来得早：只说明引擎起来了，不说明画面不是黑的）
 */
interface AmapMapStatusListener {
  fun onStatus(state: Int, message: String?)

  companion object {
    const val LOADED = 1
    const val FAILED = 2
    const val INIT = 3
  }
}

interface AmapOverlay {
  /** 标记：改位置（[points] 只有一个点）；线：换成新的点串 */
  fun update(points: List<Double>)

  fun remove()
}

interface AmapMapListener {
  /** 点了标记（addMarker 的 id），返回 true 表示已处理 */
  fun onMarkerTap(id: Int): Boolean

  /** 手指碰到地图 */
  fun onTouch()

  /** 镜头移动：[moving] 还在动；停下时为 false */
  fun onCameraMove(lat: Double, lng: Double, moving: Boolean)
}
