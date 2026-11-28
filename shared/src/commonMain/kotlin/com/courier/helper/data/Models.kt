package com.courier.helper.data

/** 出行方式，决定路线规划与导航使用的交通方式 */
enum class TravelMode(val label: String) {
  RIDE("电动车/骑行"),
  DRIVE("驾车"),
  WALK("步行"),
}

/** 平均速度（米/分钟），估算到达时间用 */
val TravelMode.metersPerMinute: Double
  get() =
      when (this) {
        TravelMode.RIDE -> 250.0 // 约 15 km/h
        TravelMode.DRIVE -> 400.0 // 市区约 24 km/h
        TravelMode.WALK -> 75.0 // 约 4.5 km/h
      }

/** 后台核对结果（存在数据库里的整数） */
object CheckStatus {
  const val PENDING = 0
  const val OK = 1
  const val WARN = 2
  const val ERROR = 3
}

/** 当前时间（毫秒），安卓、iOS 通用 */
fun nowMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()
