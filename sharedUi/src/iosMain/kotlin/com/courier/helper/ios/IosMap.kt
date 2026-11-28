package com.courier.helper.ios

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.courier.helper.logic.GeoPoint
import com.courier.helper.ui.MapController
import com.courier.helper.ui.MapLine
import com.courier.helper.ui.MapMarker
import com.courier.helper.ui.MarkerIcon
import platform.UIKit.UIScreen

/** iOS：用高德 iOS 地图（经 [AmapBridge]）实现共享的地图接口。共享接口用像素，高德 iOS 用点，这里换算 */
internal class IosMapController(private val map: AmapMap) : MapController {
  override val density: Float = UIScreen.mainScreen.scale.toFloat()

  private val images = MarkerImages(density)
  private val tags = mutableMapOf<Int, Any?>()
  private var nextId = 1
  private var markerClick: ((Any?) -> Boolean)? = null
  private var touch: (() -> Unit)? = null
  private var cameraMove: ((GeoPoint, Boolean) -> Unit)? = null

  init {
    map.setListener(
        object : AmapMapListener {
          override fun onMarkerTap(id: Int): Boolean = markerClick?.invoke(tags[id]) ?: false

          override fun onTouch() {
            touch?.invoke()
          }

          override fun onCameraMove(lat: Double, lng: Double, moving: Boolean) {
            cameraMove?.invoke(GeoPoint(lat, lng), moving)
          }
        })
  }

  private fun pt(px: Number) = px.toDouble() / density

  override val center: GeoPoint? get() = map.center()?.takeIf { it.size == 2 }?.let { GeoPoint(it[0], it[1]) }

  override fun addMarker(at: GeoPoint, icon: MarkerIcon, anchorX: Float, anchorY: Float, z: Float, rotation: Float, flat: Boolean, tag: Any?): MapMarker? {
    val image = images.image(icon) ?: return null
    val id = nextId++
    tags[id] = tag
    val o = map.addMarker(at.lat, at.lng, image, anchorX.toDouble(), anchorY.toDouble(), (z * 10).toInt(), rotation.toDouble(), flat, id)
    return object : MapMarker {
      override fun setPosition(p: GeoPoint) = o.update(listOf(p.lat, p.lng))

      override fun remove() {
        tags.remove(id)
        o.remove()
      }
    }
  }

  override fun addLine(points: List<GeoPoint>, color: Color, widthPx: Float, z: Float, dotted: Boolean): MapLine? {
    val o = map.addLine(points.flat(), color.toArgb().toLong() and 0xffffffffL, pt(widthPx), (z * 10).toInt(), dotted)
    return object : MapLine {
      override val color: Color = color

      override fun setPoints(points: List<GeoPoint>) = o.update(points.flat())

      override fun remove() = o.remove()
    }
  }

  override fun fit(points: List<GeoPoint>, left: Int, top: Int, right: Int, bottom: Int, animate: Boolean) {
    if (points.isEmpty()) return
    // 单个点：取它周围约 300 米（和安卓一样）
    val d = if (points.size == 1) 0.0015 else 0.0
    map.fit(
        points.minOf { it.lat } - d, points.minOf { it.lng } - d, points.maxOf { it.lat } + d, points.maxOf { it.lng } + d,
        pt(left), pt(top), pt(right), pt(bottom), animate)
  }

  override fun moveTo(p: GeoPoint, zoom: Float, animate: Boolean) = map.moveTo(p.lat, p.lng, zoom.toDouble(), animate)

  override fun setControls(zoomButtons: Boolean, rotate: Boolean, myLocationButton: Boolean) = map.setControls(zoomButtons, rotate, myLocationButton)

  override fun showMyLocation() = map.showMyLocation()

  override fun onMarkerClick(handler: (tag: Any?) -> Boolean) {
    markerClick = handler
  }

  override fun onTouch(handler: () -> Unit) {
    touch = handler
  }

  override fun onCameraMove(handler: (center: GeoPoint, moving: Boolean) -> Unit) {
    cameraMove = handler
  }

  private fun List<GeoPoint>.flat(): List<Double> = flatMap { listOf(it.lat, it.lng) }
}
