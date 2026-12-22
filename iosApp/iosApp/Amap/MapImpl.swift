import Foundation
import CoreLocation
import UIKit
import SharedUi

/// 地图上的一个标记：图片、锚点、层级、角度和点击时带回的 id
private final class MarkerAnnotation: MAPointAnnotation {
  let image: UIImage
  let anchorX: Double
  let anchorY: Double
  let z: Int
  let rotation: Double
  let id: Int32

  init(image: UIImage, anchorX: Double, anchorY: Double, z: Int, rotation: Double, id: Int32) {
    self.image = image
    self.anchorX = anchorX
    self.anchorY = anchorY
    self.z = z
    self.rotation = rotation
    self.id = id
    super.init()
  }
}

/// 一条线和它的样式
private final class StyledLine {
  var polyline: MAPolyline
  let color: UIColor
  let width: Double
  let dotted: Bool

  init(polyline: MAPolyline, color: UIColor, width: Double, dotted: Bool) {
    self.polyline = polyline
    self.color = color
    self.width = width
    self.dotted = dotted
  }
}

private func coords(_ points: [KotlinDouble]) -> [CLLocationCoordinate2D] {
  var out: [CLLocationCoordinate2D] = []
  var i = 0
  while i + 1 < points.count {
    out.append(CLLocationCoordinate2D(latitude: points[i].doubleValue, longitude: points[i + 1].doubleValue))
    i += 2
  }
  return out
}

private func makeLine(_ points: [KotlinDouble]) -> MAPolyline {
  var c = coords(points)
  return MAPolyline(coordinates: &c, count: UInt(c.count))
}

/// 高德 3D 地图（MAMapView）接到共享代码的 AmapMap 接口上
final class MapImpl: NSObject, AmapMap, MAMapViewDelegate {
  /// 创建时就给一个不为 0 的大小（真正的大小稍后由 Compose 的 Auto Layout 钉死）：
  /// 高德是 OpenGL 画的，从 0×0 的帧缓冲起步，和排版抢时间时可能整块没画出来（黑块）
  private let map = MAMapView(frame: CGRect(x: 0, y: 0, width: 320, height: 480))
  private var listener: AmapMapListener?
  private var statusListener: AmapMapStatusListener?
  /// 地图已经画出来了（收到过加载完成，或用户拖动过地图），之后设置的状态监听会立刻补发
  private var loaded = false
  private var foregroundObserver: NSObjectProtocol?
  /// 线的样式（渲染时按 MAPolyline 找）
  private var lines: [ObjectIdentifier: StyledLine] = [:]

  var view: UIView { map }

  override init() {
    super.init()
    map.delegate = self
    map.showsCompass = false
    map.showsScale = false
    map.isRotateCameraEnabled = false
    map.zoomLevel = 15
    map.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    // 万一 GL 画面没画出来，露出来的是浅灰（跟随系统深浅色）而不是黑；只是兜底，不保证对所有情况有效
    map.backgroundColor = .secondarySystemBackground
    // 回到前台（从高德 App 导航回来、相机 / 定位权限弹窗、锁屏之后）请求重绘一次：OpenGL 画面可能没跟上
    foregroundObserver = NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main) { [weak self] _ in
      guard let m = self?.map, m.window != nil else { return }
      m.setNeedsLayout()
      m.layoutIfNeeded()
      m.setNeedsDisplay()
    }
  }

  deinit {
    if let o = foregroundObserver { NotificationCenter.default.removeObserver(o) }
  }

  /// 报告加载状态（1 = 底图画出来了，2 = 高德报告失败，3 = 引擎初始化完成但底图还没出来）。只在状态变化时回调；失败之后又加载成功会再报一次 1
  private func report(_ state: Int32, _ message: String?) {
    if state == 1 {
      if loaded { return }
      loaded = true
    }
    statusListener?.onStatus(state: state, message: message)
  }

  func setStatusListener(listener: AmapMapStatusListener?) -> Bool {
    statusListener = listener
    if loaded { listener?.onStatus(state: 1, message: nil) }
    return true
  }

  func setNight(night: Bool) {
    map.mapType = night ? .standardNight : .standard
  }

  func center() -> [KotlinDouble]? {
    let c = map.centerCoordinate
    return [KotlinDouble(value: c.latitude), KotlinDouble(value: c.longitude)]
  }

  func addMarker(lat: Double, lng: Double, image: UIImage, anchorX: Double, anchorY: Double, z: Int32, rotation: Double, flat: Bool, id: Int32) -> AmapOverlay {
    let a = MarkerAnnotation(image: image, anchorX: anchorX, anchorY: anchorY, z: Int(z), rotation: rotation, id: id)
    a.coordinate = CLLocationCoordinate2D(latitude: lat, longitude: lng)
    map.addAnnotation(a)
    return MarkerOverlay(map: map, annotation: a)
  }

  func addLine(points: [KotlinDouble], argb: Int64, width: Double, z: Int32, dotted: Bool) -> AmapOverlay {
    let v = UInt32(truncatingIfNeeded: argb)
    let color = UIColor(
      red: CGFloat((v >> 16) & 0xff) / 255, green: CGFloat((v >> 8) & 0xff) / 255, blue: CGFloat(v & 0xff) / 255, alpha: CGFloat((v >> 24) & 0xff) / 255)
    let line = StyledLine(polyline: makeLine(points), color: color, width: width, dotted: dotted)
    lines[ObjectIdentifier(line.polyline)] = line
    map.add(line.polyline)
    return LineOverlay(owner: self, line: line)
  }

  /// 换线的点：删掉旧线、加新线（样式不变）
  fileprivate func replace(_ line: StyledLine, points: [KotlinDouble]) {
    map.remove(line.polyline)
    lines[ObjectIdentifier(line.polyline)] = nil
    line.polyline = makeLine(points)
    lines[ObjectIdentifier(line.polyline)] = line
    map.add(line.polyline)
  }

  fileprivate func remove(_ line: StyledLine) {
    map.remove(line.polyline)
    lines[ObjectIdentifier(line.polyline)] = nil
  }

  func fit(minLat: Double, minLng: Double, maxLat: Double, maxLng: Double, left: Double, top: Double, right: Double, bottom: Double, animate: Bool) {
    let apply = { [weak self] in
      guard let self = self else { return }
      let a = MAMapPointForCoordinate(CLLocationCoordinate2D(latitude: maxLat, longitude: minLng))
      let b = MAMapPointForCoordinate(CLLocationCoordinate2D(latitude: minLat, longitude: maxLng))
      let rect = MAMapRect(origin: MAMapPoint(x: min(a.x, b.x), y: min(a.y, b.y)), size: MAMapSize(width: abs(b.x - a.x), height: abs(b.y - a.y)))
      self.map.setVisibleMapRect(rect, edgePadding: UIEdgeInsets(top: top, left: left, bottom: bottom, right: right), animated: animate)
    }
    // 地图还没排版（大小为 0）时等一下再挪镜头
    if map.bounds.width > 0 { apply() } else { DispatchQueue.main.async(execute: apply) }
  }

  func moveTo(lat: Double, lng: Double, zoom: Double, animate: Bool) {
    map.setZoomLevel(CGFloat(zoom), animated: animate)
    map.setCenter(CLLocationCoordinate2D(latitude: lat, longitude: lng), animated: animate)
  }

  func setControls(zoomButtons: Bool, rotate: Bool, myLocationButton: Bool) {
    // 高德 iOS 地图没有自带的缩放按钮和定位按钮，只控制旋转手势
    map.isRotateEnabled = rotate
  }

  func showMyLocation() {
    map.showsUserLocation = true
    map.userTrackingMode = .none
  }

  func setListener(listener: AmapMapListener?) {
    self.listener = listener
  }

  func destroy() {
    listener = nil
    statusListener = nil
    if let o = foregroundObserver {
      NotificationCenter.default.removeObserver(o)
      foregroundObserver = nil
    }
    // 页面销毁前关掉定位蓝点（高德文档建议），否则定位会一直开着
    map.showsUserLocation = false
    map.delegate = nil
    map.removeAnnotations(map.annotations)
    map.removeOverlays(map.overlays)
    map.removeFromSuperview()
  }

  // MARK: - MAMapViewDelegate

  func mapView(_ mapView: MAMapView!, viewFor annotation: MAAnnotation!) -> MAAnnotationView! {
    guard let a = annotation as? MarkerAnnotation else { return nil }
    let id = "marker"
    var reused: MAAnnotationView? = mapView.dequeueReusableAnnotationView(withIdentifier: id)
    if reused == nil { reused = MAAnnotationView(annotation: a, reuseIdentifier: id) }
    guard let v = reused else { return nil }
    v.annotation = a
    v.image = a.image
    v.canShowCallout = false
    v.zIndex = a.z
    // 锚点：图片上对准坐标点的位置。高德默认图片中心对准坐标
    v.centerOffset = CGPoint(x: (0.5 - a.anchorX) * a.image.size.width, y: (0.5 - a.anchorY) * a.image.size.height)
    v.transform = CGAffineTransform(rotationAngle: CGFloat(a.rotation * .pi / 180))
    return v
  }

  func mapView(_ mapView: MAMapView!, rendererFor overlay: MAOverlay!) -> MAOverlayRenderer! {
    guard let p = overlay as? MAPolyline, let line = lines[ObjectIdentifier(p)] else { return nil }
    let made: MAPolylineRenderer? = MAPolylineRenderer(polyline: p)
    guard let r = made else { return nil }
    r.strokeColor = line.color
    r.lineWidth = CGFloat(line.width)
    // 虚线：kMALineDashTypeSquare（= 1），Swift 里的枚举名随 SDK 版本不同，按数值取
    if line.dotted { r.lineDashType = MALineDashType(rawValue: 1) }
    return r
  }

  func mapView(_ mapView: MAMapView!, didSelect view: MAAnnotationView!) {
    guard let a = view.annotation as? MarkerAnnotation else { return }
    mapView.deselectAnnotation(a, animated: false)
    _ = listener?.onMarkerTap(id: a.id)
  }

  func mapView(_ mapView: MAMapView!, regionWillChangeAnimated animated: Bool, wasUserAction: Bool) {
    if wasUserAction {
      // 用户拖动 / 缩放过地图，说明他看得见：即使高德没发加载完成，也算画出来了
      report(1, nil)
      listener?.onTouch()
    }
  }

  // 加载状态：地图初始化完成 / 底图加载完成 / 加载失败（高德的代理方法，名字和签名对不上时只是收不到回调，共享代码自己有看门狗兜底）
  func mapInitComplete(_ mapView: MAMapView!) {
    // 引擎起来了，但底图不一定画出来（黑屏时多半就是这种）：只报 3，不算「加载完成」，由共享代码的看门狗判断
    report(3, nil)
  }

  func mapViewDidFinishLoadingMap(_ mapView: MAMapView!) {
    report(1, nil)
  }

  func mapViewDidFailLoadingMap(_ mapView: MAMapView!, withError error: Error!) {
    let e = error as NSError?
    let text = e.map { "错误 \($0.code)：\($0.localizedDescription)" }
    report(2, text)
  }

  func mapViewRegionChanged(_ mapView: MAMapView!) {
    let c = mapView.centerCoordinate
    listener?.onCameraMove(lat: c.latitude, lng: c.longitude, moving: true)
  }

  func mapView(_ mapView: MAMapView!, regionDidChangeAnimated animated: Bool) {
    let c = mapView.centerCoordinate
    listener?.onCameraMove(lat: c.latitude, lng: c.longitude, moving: false)
  }
}

private final class MarkerOverlay: NSObject, AmapOverlay {
  private weak var map: MAMapView?
  private let annotation: MarkerAnnotation

  init(map: MAMapView, annotation: MarkerAnnotation) {
    self.map = map
    self.annotation = annotation
  }

  func update(points: [KotlinDouble]) {
    guard points.count >= 2 else { return }
    annotation.coordinate = CLLocationCoordinate2D(latitude: points[0].doubleValue, longitude: points[1].doubleValue)
  }

  func remove() { map?.removeAnnotation(annotation) }
}

private final class LineOverlay: NSObject, AmapOverlay {
  private weak var owner: MapImpl?
  private let line: StyledLine

  init(owner: MapImpl, line: StyledLine) {
    self.owner = owner
    self.line = line
  }

  func update(points: [KotlinDouble]) { owner?.replace(line, points: points) }

  func remove() { owner?.remove(line) }
}
