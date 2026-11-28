package com.courier.helper.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 大屏适配（样稿 ㉝）：按窗口宽度分三档，不看设备型号。
 * 分屏、小窗、折叠屏展开一半都会自动换到合适的布局。
 */
enum class WidthClass {
  /** 手机：< 600dp，单栏 */
  COMPACT,
  /** 折叠屏展开、平板竖屏：600–840dp，清单 + 详情两栏 */
  MEDIUM,
  /** 平板横屏：≥ 840dp，清单 + 地图铺满 + 详情侧栏 */
  EXPANDED;

  companion object {
    fun of(width: Dp): WidthClass =
        when {
          width < 600.dp -> COMPACT
          width < 840.dp -> MEDIUM
          else -> EXPANDED
        }
  }
}

/** 整个窗口的宽度分级 */
val LocalWidthClass = compositionLocalOf { WidthClass.COMPACT }

/** 当前这块页面区域的宽度（两栏时是右栏的宽度），地图页据此决定面板在底部还是左侧 */
val LocalPaneWidth = compositionLocalOf { 360.dp }

@Composable fun widthClass(): WidthClass = LocalWidthClass.current

/** 地图页的面板放在左侧（地图铺满），而不是底部：区域够宽时 */
const val SIDE_SHEET_MIN_DP = 800

/** 侧栏宽度 */
val SideSheetWidth = 400.dp

@Composable fun sideSheet(): Boolean = LocalPaneWidth.current >= SIDE_SHEET_MIN_DP.dp

/** 表单类页面（登记、设置、我的）的内容最大宽度：大屏上居中，不会一行拉到底 */
val FormMaxWidth = 640.dp

/** 让内容在宽屏上居中、最宽 [max]：返回左右各需要留的空白 */
fun centeredPadding(available: Dp, max: Dp = FormMaxWidth): Dp = if (available > max) (available - max) / 2 else 0.dp

/** 在 [content] 范围内按实际宽度重新提供 [LocalPaneWidth] */
@Composable
fun PaneWidthScope(modifier: Modifier = Modifier.fillMaxSize(), content: @Composable BoxWithConstraintsScope.() -> Unit) {
  BoxWithConstraints(modifier) { CompositionLocalProvider(LocalPaneWidth provides maxWidth) { content() } }
}

/** 地图视野左边距（像素）：侧栏模式时让出侧栏 */
@Composable
fun mapLeftPaddingPx(normal: Int): Int {
  if (!sideSheet()) return normal
  return with(LocalDensity.current) { (SideSheetWidth + 56.dp).roundToPx() }
}

/** 水平居中的内容留白（给 LazyColumn 的 contentPadding 用） */
fun horizontalCenter(available: Dp, base: Dp = 0.dp): PaddingValues {
  val side = centeredPadding(available) + base
  return PaddingValues(start = side, end = side)
}
