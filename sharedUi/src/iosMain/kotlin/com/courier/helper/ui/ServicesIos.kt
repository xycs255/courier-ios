package com.courier.helper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSProcessInfo
import platform.Foundation.lowPowerModeEnabled
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled

@Composable
actual fun systemAllowsMotion(): Boolean = remember { !UIAccessibilityIsReduceMotionEnabled() && !NSProcessInfo.processInfo.lowPowerModeEnabled }
