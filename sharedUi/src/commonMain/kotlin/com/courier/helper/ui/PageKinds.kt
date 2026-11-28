package com.courier.helper.ui

/** 「我的」里的设置子页 */
enum class SettingsPage(val title: String) {
  THEME("主题设置"),
  DELIVERY("派送设置"),
  MAP("地图与定位"),
  OCR("面单识别"),
  DATA("数据与备份"),
  ABOUT("关于派件助手"),
}

/** 扫码页的用途 */
enum class ScanMode {
  /** 扫码一次录入：识别到条码后自动拍下整张面单，同时识别收件信息 */
  BARCODE,

  /** 手动拍面单识别 */
  OCR,

  /** 送达拍照留证（只拍照，不识别） */
  PROOF,
}
