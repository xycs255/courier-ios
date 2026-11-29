package com.courier.helper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.data.TravelMode
import com.courier.helper.logic.GeoPoint
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AudioToolbox.AudioServicesPlaySystemSound
import platform.Foundation.NSCharacterSet
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.URLQueryAllowedCharacterSet
import platform.Foundation.create
import platform.Foundation.stringByAddingPercentEncodingWithAllowedCharacters
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy
import top.yukonga.miuix.kmp.basic.Text

/** 在主线程执行（UIKit 只能在主线程用） */
internal fun onMain(block: () -> Unit) = dispatch_async(dispatch_get_main_queue(), block)

/** 当前最上层的页面，弹分享、文件选择、相册时用 */
internal fun topViewController(): UIViewController? {
  val window =
      UIApplication.sharedApplication.connectedScenes
          .filterIsInstance<UIWindowScene>()
          .flatMap { it.windows.filterIsInstance<UIWindow>() }
          .firstOrNull { it.isKeyWindow() }
  var vc = window?.rootViewController
  while (vc?.presentedViewController != null) vc = vc.presentedViewController
  return vc
}

/** 弹出系统页面（iPad 上分享框要有锚点，放在屏幕中间） */
@OptIn(ExperimentalForeignApi::class)
internal fun present(vc: UIViewController) {
  val top = topViewController() ?: return
  vc.popoverPresentationController?.let { pop ->
    pop.sourceView = top.view
    pop.sourceRect = top.view.bounds
    pop.permittedArrowDirections = 0u
  }
  top.presentViewController(vc, animated = true, completion = null)
}

@OptIn(ExperimentalForeignApi::class)
internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { @OptIn(BetaInteropApi::class) NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toByteArray(): ByteArray {
  val out = ByteArray(length.toInt())
  if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
  return out
}

@Suppress("CAST_NEVER_SUCCEEDS")
private fun String.urlEncoded(): String = (this as NSString).stringByAddingPercentEncodingWithAllowedCharacters(NSCharacterSet.URLQueryAllowedCharacterSet) ?: this

/** 顶部提示条（iOS 没有安卓的 Toast），由 [ToastHost] 显示 */
internal object IosToast {
  var message by mutableStateOf<String?>(null)
  var serial by mutableStateOf(0)
}

/** 提示条：显示 2 秒后消失 */
@Composable
fun ToastHost() {
  val msg = IosToast.message ?: return
  val serial = IosToast.serial
  LaunchedEffect(serial) {
    kotlinx.coroutines.delay(2_000)
    if (IosToast.serial == serial) IosToast.message = null
  }
  Box(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 12.dp, start = 24.dp, end = 24.dp), contentAlignment = Alignment.TopCenter) {
    Text(
        msg,
        color = Color.White,
        fontSize = 15.sp,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xE6202228)).padding(horizontal = 14.dp, vertical = 10.dp))
  }
}

/** iOS 的跳出动作：UIApplication 打开网址、系统分享框、剪贴板、触感反馈 */
class IosPlatform : PlatformActions {
  override fun toast(msg: String) = onMain {
    IosToast.message = msg
    IosToast.serial++
  }

  override fun shareText(title: String, text: String) = onMain { present(UIActivityViewController(listOf(text), null)) }

  @OptIn(ExperimentalForeignApi::class)
  override fun shareFile(fileName: String, mime: String, content: String) = onMain {
    val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + fileName)
    // 带 BOM，Excel 打开 CSV 中文不乱码（和安卓一样）
    val bytes = ("﻿" + content).encodeToByteArray()
    if (bytes.toNSData().writeToURL(url, atomically = true)) present(UIActivityViewController(listOf(url), null))
    else toast("分享失败")
  }

  override fun dial(phone: String) {
    // 虚拟号分机 138xxxx-1234：逗号停顿后自动拨分机
    open("tel:" + phone.replace('-', ',').filter { it.isDigit() || it == ',' || it == '+' }) { if (!it) toast("这台设备不能打电话") }
  }

  override fun navigateTo(p: GeoPoint, name: String, mode: TravelMode) {
    val t = when (mode) {
      TravelMode.DRIVE -> 0
      TravelMode.WALK -> 2
      TravelMode.RIDE -> 3
    }
    val dname = name.ifBlank { "派送点" }.urlEncoded()
    val webMode = when (mode) {
      TravelMode.DRIVE -> "car"
      TravelMode.WALK -> "walk"
      TravelMode.RIDE -> "ride"
    }
    // 先调高德地图 App，没装就打开高德网页版
    open("iosamap://path?sourceApplication=courier&dlat=${p.lat}&dlon=${p.lng}&dname=$dname&dev=0&t=$t") { ok ->
      if (!ok) open("https://uri.amap.com/navigation?to=${p.lng},${p.lat},$dname&mode=$webMode&coordinate=gaode&callnative=1") { if (!it) toast("请安装高德地图") }
    }
  }

  override fun searchInMap(keyword: String) {
    val k = keyword.urlEncoded()
    // 高德 App 的搜索 → 百度地图 App → 苹果地图
    open("iosamap://poi?sourceApplication=courier&name=$k") { ok ->
      if (!ok) open("baidumap://map/place/search?query=$k&src=ios.courier.helper") { ok2 -> if (!ok2) open("https://maps.apple.com/?q=$k") { if (!it) toast("打不开地图") } }
    }
  }

  override fun openUrl(url: String) = open(url) { if (!it) toast("打不开这个网址") }

  private fun open(url: String, done: (Boolean) -> Unit) = onMain {
    val u = NSURL.URLWithString(url)
    if (u == null) done(false) else UIApplication.sharedApplication.openURL(u, options = emptyMap<Any?, Any>(), completionHandler = { ok -> done(ok) })
  }

  override fun beep(ok: Boolean) {
    // 系统提示音：成功「叮」，重复 / 需核对低沉一声
    AudioServicesPlaySystemSound(if (ok) 1057u else 1073u)
  }

  override fun vibrate() = onMain { UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium).impactOccurred() }

  override fun clipboardText(): String = UIPasteboard.generalPasteboard.string.orEmpty()
}
