package com.courier.helper.ui.icons

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.courier.helper.ui.Motion
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 图标的一笔：描线或实心点；accent 为强调色部件 */
class IconPart internal constructor(val pathData: String, val accent: Boolean, val filled: Boolean) {
  val path: Path by lazy { PathParser().parsePathString(pathData).toPath() }

  /** 按 M 拆开的各段（一笔画出来的动画按段量长度；图标里都是绝对坐标的 M） */
  internal val contours: List<Path> by lazy { pathData.split(Regex("(?=M)")).filter { it.isNotBlank() }.map { PathParser().parsePathString(it).toPath() } }
}

/** 一个派件线性图标（24 × 24 格） */
class CourierIcon internal constructor(val name: String, val parts: List<IconPart>) {
  override fun toString() = "Ic.$name"
}

internal fun icon(name: String, vararg parts: IconPart) = CourierIcon(name, parts.toList())

internal fun line(d: String) = IconPart(d, accent = false, filled = false)

internal fun accent(d: String) = IconPart(d, accent = true, filled = false)

internal fun dot(d: String) = IconPart(d, accent = false, filled = true)

internal fun accentDot(d: String) = IconPart(d, accent = true, filled = true)

/** 线宽（24 格单位）：与样稿一致 */
const val ICON_STROKE = 2f

/**
 * 画一个派件图标。
 * @param tint 主体颜色
 * @param accent 强调部件颜色（默认与主体同色＝单色图标）
 * @param accentProgress 强调部件画出的比例 0~1（✓ 一笔画出来的动画）
 */
@Composable
fun CourierIconView(
    icon: CourierIcon,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = MiuixTheme.colorScheme.onSurface,
    accent: Color = tint,
    strokeWidth: Float = ICON_STROKE,
    accentProgress: () -> Float = { 1f },
) {
  val semantics =
      if (contentDescription != null)
          Modifier.semantics {
            this.contentDescription = contentDescription
            role = Role.Image
          }
      else Modifier
  Spacer(
      modifier.then(semantics).size(size).drawWithCache {
        val scale = this.size.minDimension / 24f
        val m = Matrix().apply { scale(scale, scale) }
        val paths =
            icon.parts.map { p ->
              Path().apply {
                addPath(p.path)
                transform(m)
              }
            }
        // 只有强调部件做动画，按段缩放好备用
        val contours =
            icon.parts.map { p ->
              if (!p.accent || p.filled) emptyList()
              else
                  p.contours.map { c ->
                    Path().apply {
                      addPath(c)
                      transform(m)
                    }
                  }
            }
        val stroke = Stroke(width = strokeWidth * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val measure = PathMeasure()
        onDrawBehind {
          val progress = accentProgress().coerceIn(0f, 1f)
          icon.parts.forEachIndexed { i, p ->
            val color = if (p.accent) accent else tint
            var path = paths[i]
            if (p.accent && progress < 1f) {
              if (progress <= 0f) return@forEachIndexed
              if (p.filled) {
                // 实心点：按比例淡入
                drawPath(path, color.copy(alpha = color.alpha * progress), style = Fill)
                return@forEachIndexed
              }
              path = trimmed(measure, contours[i], progress)
            }
            drawPath(path, color, style = if (p.filled) Fill else stroke)
          }
        }
      })
}

/** 取一条多段路径的前 [fraction]，按总长度分配到各段 */
private fun trimmed(measure: PathMeasure, contours: List<Path>, fraction: Float): Path {
  val lengths =
      contours.map {
        measure.setPath(it, false)
        measure.length
      }
  var remain = lengths.sum() * fraction
  val dst = Path()
  for ((i, c) in contours.withIndex()) {
    if (remain <= 0f) break
    measure.setPath(c, false)
    measure.getSegment(0f, minOf(lengths[i], remain), dst, true)
    remain -= lengths[i]
  }
  return dst
}

/**
 * 出现时强调部件一笔画出来（如 ✓），[key] 变化时重画。
 * 颜色变化也平滑过渡。
 */
@Composable
fun DrawInIcon(
    icon: CourierIcon,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = MiuixTheme.colorScheme.onSurface,
    accent: Color = tint,
    strokeWidth: Float = ICON_STROKE,
    key: Any? = Unit,
    durationMillis: Int = 360,
) {
  val progress = remember(key) { Animatable(0f) }
  LaunchedEffect(key) { progress.animateTo(1f, tween(durationMillis, easing = FastOutSlowInEasing)) }
  val t by animateColorAsState(tint, Motion.standard(), label = "iconTint")
  val a by animateColorAsState(accent, Motion.standard(), label = "iconAccent")
  CourierIconView(icon, contentDescription, modifier, size, t, a, strokeWidth) { progress.value }
}

/** 常用写法：颜色变化时平滑过渡 */
@Composable
fun CIcon(
    icon: CourierIcon,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = MiuixTheme.colorScheme.onSurface,
    accent: Color = tint,
    strokeWidth: Float = ICON_STROKE,
) {
  val t by animateColorAsState(tint, Motion.standard(), label = "iconTint")
  val a by animateColorAsState(accent, Motion.standard(), label = "iconAccent")
  CourierIconView(icon, contentDescription, modifier, size, t, a, strokeWidth)
}

/** 开关类图标（闪光灯、提示音、跟随定位）换图标时：旧的缩小淡出，新的弹出 */
@Composable
fun SwapIcon(
    icon: CourierIcon,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = MiuixTheme.colorScheme.onSurface,
    accent: Color = tint,
) {
  androidx.compose.animation.AnimatedContent(
      targetState = icon,
      modifier = modifier,
      transitionSpec = {
        (androidx.compose.animation.scaleIn(Motion.settle(), initialScale = 0.6f) + androidx.compose.animation.fadeIn(Motion.standard()))
            .togetherWith(androidx.compose.animation.scaleOut(Motion.standard(), targetScale = 0.6f) + androidx.compose.animation.fadeOut(Motion.standard()))
      },
      label = "swapIcon") { ic ->
        CIcon(ic, contentDescription, size = size, tint = tint, accent = accent)
      }
}
