package com.courier.helper.ui.icons

// 由 tools/icons/icons.py 生成（24 格、线宽 2、圆角端点；accent 为强调色部件）。
// 改图标：改 icons.py 后运行 python3 tools/icons/gen_kotlin.py，不要手改路径。

/** 派件线性图标：与「图标与按钮」样稿一一对应 */
object Ic {
  // ---------- 通用 ----------
  /** 返回 */
  val Back: CourierIcon by lazy { icon("Back", line("M15 5l-7 7 7 7")) }
  /** 关闭 */
  val Close: CourierIcon by lazy { icon("Close", line("M6 6l12 12M18 6L6 18")) }
  /** 完成 */
  val Check: CourierIcon by lazy { icon("Check", line("M5 12.5l4.5 4.5L19 7.5")) }
  /** 更多 */
  val More: CourierIcon by lazy { icon("More", dot("M3.7 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0z"), dot("M10.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0z"), dot("M16.7 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0z")) }
  /** 搜索 */
  val Search: CourierIcon by lazy { icon("Search", line("M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0z"), accent("M16 16l4 4")) }
  /** 清单 */
  val Checklist: CourierIcon by lazy { icon("Checklist", line("M9.5 6.5h10M9.5 12h10M9.5 17.5h10"), accentDot("M3.6 6.5a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z"), accentDot("M3.6 12a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z"), accentDot("M3.6 17.5a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z")) }
  /** 撤销 */
  val Undo: CourierIcon by lazy { icon("Undo", line("M9 14L4 9l5-5"), line("M4 9h10.5a5.5 5.5 0 0 1 0 11H11")) }
  /** 重新核对 */
  val Recheck: CourierIcon by lazy { icon("Recheck", line("M19.5 9.5A8 8 0 0 0 5.2 7.5"), accent("M4.5 4v4h4"), line("M4.5 14.5a8 8 0 0 0 14.3 2"), accent("M19.5 20v-4h-4")) }
  /** 分享清单 */
  val Share: CourierIcon by lazy { icon("Share", accent("M12 14.5V3.5"), accent("M8 7.5l4-4 4 4"), line("M5 11.5v7a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-7")) }
  /** 设置 */
  val Settings: CourierIcon by lazy { icon("Settings", line("M4 7h8.5M17.5 7H20M4 17h2.5M11.5 17H20"), accent("M12.5 7a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z"), accent("M6.5 17a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z")) }
  /** 备份 */
  val Backup: CourierIcon by lazy { icon("Backup", line("M4.5 4h15a1.5 1.5 0 0 1 1.5 1.5v1.5a1.5 1.5 0 0 1 -1.5 1.5h-15a1.5 1.5 0 0 1 -1.5 -1.5v-1.5a1.5 1.5 0 0 1 1.5 -1.5z"), line("M4.5 8.5v10a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2v-10"), accent("M12 11.5V17"), accent("M9.5 14.5L12 17l2.5-2.5")) }
  /** 派送日期 */
  val Calendar: CourierIcon by lazy { icon("Calendar", line("M6 5h12a2.5 2.5 0 0 1 2.5 2.5v10.5a2.5 2.5 0 0 1 -2.5 2.5h-12a2.5 2.5 0 0 1 -2.5 -2.5v-10.5a2.5 2.5 0 0 1 2.5 -2.5z"), line("M3.5 10h17"), line("M8 3v4M16 3v4"), accentDot("M10.3 15.2a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0z")) }
  // ---------- 登记与扫码 ----------
  /** 扫码 */
  val Scan: CourierIcon by lazy { icon("Scan", line("M4 8V6.5A2.5 2.5 0 0 1 6.5 4H8M16 4h1.5A2.5 2.5 0 0 1 20 6.5V8M20 16v1.5a2.5 2.5 0 0 1-2.5 2.5H16M8 20H6.5A2.5 2.5 0 0 1 4 17.5V16"), accent("M8 8.5v7M11 8.5v7M13.5 8.5v7M16 8.5v7")) }
  /** 拍面单 */
  val Camera: CourierIcon by lazy { icon("Camera", line("M4 8.5a2 2 0 0 1 2-2h2l1.5-2h5l1.5 2h2a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z"), accent("M8.6 12.6a3.4 3.4 0 1 0 6.8 0a3.4 3.4 0 1 0 -6.8 0z")) }
  /** 相册 */
  val Gallery: CourierIcon by lazy { icon("Gallery", line("M6 5h12a2.5 2.5 0 0 1 2.5 2.5v9a2.5 2.5 0 0 1 -2.5 2.5h-12a2.5 2.5 0 0 1 -2.5 -2.5v-9a2.5 2.5 0 0 1 2.5 -2.5z"), line("M4 17l5-4.5 3.5 3 3-2.5 4.5 4"), accent("M7.3 9.8a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0z")) }
  /** 粘贴 */
  val Paste: CourierIcon by lazy { icon("Paste", line("M9 4.5H7a2 2 0 0 0-2 2V19a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V6.5a2 2 0 0 0-2-2h-2"), line("M10.2 3h3.6a1.2 1.2 0 0 1 1.2 1.2v1.1a1.2 1.2 0 0 1 -1.2 1.2h-3.6a1.2 1.2 0 0 1 -1.2 -1.2v-1.1a1.2 1.2 0 0 1 1.2 -1.2z"), accent("M9 11h6M9 15h4")) }
  /** 手动输入 */
  val Keyboard: CourierIcon by lazy { icon("Keyboard", line("M5.5 6h13a2.5 2.5 0 0 1 2.5 2.5v7a2.5 2.5 0 0 1 -2.5 2.5h-13a2.5 2.5 0 0 1 -2.5 -2.5v-7a2.5 2.5 0 0 1 2.5 -2.5z"), dot("M5.9 10a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z"), dot("M9.2 10a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z"), dot("M12.6 10a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z"), dot("M15.9 10a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z"), accent("M8 14.2h8")) }
  /** 点字填入 */
  val TapText: CourierIcon by lazy { icon("TapText", line("M6 6h12a2.5 2.5 0 0 1 2.5 2.5v7a2.5 2.5 0 0 1 -2.5 2.5h-12a2.5 2.5 0 0 1 -2.5 -2.5v-7a2.5 2.5 0 0 1 2.5 -2.5z"), line("M7.5 10h6M7.5 14h4"), accent("M17 8.8v6.4")) }
  /** 云端识别 */
  val CloudOcr: CourierIcon by lazy { icon("CloudOcr", line("M7 18.5a4.5 4.5 0 0 1-.5-8.97 6 6 0 0 1 11.6 1.7A3.75 3.75 0 0 1 17.5 18.5H7z"), accent("M9.5 14.6h5")) }
  /** 闪光灯 */
  val FlashOn: CourierIcon by lazy { icon("FlashOn", accent("M13 2.8L5 13.5h6.2l-.7 7.7 8.5-10.7h-6.2z")) }
  /** 闪光灯关 */
  val FlashOff: CourierIcon by lazy { icon("FlashOff", line("M13 2.8L5 13.5h6.2l-.7 7.7 8.5-10.7h-6.2z"), accent("M3.5 3.5l17 17")) }
  /** 提示音 */
  val SoundOn: CourierIcon by lazy { icon("SoundOn", line("M4 9.5v5h3.5l4.5 4v-13l-4.5 4z"), accent("M15.5 9a4.2 4.2 0 0 1 0 6"), accent("M18 6.5a7.8 7.8 0 0 1 0 11")) }
  /** 静音 */
  val SoundOff: CourierIcon by lazy { icon("SoundOff", line("M4 9.5v5h3.5l4.5 4v-13l-4.5 4z"), accent("M16 9.5l5 5M21 9.5l-5 5")) }
  // ---------- 地图与路线 ----------
  /** 送货地址 */
  val Pin: CourierIcon by lazy { icon("Pin", line("M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 0 1 13 0C18.5 15.4 12 21 12 21z"), accent("M9.7 10a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z")) }
  /** 地图选点 */
  val PickPoint: CourierIcon by lazy { icon("PickPoint", line("M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 0 1 13 0C18.5 15.4 12 21 12 21z"), accent("M12 7.3v5.4M9.3 10h5.4")) }
  /** 校正位置 */
  val FixLocation: CourierIcon by lazy { icon("FixLocation", line("M10.5 20.5S4.5 15.3 4.5 10a6 6 0 0 1 12 0"), line("M8.3 10a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z"), accent("M18.3 12.8l2 2-5.3 5.3H13v-2z")) }
  /** 定位到我 */
  val Locate: CourierIcon by lazy { icon("Locate", line("M5.5 12a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0z"), line("M12 2.5v3M12 18.5v3M2.5 12h3M18.5 12h3"), accentDot("M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z")) }
  /** 导航 */
  val Navigate: CourierIcon by lazy { icon("Navigate", accent("M20 4L4 10.8l7 2.2 2.2 7z")) }
  /** 路线 */
  val Route: CourierIcon by lazy { icon("Route", line("M3.8 18a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z"), line("M15.8 6a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z"), accent("M8.2 18H15a3 3 0 0 0 0-6H9a3 3 0 0 1 0-6h6.8")) }
  /** 全览 */
  val FitAll: CourierIcon by lazy { icon("FitAll", line("M4 8.5v-3A1.5 1.5 0 0 1 5.5 4h3M15.5 4h3A1.5 1.5 0 0 1 20 5.5v3M20 15.5v3a1.5 1.5 0 0 1-1.5 1.5h-3M8.5 20h-3A1.5 1.5 0 0 1 4 18.5v-3"), accent("M12 16.5s-3.2-2.8-3.2-5.2a3.2 3.2 0 0 1 6.4 0c0 2.4-3.2 5.2-3.2 5.2z")) }
  /** 步行 */
  val Walk: CourierIcon by lazy { icon("Walk", accent("M11.3 4.6a1.9 1.9 0 1 0 3.8 0a1.9 1.9 0 1 0 -3.8 0z"), line("M12.4 8.3L11 14"), line("M7.8 11.8l4.6-3.5 2.8 3.2 2.6 1"), line("M11 14l-2.6 6.5"), line("M11 14l3 3.2.4 3.8")) }
  /** 电动车 */
  val Scooter: CourierIcon by lazy { icon("Scooter", line("M2.9 17a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0z"), line("M15.9 17a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0z"), line("M17.4 13H10a4.6 4.6 0 0 0-4.5 4"), line("M6.5 10.5H11M9 10.5V13"), accent("M18.5 17L16 6.5h-2.6")) }
  /** 驾车 */
  val Car: CourierIcon by lazy { icon("Car", line("M4 16v-3.7L6 7.3A2 2 0 0 1 7.9 6h8.2a2 2 0 0 1 1.9 1.3l2 5V16a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1z"), line("M4.5 12h15"), line("M6.5 17v2M17.5 17v2"), accentDot("M6.5 14.5a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z"), accentDot("M15.3 14.5a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z")) }
  /** 电话 */
  val Phone: CourierIcon by lazy { icon("Phone", line("M6.6 3.5h2.6l1.4 4-2 1.3a10 10 0 0 0 6.6 6.6l1.3-2 4 1.4v2.6a2 2 0 0 1-2.2 2A16.5 16.5 0 0 1 4.6 5.7a2 2 0 0 1 2-2.2z"), accent("M14.5 3.8a5.7 5.7 0 0 1 5.7 5.7")) }
  // ---------- 派送与签收 ----------
  /** 包裹 */
  val Parcel: CourierIcon by lazy { icon("Parcel", line("M12 3l8 4.5v9L12 21l-8-4.5v-9z"), line("M4 7.5l8 4.5 8-4.5"), line("M12 12v9"), accent("M8 5.25l8 4.5v3")) }
  /** 送达 */
  val Delivered: CourierIcon by lazy { icon("Delivered", line("M20 10.5v-3L12 3 4 7.5v9l7 3.9"), line("M4 7.5l8 4.5 8-4.5"), line("M12 12v3.5"), accent("M13.5 17.5a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z"), accent("M15.7 17.6l1.2 1.2 2.4-2.5")) }
  /** 滑动 */
  val Slide: CourierIcon by lazy { icon("Slide", line("M5.5 7l5 5-5 5"), accent("M12.5 7l5 5-5 5")) }
  /** 签收 */
  val Sign: CourierIcon by lazy { icon("Sign", line("M3.5 20.5h17"), accent("M4 15.5c2.2 0 2.7-6.5 4.8-6.5 1.8 0 .7 5.5 2.7 5.5 1.6 0 2.1-3 3.6-3 1.3 0 1.5 2 3.4 2")) }
  /** 异常 */
  val Exception: CourierIcon by lazy { icon("Exception", line("M10.3 4.6a2 2 0 0 1 3.4 0l7.4 12.9a2 2 0 0 1-1.7 3H4.6a2 2 0 0 1-1.7-3z"), accent("M12 9.5V14"), accentDot("M10.7 17a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z")) }
  /** 改约 */
  val Reschedule: CourierIcon by lazy { icon("Reschedule", line("M6 5h12a2.5 2.5 0 0 1 2.5 2.5v10.5a2.5 2.5 0 0 1 -2.5 2.5h-12a2.5 2.5 0 0 1 -2.5 -2.5v-10.5a2.5 2.5 0 0 1 2.5 -2.5z"), line("M3.5 10h17"), line("M8 3v4M16 3v4"), accent("M8.5 15.3h6"), accent("M12.5 13.3l2 2-2 2")) }
  /** 备注 */
  val Note: CourierIcon by lazy { icon("Note", line("M5 4.5h14A1.5 1.5 0 0 1 20.5 6v9.5A1.5 1.5 0 0 1 19 17h-8l-4.5 3.5V17H5a1.5 1.5 0 0 1-1.5-1.5V6A1.5 1.5 0 0 1 5 4.5z"), accent("M8 9h8M8 12.5h5")) }
  /** 本人签收 */
  val SelfSign: CourierIcon by lazy { icon("SelfSign", line("M6.4 7.8a3.6 3.6 0 1 0 7.2 0a3.6 3.6 0 1 0 -7.2 0z"), line("M3.5 20a6.5 6.5 0 0 1 10-5.5"), accent("M15 17.5l2 2 3.8-4")) }
  /** 家人代收 */
  val Family: CourierIcon by lazy { icon("Family", line("M5.8 8a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0 -6.4 0z"), line("M3.5 19.5a5.5 5.5 0 0 1 11 0"), accent("M14.4 9.6a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z"), accent("M16 14.3a4.6 4.6 0 0 1 4.8 4.4")) }
  /** 同事 / 前台 */
  val FrontDesk: CourierIcon by lazy { icon("FrontDesk", line("M3 18.5h18"), line("M5 18.5V18a7 7 0 0 1 14 0v.5"), line("M12 11V9M10.2 9h3.6"), accent("M8.6 15.6a3.8 3.8 0 0 1 2.2-2.2")) }
  /** 门卫 */
  val Guard: CourierIcon by lazy { icon("Guard", line("M12 3l7 3v5.5c0 4.3-3 7.7-7 9.5-4-1.8-7-5.2-7-9.5V6z"), accent("M9 12l2.2 2.2 4-4.2")) }
  /** 快递柜 / 驿站 */
  val Locker: CourierIcon by lazy { icon("Locker", line("M6 3.5h12a2 2 0 0 1 2 2v13a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-13a2 2 0 0 1 2 -2z"), line("M12 3.5v17M4 9.5h8M4 15h8M12 12.5h8"), accent("M14.5 16.3h3")) }
  /** 放门口 */
  val Door: CourierIcon by lazy { icon("Door", line("M4.5 20.5V4.5A1.5 1.5 0 0 1 6 3h7A1.5 1.5 0 0 1 14.5 4.5v16"), line("M2.5 20.5h19"), dot("M10.4 12a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z"), accent("M17 15h3a1 1 0 0 1 1 1v3.5a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-3.5a1 1 0 0 1 1 -1z"), accent("M16 17.2h5")) }
  // ---------- 我的与设置 ----------
  /** 我的 */
  val User: CourierIcon by lazy { icon("User", accent("M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z"), line("M4.5 20.5a7.5 7.5 0 0 1 15 0")) }
  /** 编辑 */
  val Edit: CourierIcon by lazy { icon("Edit", line("M4.5 19.5l1-4.5 9.8-9.8a2.1 2.1 0 0 1 3 0l.5.5a2.1 2.1 0 0 1 0 3L9 18.5z"), accent("M13.5 7l3.5 3.5")) }
  /** 地图 Key */
  val Key: CourierIcon by lazy { icon("Key", line("M4 15.5a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z"), line("M10.9 12.6L19.5 4"), accent("M16 7.5l2.5 2.5M18 5.5l2 2")) }
  /** 关于 */
  val Info: CourierIcon by lazy { icon("Info", line("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z"), accent("M12 11v5"), accentDot("M10.7 7.8a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z")) }
  /** 自动备份 */
  val History: CourierIcon by lazy { icon("History", line("M4.5 12a7.5 7.5 0 1 0 2.2-5.3"), line("M4 4.5V8h3.5"), accent("M12 8v4.2l2.8 1.8")) }
  /** 恢复 */
  val Restore: CourierIcon by lazy { icon("Restore", line("M4.5 4h15a1.5 1.5 0 0 1 1.5 1.5v1.5a1.5 1.5 0 0 1 -1.5 1.5h-15a1.5 1.5 0 0 1 -1.5 -1.5v-1.5a1.5 1.5 0 0 1 1.5 -1.5z"), line("M4.5 8.5v10a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2v-10"), accent("M12 17v-5.5"), accent("M9.5 14L12 11.5l2.5 2.5")) }
  /** 清空 */
  val Trash: CourierIcon by lazy { icon("Trash", line("M4.5 6.5h15"), line("M9.5 6.5v-2h5v2"), line("M6.5 6.5l1 13a1.5 1.5 0 0 0 1.5 1.5h6a1.5 1.5 0 0 0 1.5-1.5l1-13"), accent("M10 10.5v6M14 10.5v6")) }
  /** 进入 */
  val Chevron: CourierIcon by lazy { icon("Chevron", line("M9.5 6l6 6-6 6")) }
  /** 复制 */
  val Copy: CourierIcon by lazy { icon("Copy", line("M11 8.5h7a2.5 2.5 0 0 1 2.5 2.5v7a2.5 2.5 0 0 1 -2.5 2.5h-7a2.5 2.5 0 0 1 -2.5 -2.5v-7a2.5 2.5 0 0 1 2.5 -2.5z"), accent("M15.5 8.5V6a2.5 2.5 0 0 0-2.5-2.5H6A2.5 2.5 0 0 0 3.5 6v7A2.5 2.5 0 0 0 6 15.5h2.5")) }
  /** 主题 */
  val Theme: CourierIcon by lazy { icon("Theme", line("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z"), accentDot("M12 3.5a8.5 8.5 0 0 1 0 17z")) }
  /** 支持开发者 */
  val Heart: CourierIcon by lazy { icon("Heart", line("M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.2a4.3 4.3 0 0 1 7.5 2.6C19.5 15.4 12 20 12 20z"), accent("M8.2 10.2a2 2 0 0 1 1.8-1.7")) }
  // ---------- 天气 ----------
  /** 晴 */
  val WxSun: CourierIcon by lazy { icon("WxSun", accent("M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z"), line("M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4")) }
  /** 多云 */
  val WxCloudy: CourierIcon by lazy { icon("WxCloudy", accent("M8.5 7.5a4 4 0 0 1 7.4 1.2"), line("M7 19a4 4 0 0 1-.4-7.98 5.5 5.5 0 0 1 10.6 1.5A3.25 3.25 0 0 1 17 19z")) }
  /** 阴 */
  val WxOvercast: CourierIcon by lazy { icon("WxOvercast", line("M6.5 18a4 4 0 0 1-.4-7.98 5.5 5.5 0 0 1 10.6 1.5A3.25 3.25 0 0 1 16.5 18z"), accent("M4 21h14")) }
  /** 雨 */
  val WxRain: CourierIcon by lazy { icon("WxRain", line("M7 14.5a4 4 0 0 1-.4-7.98 5.5 5.5 0 0 1 10.6 1.5A3.25 3.25 0 0 1 17 14.5z"), accent("M8.5 17.5l-1 3M12.5 17.5l-1 3M16.5 17.5l-1 3")) }
  /** 雷阵雨 */
  val WxStorm: CourierIcon by lazy { icon("WxStorm", line("M7 14.5a4 4 0 0 1-.4-7.98 5.5 5.5 0 0 1 10.6 1.5A3.25 3.25 0 0 1 17 14.5z"), accent("M12.8 13.5l-2.3 4h3l-2.3 4")) }
  /** 大风 */
  val WxWind: CourierIcon by lazy { icon("WxWind", line("M3 9h11a3 3 0 1 0-3-3"), accent("M3 15h15a3 3 0 1 1-3 3"), line("M3 12h7")) }
  /** 高温 */
  val WxHot: CourierIcon by lazy { icon("WxHot", line("M10 13.8V5.5a2 2 0 0 1 4 0v8.3a4 4 0 1 1-4 0z"), accent("M12 10v6.5"), accentDot("M17.4 6a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z"), accentDot("M17.4 10a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z")) }
  /** 雪 */
  val WxSnow: CourierIcon by lazy { icon("WxSnow", line("M12 3v18M4.2 7.5l15.6 9M4.2 16.5l15.6-9"), accent("M9 4.5l3 2 3-2M9 19.5l3-2 3 2")) }
  /** 雾 */
  val WxFog: CourierIcon by lazy { icon("WxFog", line("M4 8h16M6 12h12"), accent("M4 16h16M8 20h8")) }
  /** 防水 */
  val WxDrop: CourierIcon by lazy { icon("WxDrop", accent("M12 3.5s6 6.3 6 10.8a6 6 0 0 1-12 0c0-4.5 6-10.8 6-10.8z")) }

  /** 全部图标（预览、测试用） */
  val all: List<CourierIcon> by lazy { listOf(Back, Close, Check, More, Search, Checklist, Undo, Recheck, Share, Settings, Backup, Calendar, Scan, Camera, Gallery, Paste, Keyboard, TapText, CloudOcr, FlashOn, FlashOff, SoundOn, SoundOff, Pin, PickPoint, FixLocation, Locate, Navigate, Route, FitAll, Walk, Scooter, Car, Phone, Parcel, Delivered, Slide, Sign, Exception, Reschedule, Note, SelfSign, Family, FrontDesk, Guard, Locker, Door, User, Edit, Key, Info, History, Restore, Trash, Chevron, Copy, Theme, Heart, WxSun, WxCloudy, WxOvercast, WxRain, WxStorm, WxWind, WxHot, WxSnow, WxFog, WxDrop) }
}
