package com.courier.helper.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

// 业务状态色（深浅色模式下都清晰可辨）
val Blue = Color(0xFF3482FF)
val Green = Color(0xFF22A06B)
val Amber = Color(0xFFE08A00)
val Red = Color(0xFFE5484D)

/** 浅色：说明小字加深到对比度 ≥ 4.5（样稿 ㉗） */
private val LightColors =
    lightColorScheme().copy(
        onSurfaceVariantSummary = Color(0xFF6B7280),
        // 分组小标题（SmallTitle）：默认 #8C93B0 在白底上只有 3:1，加深到 ≥ 4.5:1
        onBackgroundVariant = Color(0xFF5F6B85),
    )

/** 户外高对比：纯白底、纯黑字、次要文字也 ≥ 7:1、主色加深 */
private val OutdoorColors =
    lightColorScheme().copy(
        primary = Color(0xFF1747C2),
        background = Color.White,
        onBackground = Color.Black,
        surface = Color.White,
        onSurface = Color.Black,
        onSurfaceSecondary = Color(0xFF2B2F36),
        onSurfaceVariantSummary = Color(0xFF3D424A),
        onBackgroundVariant = Color(0xFF2B2F36),
        onSurfaceVariantActions = Color(0xFF2B2F36),
        onSurfaceContainer = Color.Black,
        onSurfaceContainerVariant = Color(0xFF2B2F36),
        surfaceContainer = Color.White,
        dividerLine = Color(0xFF9AA1AC),
    )

/** 小米 HyperOS 风格主题（miuix）：跟随系统、浅色或深色；户外高对比时固定浅色高对比 */
@Composable
fun CourierTheme(
    mode: com.courier.helper.ui.ThemeMode = com.courier.helper.ui.ThemeMode.SYSTEM,
    outdoor: Boolean = false,
    content: @Composable () -> Unit,
) {
  val dark =
      !outdoor &&
          when (mode) {
            com.courier.helper.ui.ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
            com.courier.helper.ui.ThemeMode.LIGHT -> false
            com.courier.helper.ui.ThemeMode.DARK -> true
          }
  val controller =
      remember(dark, outdoor) {
        ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light, lightColors = if (outdoor) OutdoorColors else LightColors, darkColors = darkColorScheme())
      }
  androidx.compose.runtime.CompositionLocalProvider(
      com.courier.helper.ui.LocalIsDark provides dark,
      com.courier.helper.ui.LocalOutdoor provides outdoor,
  ) {
    MiuixTheme(controller = controller, content = content)
  }
}
