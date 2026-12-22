package com.courier.helper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIAccessibilityReduceMotionStatusDidChangeNotification

/**
 * 系统「减弱动态效果」打开时天气背景静止，其余时候都动。
 *
 * 以前这里还把「低电量模式」当成静止：低电量模式在 iPhone 上很常开（电量 20% 会自动弹窗），
 * 一开天空就停在一帧，看上去就是「没有天气动画」。天空是纯 Canvas、最多 30 帧，开销很小，不需要为它关掉。
 * 另外以前只在第一次进首页时读一次，之后在系统设置里切换不会生效；现在跟着系统通知更新。
 */
@Composable
actual fun systemAllowsMotion(): Boolean {
  var allowed by remember { mutableStateOf(!UIAccessibilityIsReduceMotionEnabled()) }
  DisposableEffect(Unit) {
    val center = NSNotificationCenter.defaultCenter
    val token =
        center.addObserverForName(UIAccessibilityReduceMotionStatusDidChangeNotification, null, NSOperationQueue.mainQueue) {
          allowed = !UIAccessibilityIsReduceMotionEnabled()
        }
    // 回到前台时再读一次，防止错过通知
    allowed = !UIAccessibilityIsReduceMotionEnabled()
    onDispose { center.removeObserver(token) }
  }
  return allowed
}
