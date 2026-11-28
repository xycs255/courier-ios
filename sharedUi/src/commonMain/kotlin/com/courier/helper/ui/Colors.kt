package com.courier.helper.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// ---- 样稿配色（文字颜色在白底上对比度 ≥ 4.5，户外可读） ----
val Ink = Color(0xFF16181D)
val InkSoft = Color(0xFF4B5262)
val Navy = Color(0xFF14315C)
val StopGreen = Color(0xFF1A7F52)
val TagOrange = Color(0xFFC2510F)

/** 浅灰填充（进度条底、图标按钮底），深色模式下换成深灰 */
@Composable
fun softFill(): Color = if (isDark()) Color(0xFF2C3036) else Color(0xFFEEF0F4)

/** 次要文字：深色模式下提亮 */
@Composable fun inkSoft(): Color = when { outdoor() -> Color(0xFF2B2F36); isDark() -> Color(0xFFA9AFBA); else -> InkSoft }
