package com.courier.helper.ui

/**
 * iOS：轻量玻璃（不采样背景、不用着色器）。
 * 想在真机上对比完整玻璃，把这里改成 false 重新打包即可（地图 / 相机上的玻璃背景在 iOS 上仍然录不到）。
 */
internal actual fun glassLitePlatform(): Boolean = true
