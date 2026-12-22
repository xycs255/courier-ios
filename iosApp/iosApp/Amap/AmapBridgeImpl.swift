import Foundation
import CoreLocation
import UIKit
import SharedUi

/// 高德 iOS SDK 接到共享代码的 AmapBridge 接口上：搜索、定位、地图。
/// 约定见 sharedUi 的 AmapBridge.kt：回调都在主线程，code 为 0 表示成功，否则是高德错误码。
final class AmapBridgeImpl: NSObject, AmapBridge {
  static let shared = AmapBridgeImpl()

  /// 进行中的搜索 / 定位（高德只弱引用代理，要自己留住，完成后释放）
  private var running = Set<NSObject>()

  private static func code(_ v: Int) -> KotlinInt { KotlinInt(value: Int32(truncatingIfNeeded: v)) }

  private static let ok = code(0)

  private static func fail(_ error: Error?) -> (KotlinInt, String?) {
    let e = error as NSError?
    let c = e?.code ?? -1
    return (code(c == 0 ? -1 : c), e?.localizedDescription)
  }

  // MARK: - 隐私和 Key

  /// 最近一次给高德的隐私同意和 Key（createMap 前再确认一遍，见 createMap）
  private var privacyAgreed: Bool?
  private var apiKey: String?

  func updatePrivacy(agreed: Bool) {
    privacyAgreed = agreed
    MAMapView.updatePrivacyShow(.didShow, privacyInfo: .didContain)
    MAMapView.updatePrivacyAgree(agreed ? .didAgree : .notAgree)
    AMapSearchAPI.updatePrivacyShow(.didShow, privacyInfo: .didContain)
    AMapSearchAPI.updatePrivacyAgree(agreed ? .didAgree : .notAgree)
    AMapLocationManager.updatePrivacyShow(.didShow, privacyInfo: .didContain)
    AMapLocationManager.updatePrivacyAgree(agreed ? .didAgree : .notAgree)
  }

  func setApiKey(key: String) {
    apiKey = key
    AMapServices.shared().enableHTTPS = true
    AMapServices.shared().apiKey = key
  }

  // MARK: - 搜索

  /// 发一次搜索：[start] 用给的 API 发请求，[finish] 收到结果（或错误）
  private func search(_ start: (AMapSearchAPI) -> Void, _ finish: @escaping (AMapSearchObject?, Error?) -> Void) {
    let task = SearchTask()
    running.insert(task)
    task.onDone = { [weak self, weak task] response, error in
      finish(response, error)
      if let task = task { self?.running.remove(task) }
    }
    start(task.api)
  }

  func geocode(address: String, city: String, done: @escaping ([AmapGeocode], KotlinInt, String?) -> Void) {
    let req = AMapGeocodeSearchRequest()
    req.address = address
    req.city = city
    search({ $0.aMapGeocodeSearch(req) }) { r, e in
      guard let r = r as? AMapGeocodeSearchResponse else {
        let f = Self.fail(e)
        return done([], f.0, f.1)
      }
      let list = (r.geocodes ?? []).compactMap { g -> AmapGeocode? in
        guard let p = g.location else { return nil }
        return AmapGeocode(lat: Double(p.latitude), lng: Double(p.longitude), level: g.level ?? "", formatted: g.formattedAddress ?? "", city: g.city ?? "", district: g.district ?? "")
      }
      done(list, Self.ok, nil)
    }
  }

  func searchPoi(keyword: String, city: String, done: @escaping ([AmapPoi], KotlinInt, String?) -> Void) {
    let req = AMapPOIKeywordsSearchRequest()
    req.keywords = keyword
    req.city = city
    req.cityLimit = !city.isEmpty
    req.offset = 10
    search({ $0.aMapPOIKeywordsSearch(req) }) { r, e in
      guard let r = r as? AMapPOISearchResponse else {
        let f = Self.fail(e)
        return done([], f.0, f.1)
      }
      let list = (r.pois ?? []).compactMap { p -> AmapPoi? in
        guard let l = p.location else { return nil }
        return AmapPoi(name: p.name ?? "", lat: Double(l.latitude), lng: Double(l.longitude), district: p.district ?? "", address: p.address ?? "")
      }
      done(list, Self.ok, nil)
    }
  }

  func regeo(lat: Double, lng: Double, done: @escaping (AmapRegeo?, KotlinInt, String?) -> Void) {
    let req = AMapReGeocodeSearchRequest()
    req.location = AMapGeoPoint.location(withLatitude: CGFloat(lat), longitude: CGFloat(lng))
    req.radius = 100
    req.requireExtension = false
    search({ $0.aMapReGoecodeSearch(req) }) { r, e in
      guard let g = (r as? AMapReGeocodeSearchResponse)?.regeocode else {
        let f = Self.fail(e)
        return done(nil, f.0, f.1)
      }
      let a = g.addressComponent
      done(AmapRegeo(formatted: g.formattedAddress ?? "", province: a?.province ?? "", city: a?.city ?? "", district: a?.district ?? "", adCode: a?.adcode ?? ""), Self.ok, nil)
    }
  }

  func route(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double, mode: Int32, done: @escaping ([KotlinDouble], KotlinDouble, KotlinDouble, KotlinInt, String?) -> Void) {
    let from = AMapGeoPoint.location(withLatitude: CGFloat(fromLat), longitude: CGFloat(fromLng))
    let to = AMapGeoPoint.location(withLatitude: CGFloat(toLat), longitude: CGFloat(toLng))
    let req: AMapRouteSearchBaseRequest
    switch mode {
    case 1:
      let r = AMapWalkingRouteSearchRequest()
      r.origin = from
      r.destination = to
      req = r
    case 2:
      let r = AMapRidingRouteSearchRequest()
      r.origin = from
      r.destination = to
      req = r
    default:
      let r = AMapDrivingCalRouteSearchRequest()
      r.origin = from
      r.destination = to
      req = r
    }
    // 新版路线接口默认不返回路线坐标，要声明（不同版本属性名不同，有哪个设哪个）
    for key in ["showFieldType", "showFieldsType"] where req.responds(to: NSSelectorFromString("set" + key.prefix(1).uppercased() + key.dropFirst() + ":")) {
      req.setValue(NSNumber(value: Int.max), forKey: key)
    }
    search({ api in
      switch req {
      case let r as AMapWalkingRouteSearchRequest: api.aMapWalkingRouteSearch(r)
      case let r as AMapRidingRouteSearchRequest: api.aMapRidingRouteSearch(r)
      case let r as AMapDrivingCalRouteSearchRequest: api.aMapDrivingV2RouteSearch(r)
      default: break
      }
    }) { r, e in
      guard let path = (r as? AMapRouteSearchResponse)?.route?.paths?.first else {
        let f = Self.fail(e)
        return done([], KotlinDouble(value: 0), KotlinDouble(value: 0), r == nil ? f.0 : Self.code(-3), r == nil ? f.1 : "未找到路线")
      }
      var pts: [KotlinDouble] = []
      for step in path.steps ?? [] {
        // 「经度,纬度;经度,纬度…」
        for pair in (step.polyline ?? "").split(separator: ";") {
          let xy = pair.split(separator: ",")
          if xy.count == 2, let lng = Double(xy[0]), let lat = Double(xy[1]) {
            pts.append(KotlinDouble(value: lat))
            pts.append(KotlinDouble(value: lng))
          }
        }
      }
      done(pts, KotlinDouble(value: Double(path.distance)), KotlinDouble(value: Double(path.duration)), Self.ok, nil)
    }
  }

  func distances(origins: [KotlinDouble], toLat: Double, toLng: Double, done: @escaping ([KotlinDouble], KotlinInt, String?) -> Void) {
    let req = AMapDistanceSearchRequest()
    var list: [AMapGeoPoint] = []
    var i = 0
    while i + 1 < origins.count {
      list.append(AMapGeoPoint.location(withLatitude: CGFloat(origins[i].doubleValue), longitude: CGFloat(origins[i + 1].doubleValue)))
      i += 2
    }
    req.origins = list
    req.destination = AMapGeoPoint.location(withLatitude: CGFloat(toLat), longitude: CGFloat(toLng))
    req.type = .drive
    search({ $0.aMapDistanceSearch(req) }) { r, e in
      guard let results = (r as? AMapDistanceSearchResponse)?.results else {
        let f = Self.fail(e)
        return done([], f.0, f.1)
      }
      var meters = Array(repeating: -1.0, count: list.count)
      for (idx, item) in results.enumerated() {
        // originID 从 1 开始；没有时按顺序
        let o = item.originID > 0 ? item.originID - 1 : idx
        if o >= 0 && o < meters.count { meters[o] = Double(item.distance) }
      }
      done(meters.map { KotlinDouble(value: $0) }, Self.ok, nil)
    }
  }

  func weather(city: String, forecast: Bool, done: @escaping (AmapWeather?, KotlinInt, String?) -> Void) {
    let req = AMapWeatherSearchRequest()
    req.city = city
    req.type = forecast ? .forecast : .live
    search({ $0.aMapWeatherSearch(req) }) { r, e in
      guard let r = r as? AMapWeatherSearchResponse else {
        let f = Self.fail(e)
        return done(nil, f.0, f.1)
      }
      if forecast {
        guard let f = r.forecasts?.first else { return done(nil, Self.code(-2), "没有天气预报") }
        let days = (f.casts ?? []).map {
          AmapWeatherDay(date: $0.date ?? "", dayWeather: $0.dayWeather ?? "", nightWeather: $0.nightWeather ?? "", dayTemp: $0.dayTemp ?? "", nightTemp: $0.nightTemp ?? "", dayWindDirection: $0.dayWind ?? "", dayWindPower: $0.dayPower ?? "")
        }
        done(AmapWeather(city: f.city ?? "", live: nil, days: days, reportTime: f.reportTime ?? ""), Self.ok, nil)
      } else {
        guard let l = r.lives?.first else { return done(nil, Self.code(-2), "没有实时天气") }
        let live = AmapWeatherLive(weather: l.weather ?? "", temperature: l.temperature ?? "", windDirection: l.windDirection ?? "", windPower: l.windPower ?? "", humidity: l.humidity ?? "", reportTime: l.reportTime ?? "")
        done(AmapWeather(city: l.city ?? "", live: live, days: [], reportTime: l.reportTime ?? ""), Self.ok, nil)
      }
    }
  }

  // MARK: - 定位

  func locateOnce(coarse: Bool, done: @escaping (KotlinDouble, KotlinDouble, KotlinDouble, KotlinInt, String?) -> Void) {
    let m = AMapLocationManager()
    m.desiredAccuracy = coarse ? kCLLocationAccuracyKilometer : kCLLocationAccuracyHundredMeters
    m.locationTimeout = 10
    m.reGeocodeTimeout = 5
    running.insert(m)
    let started = m.requestLocation(withReGeocode: false) { [weak self, weak m] location, _, error in
      DispatchQueue.main.async {
        if let m = m { self?.running.remove(m) }
        if let l = location {
          done(KotlinDouble(value: l.coordinate.latitude), KotlinDouble(value: l.coordinate.longitude), KotlinDouble(value: l.horizontalAccuracy), Self.ok, nil)
        } else {
          let f = Self.fail(error)
          done(KotlinDouble(value: 0), KotlinDouble(value: 0), KotlinDouble(value: 0), f.0, f.1 ?? "定位失败")
        }
      }
    }
    if !started {
      running.remove(m)
      done(KotlinDouble(value: 0), KotlinDouble(value: 0), KotlinDouble(value: 0), Self.code(-1), "定位没有启动（请检查定位权限）")
    }
  }

  func startLocationUpdates(onFix: @escaping (KotlinDouble, KotlinDouble, KotlinDouble) -> Void) -> AmapCancellable {
    let u = LocationUpdates(onFix: onFix)
    u.start()
    return u
  }

  // MARK: - 地图

  /// 高德要求：隐私合规和 Key 都要在创建第一个 MAMapView 之前设好。正常情况下 APP 启动时（IosServices.start）已经设过，
  /// 这里在每次建地图前把最近一次的值再设一遍（幂等），保证不管调用顺序怎样，MAMapView 创建时都是已合规、有 Key 的状态。
  func createMap() -> AmapMap {
    if let agreed = privacyAgreed { updatePrivacy(agreed: agreed) }
    if let key = apiKey { setApiKey(key: key) }
    return MapImpl()
  }
}

/// 一次搜索：高德的结果通过代理回来
private final class SearchTask: NSObject, AMapSearchDelegate {
  let api: AMapSearchAPI! = AMapSearchAPI()
  var onDone: ((AMapSearchObject?, Error?) -> Void)?

  override init() {
    super.init()
    api.delegate = self
  }

  private func finish(_ r: AMapSearchObject?, _ e: Error?) {
    let cb = onDone
    onDone = nil
    cb?(r, e)
  }

  func onGeocodeSearchDone(_ request: AMapGeocodeSearchRequest!, response: AMapGeocodeSearchResponse!) { finish(response, nil) }

  func onPOISearchDone(_ request: AMapPOISearchBaseRequest!, response: AMapPOISearchResponse!) { finish(response, nil) }

  func onReGeocodeSearchDone(_ request: AMapReGeocodeSearchRequest!, response: AMapReGeocodeSearchResponse!) { finish(response, nil) }

  func onRouteSearchDone(_ request: AMapRouteSearchBaseRequest!, response: AMapRouteSearchResponse!) { finish(response, nil) }

  func onDistanceSearchDone(_ request: AMapDistanceSearchRequest!, response: AMapDistanceSearchResponse!) { finish(response, nil) }

  func onWeatherSearchDone(_ request: AMapWeatherSearchRequest!, response: AMapWeatherSearchResponse!) { finish(response, nil) }

  func aMapSearchRequest(_ request: Any!, didFailWithError error: Error!) { finish(nil, error) }
}

/// 持续定位（约每 5 米一次）
private final class LocationUpdates: NSObject, AMapLocationManagerDelegate, AmapCancellable {
  private let manager = AMapLocationManager()
  private let onFix: (KotlinDouble, KotlinDouble, KotlinDouble) -> Void

  init(onFix: @escaping (KotlinDouble, KotlinDouble, KotlinDouble) -> Void) {
    self.onFix = onFix
    super.init()
    manager.delegate = self
    manager.distanceFilter = 5
    manager.desiredAccuracy = kCLLocationAccuracyBest
  }

  func start() { manager.startUpdatingLocation() }

  func cancel() {
    manager.stopUpdatingLocation()
    manager.delegate = nil
  }

  func amapLocationManager(_ manager: AMapLocationManager!, didUpdate location: CLLocation!, reGeocode: AMapLocationReGeocode!) {
    guard let l = location else { return }
    onFix(KotlinDouble(value: l.coordinate.latitude), KotlinDouble(value: l.coordinate.longitude), KotlinDouble(value: l.horizontalAccuracy))
  }

  func amapLocationManager(_ manager: AMapLocationManager!, doRequireLocationAuth locationManager: CLLocationManager!) {
    locationManager.requestWhenInUseAuthorization()
  }
}
