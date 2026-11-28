package com.courier.helper.ui

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

val LocalUiSettings = compositionLocalOf { UiSettings() }

/** 修改界面设置（写入本机并立即生效） */
val LocalUpdateUi = staticCompositionLocalOf<((UiSettings) -> UiSettings) -> Unit> { {} }

/** 当前是否深色（按主题设置，而不只是系统） */
val LocalIsDark = compositionLocalOf { false }

@Composable fun isDark(): Boolean = LocalIsDark.current

/** 户外高对比模式 */
val LocalOutdoor = compositionLocalOf { false }

@Composable fun outdoor(): Boolean = LocalOutdoor.current

/** 当前设备能否画模糊 / 液态玻璃 */
fun effectsSupported(): Boolean = isRuntimeShaderSupported()

/** 模糊开着且设备支持 */
@Composable fun blurActive(): Boolean = LocalUiSettings.current.blur && effectsSupported()

/** 页面内容的背景采样（ListPage 提供，栏位用来做模糊） */
val LocalPageBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * 顶栏 / 底栏的背景：模糊开着时用页面内容做毛玻璃，否则不透明。
 */
@Composable
fun Modifier.barSurface(shape: Shape = RectangleShape): Modifier {
  val backdrop = LocalPageBackdrop.current
  val surface = MiuixTheme.colorScheme.surface
  return if (backdrop != null && blurActive()) {
    this.textureBlur(
        backdrop = backdrop,
        shape = shape,
        blurRadius = 25f,
        colors = BlurDefaults.blurColors(blendColors = listOf(BlendColorEntry(color = surface.copy(alpha = 0.8f)))),
    )
  } else this.background(surface, shape)
}
