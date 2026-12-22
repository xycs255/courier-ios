import Foundation
import UIKit
import SharedUi

/// 模拟器版用的高德替代实现：高德 iOS SDK 没有苹果芯片模拟器版，模拟器上不链接高德。
/// 地图显示一块说明，搜索、定位都返回「模拟器上不可用」；真机版用 Amap/ 下的真实实现。
final class AmapBridgeImpl: NSObject, AmapBridge {
  static let shared = AmapBridgeImpl()

  private static let unavailable = "模拟器上没有高德地图，请在真机上使用"
  private static let code = KotlinInt(value: -1)
  private static let zero = KotlinDouble(value: 0)

  func updatePrivacy(agreed: Bool) {}

  func setApiKey(key: String) {}

  func geocode(address: String, city: String, done: @escaping ([AmapGeocode], KotlinInt, String?) -> Void) {
    DispatchQueue.main.async { done([], Self.code, Self.unavailable) }
  }

  func searchPoi(keyword: String, city: String, done: @escaping ([AmapPoi], KotlinInt, String?) -> Void) {
    DispatchQueue.main.async { done([], Self.code, Self.unavailable) }
  }

  func regeo(lat: Double, lng: Double, done: @escaping (AmapRegeo?, KotlinInt, String?) -> Void) {
    DispatchQueue.main.async { done(nil, Self.code, Self.unavailable) }
  }

  func route(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double, mode: Int32, done: @escaping ([KotlinDouble], KotlinDouble, KotlinDouble, KotlinInt, String?) -> Void) {
    DispatchQueue.main.async { done([], Self.zero, Self.zero, Self.code, Self.unavailable) }
  }

  func distances(origins: [KotlinDouble], toLat: Double, toLng: Double, done: @escaping ([KotlinDouble], KotlinInt, String?) -> Void) {
    DispatchQueue.main.async { done([], Self.code, Self.unavailable) }
  }

  func weather(city: String, forecast: Bool, done: @escaping (AmapWeather?, KotlinInt, String?) -> Void) {
    DispatchQueue.main.async { done(nil, Self.code, Self.unavailable) }
  }

  func locateOnce(coarse: Bool, done: @escaping (KotlinDouble, KotlinDouble, KotlinDouble, KotlinInt, String?) -> Void) {
    DispatchQueue.main.async { done(Self.zero, Self.zero, Self.zero, Self.code, Self.unavailable) }
  }

  func startLocationUpdates(onFix: @escaping (KotlinDouble, KotlinDouble, KotlinDouble) -> Void) -> AmapCancellable { NoopCancellable() }

  func createMap() -> AmapMap { StubMap() }
}

private final class NoopCancellable: NSObject, AmapCancellable {
  func cancel() {}
}

private final class NoopOverlay: NSObject, AmapOverlay {
  func update(points: [KotlinDouble]) {}

  func remove() {}
}

/// 地图位置上显示一块说明
private final class StubMap: NSObject, AmapMap {
  private let label: UILabel = {
    let l = UILabel()
    l.text = "模拟器上不显示高德地图"
    l.textAlignment = .center
    l.textColor = .secondaryLabel
    l.backgroundColor = .secondarySystemBackground
    return l
  }()

  var view: UIView { label }

  func setNight(night: Bool) {}

  func center() -> [KotlinDouble]? { nil }

  func addMarker(lat: Double, lng: Double, image: UIImage, anchorX: Double, anchorY: Double, z: Int32, rotation: Double, flat: Bool, id: Int32) -> AmapOverlay { NoopOverlay() }

  func addLine(points: [KotlinDouble], argb: Int64, width: Double, z: Int32, dotted: Bool) -> AmapOverlay { NoopOverlay() }

  func fit(minLat: Double, minLng: Double, maxLat: Double, maxLng: Double, left: Double, top: Double, right: Double, bottom: Double, animate: Bool) {}

  func moveTo(lat: Double, lng: Double, zoom: Double, animate: Bool) {}

  func setControls(zoomButtons: Bool, rotate: Bool, myLocationButton: Bool) {}

  func showMyLocation() {}

  func setListener(listener: AmapMapListener?) {}

  /// 替代地图不报告加载状态（返回 false：共享代码不会因为「一直没收到完成」误判）
  func setStatusListener(listener: AmapMapStatusListener?) -> Bool { false }

  func destroy() {}
}
