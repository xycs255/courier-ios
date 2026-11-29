package com.courier.helper.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset

/**
 * 动效约定（全 APP 统一）：
 * - 页面切换、展开收起：280 ms，先快后慢（FastOutSlowIn）
 * - 跟手的东西（面板、滑块、按下回弹）：弹簧，不设固定时长，松手时接上手指速度
 * - 数字变化：新数字从下往上顶替旧数字
 * 系统「开发者选项 → 动画时长缩放」设为关闭时，Compose 会自动跳过这些动画。
 */
object Motion {
  const val DURATION = 280

  fun <T> standard(): FiniteAnimationSpec<T> = tween(DURATION, easing = FastOutSlowInEasing)

  /** 面板、滑块回位：轻微回弹 */
  fun <T> settle(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

  /** 按下缩放：快速、不回弹 */
  val press = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)

  /** 列表增删、换位 */
  val itemPlacement = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset(1, 1))
}

/** 可点击 + 按下时轻微缩小（卡片、大按钮的触感反馈） */
fun Modifier.pressClick(enabled: Boolean = true, scaleDown: Float = 0.97f, role: androidx.compose.ui.semantics.Role? = androidx.compose.ui.semantics.Role.Button, onClick: () -> Unit): Modifier =
    this.then(
        Modifier.pressScaleInternal(enabled, scaleDown, role, onClick),
    )

/** 读屏念成「按钮」（[role]） */
private fun Modifier.pressScaleInternal(enabled: Boolean, scaleDown: Float, role: androidx.compose.ui.semantics.Role?, onClick: () -> Unit): Modifier =
    composed {
      val source = remember { MutableInteractionSource() }
      val pressed by source.collectIsPressedAsState()
      val scale by animateFloatAsState(if (pressed && enabled) scaleDown else 1f, Motion.press, label = "press")
      this.graphicsLayer {
            scaleX = scale
            scaleY = scale
          }
          .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)
    }

/** 数字变化：新值从下往上顶上来（变小时反过来） */
@Composable
fun AnimatedCount(value: Int, content: @Composable (Int) -> Unit) {
  AnimatedContent(
      targetState = value,
      transitionSpec = { countTransition() },
      label = "count") { v ->
        content(v)
      }
}

private fun AnimatedContentTransitionScope<Int>.countTransition(): ContentTransform {
  val up = targetState > initialState
  return (slideInVertically(Motion.standard()) { h -> if (up) h else -h } + fadeIn(Motion.standard()))
      .togetherWith(slideOutVertically(Motion.standard()) { h -> if (up) -h else h } + fadeOut(Motion.standard()))
      .using(SizeTransform(clip = true))
}

/**
 * 点击区域至少 48 × 48dp（戴手套、单手也点得中），外观不变：小按钮在布局里占够 48dp、内容居中，
 * 系统会把小于 48dp 的可点区域扩展到这块空间里。放在修饰符链的最外层（pressClick / clickable 之前）。
 */
fun Modifier.touchTarget(min: androidx.compose.ui.unit.Dp = 48.dp): Modifier =
    this.layout { measurable, constraints ->
      val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
      val m = min.roundToPx()
      val w = maxOf(p.width, m).coerceIn(constraints.minWidth, constraints.maxWidth)
      val h = maxOf(p.height, m).coerceIn(constraints.minHeight, constraints.maxHeight)
      layout(w, h) { p.place((w - p.width) / 2, (h - p.height) / 2) }
    }
