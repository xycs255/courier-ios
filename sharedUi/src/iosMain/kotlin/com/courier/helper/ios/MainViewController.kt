package com.courier.helper.ios

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.window.ComposeUIViewController
import com.courier.helper.ui.AppNav
import com.courier.helper.ui.IosPlatform
import com.courier.helper.ui.LocalPaneWidth
import com.courier.helper.ui.LocalPlatform
import com.courier.helper.ui.LocalPlatformViews
import com.courier.helper.ui.LocalServices
import com.courier.helper.ui.LocalUiSettings
import com.courier.helper.ui.LocalUpdateUi
import com.courier.helper.ui.LocalWidthClass
import com.courier.helper.ui.OnboardingScreen
import com.courier.helper.ui.ToastHost
import com.courier.helper.ui.UiSettings
import com.courier.helper.ui.WidthClass
import com.courier.helper.ui.theme.CourierTheme
import platform.UIKit.UIViewController

/**
 * iOS 的入口（安卓是 MainActivity）：Swift 里 `MainViewControllerKt.MainViewController(amap: AmapBridgeImpl())`，
 * 放到窗口的 rootViewController。界面和安卓是同一套共享页面。
 */
fun MainViewController(amap: AmapBridge): UIViewController {
  val app = IosServices(amap)
  app.start()
  val platform = IosPlatform()
  val views = IosPlatformViews(amap)
  return ComposeUIViewController {
    var ui by remember { mutableStateOf(app.prefs.ui) }
    val update: ((UiSettings) -> UiSettings) -> Unit = remember {
      { f ->
        val next = f(ui).let { it.copy(uiScale = UiSettings.normalizeScale(it.uiScale)) }
        ui = next
        app.prefs.ui = next
      }
    }
    CourierTheme(ui.themeMode, outdoor = ui.outdoor) {
      // 界面缩放：整体放大缩小；户外高对比：文字再放大 15%
      val base = LocalDensity.current
      val density = remember(base, ui.uiScale, ui.outdoor) { Density(base.density * ui.uiScale, base.fontScale * (if (ui.outdoor) 1.15f else 1f)) }
      CompositionLocalProvider(
          LocalServices provides app,
          LocalPlatform provides platform,
          LocalPlatformViews provides views,
          LocalUiSettings provides ui,
          LocalUpdateUi provides update,
          LocalDensity provides density,
      ) {
        // 第一次打开：新手引导（含隐私同意）
        var onboarding by remember { mutableStateOf(!app.prefs.privacyAgreed) }
        var startScan by remember { mutableStateOf(false) }
        // 按窗口宽度选布局：iPhone 单栏，iPad 多栏
        BoxWithConstraints(Modifier.fillMaxSize()) {
          CompositionLocalProvider(LocalWidthClass provides WidthClass.of(maxWidth), LocalPaneWidth provides maxWidth) {
            if (onboarding) {
              OnboardingScreen(
                  onFinish = { scan ->
                    startScan = scan
                    onboarding = false
                  },
                  // iOS 不允许 APP 自己退出：不同意就停在引导页
                  onDecline = {})
            } else {
              AppNav(startScan = startScan, onStarted = { startScan = false })
            }
          }
          ToastHost()
        }
      }
    }
  }
}
