package com.courier.helper

/** 页面路由（安卓、iOS 共用一套导航） */
object Routes {
  const val LIST = "list"
  const val REGISTER = "register?id={id}&date={date}&scan={scan}&upload={upload}"
  const val DETAIL = "detail/{id}"
  const val SCAN = "scan/{mode}?date={date}&tag={tag}"
  const val PICK = "pick?lat={lat}&lng={lng}"
  const val ROUTE = "route/{date}"
  const val ME = "me"
  const val KEY_HELP = "keyhelp"
  const val DONATE = "donate"
  const val ONBOARDING = "onboarding"
  const val SETTINGS = "settings/{page}"
  const val OUTLETS = "outlets?q={q}"

  /** 网点查询；[q] 带上搜索词（首页搜索里点「看全部」） */
  fun outlets(q: String = "") = "outlets?q=${com.courier.helper.ui.urlEncode(q)}"
  const val OUTLET = "outlet/{code}"
  const val OUTLET_GROUPS = "outlet-groups/{field}"
  const val OUTLET_LIST = "outlet-list/{field}/{value}"

  fun outlet(code: String) = "outlet/${com.courier.helper.ui.urlEncode(code)}"

  fun outletGroups(field: String) = "outlet-groups/${com.courier.helper.ui.urlEncode(field)}"

  fun outletList(field: String, value: String) = "outlet-list/${com.courier.helper.ui.urlEncode(field)}/${com.courier.helper.ui.urlEncode(value)}"

  fun settings(page: com.courier.helper.ui.SettingsPage) = "settings/${page.name}"

  fun register(id: Long = 0, date: String = "", scan: Boolean = false, upload: Boolean = false) =
      "register?id=$id&date=$date&scan=$scan&upload=$upload"

  fun detail(id: Long) = "detail/$id"

  /** [date] 非空：连续扫码登记到该派送日（核对通过的件直接保存） */
  fun scan(mode: com.courier.helper.ui.ScanMode, date: String = "", tag: String = "") = "scan/${mode.name}?date=$date&tag=$tag"

  fun pick(lat: Double?, lng: Double?) = "pick?lat=${lat ?: ""}&lng=${lng ?: ""}"

  fun route(date: String) = "route/$date"
}

/** 页面间回传结果使用的 SavedStateHandle 键 */
object ResultKeys {
  /** 扫码/拍照识别结果 Bundle：barcode、lines、photo */
  const val SCAN = "scan_result"
  const val PICKED = "picked"
  const val PICKED_ADDRESS = "picked_address"
}
