package com.courier.helper.ui

import androidx.compose.ui.graphics.Color
import com.courier.helper.logic.GeoPoint

/**
 * 地图（安卓：高德 3D 地图 SDK；iOS：高德 iOS SDK）。共享页面只通过这里画标记、路线、挪镜头，
 * 不直接碰各平台的地图类。坐标都是高德坐标（GCJ-02），像素都是屏幕像素。
 */
interface MapController {
  /** 屏幕密度（1dp 多少像素），线宽按 dp 换算时用 */
  val density: Float

  /** 地图中心 */
  val center: GeoPoint?

  /**
   * 加一个标记。[anchorX]、[anchorY] 是图片上对准坐标点的位置（0~1，0.5/1 = 底部中间尖端）；
   * [rotation] 顺时针角度（贴地箭头用）；[tag] 点击时带回。
   */
  fun addMarker(at: GeoPoint, icon: MarkerIcon, anchorX: Float = 0.5f, anchorY: Float = 1f, z: Float = 0f, rotation: Float = 0f, flat: Boolean = false, tag: Any? = null): MapMarker?

  /** 加一条线；[widthPx] 线宽（像素）；[dotted] 虚线 */
  fun addLine(points: List<GeoPoint>, color: Color, widthPx: Float, z: Float = 0f, dotted: Boolean = false): MapLine?

  /** 让视野装下这些点（一个点时显示它周围约 300 米），四周留出像素边距 */
  fun fit(points: List<GeoPoint>, left: Int, top: Int, right: Int, bottom: Int, animate: Boolean = false)

  /** 镜头移到 [p]，[zoom] 缩放级别（高德：3~20） */
  fun moveTo(p: GeoPoint, zoom: Float, animate: Boolean = false)

  /** 地图上的手势和按钮 */
  fun setControls(zoomButtons: Boolean = false, rotate: Boolean = false, myLocationButton: Boolean = false)

  /** 在地图上显示系统的「我的位置」蓝点（需要定位权限） */
  fun showMyLocation()

  /** 点标记：回调带回 addMarker 时的 tag；返回 true 表示已处理（不弹默认气泡） */
  fun onMarkerClick(handler: (tag: Any?) -> Boolean)

  /** 手指碰到地图 */
  fun onTouch(handler: () -> Unit)

  /** 镜头移动：[moving] 为 true 表示还在动，false 表示停下了（带回新的中心） */
  fun onCameraMove(handler: (center: GeoPoint, moving: Boolean) -> Unit)
}

/** 标记长什么样（各平台自己画图，样子按样稿保持一致） */
sealed interface MarkerIcon {
  /** 带序号（或「送」）的水滴形图钉；[done] 右上角带对勾；[outline] 加白边（深色地图上用）。锚点在底部尖端 */
  data class Pin(val text: String, val color: Color, val done: Boolean = false, val outline: Boolean = false) : MarkerIcon

  /** 路线方向箭头（朝上画，用 rotation 转），锚点在中心；[outline] 描边颜色 */
  data class Arrow(val color: Color, val outline: Color? = null) : MarkerIcon

  /** 我的位置：蓝色圆点 + 白边，锚点在中心 */
  data object Me : MarkerIcon

  /** 距离气泡「3.1 公里 | 送货地」，锚点在底部中间 */
  data class Bubble(val value: String, val unit: String, val label: String, val accent: Color) : MarkerIcon
}

interface MapMarker {
  fun setPosition(p: GeoPoint)

  fun remove()
}

interface MapLine {
  /** 画线时的颜色（换深浅色时用来判断要不要重画） */
  val color: Color

  fun setPoints(points: List<GeoPoint>)

  fun remove()
}
