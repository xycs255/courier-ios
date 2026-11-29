package com.courier.helper.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.CourierIcon
import com.courier.helper.ui.icons.DrawInIcon
import com.courier.helper.ui.icons.Ic
import com.courier.helper.ui.icons.SwapIcon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/*
 * 按钮组件（对应样稿「⑩ 按钮组件」）：
 * - 所有可点的 ≥ 44 dp；按下统一缩到 97%、颜色加深、轻震
 * - 不可点时按钮上直接写原因；处理中用转圈代替图标
 * 颜色、尺寸都在这里，页面里不再各写一套。
 */

val AmberInk = Color(0xFF8A5300)
val AmberBg = Color(0xFFFFF3DC)
val FlashAmber = Color(0xFFF5B83D)

/** 品牌蓝（miuix 主色） */
@Composable fun brand(): Color = MiuixTheme.colorScheme.primary

/** 卡片 / 浮钮的白底（深色模式跟随主题） */
@Composable fun surface(): Color = MiuixTheme.colorScheme.surface

@Composable fun ink(): Color = MiuixTheme.colorScheme.onSurface

/** 液态玻璃模式用 [kind] 玻璃，否则用 [normal] 原样式 */
@Composable
private fun Modifier.surfaceOr(kind: GlassKind?, radius: Dp, normal: @Composable Modifier.() -> Modifier): Modifier =
    if (kind != null && glassMode()) this.glassSurface(kind, radius) else this.normal()

/** 颜色压暗一点（按下态） */
fun Color.pressed(): Color = lerp(this, Color.Black, 0.16f)

/**
 * 按下反馈：缩放 + 背景加深 + 轻震。返回 (修饰符, 当前是否按下)。
 */
@Composable
private fun rememberPress(enabled: Boolean, scaleDown: Float = 0.97f): Triple<MutableInteractionSource, Boolean, Float> {
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  // 液态玻璃：按下时玻璃鼓起（像水滴被按压），普通样式按下缩小
  val target = if (glassMode()) 1.04f else scaleDown
  val scale by animateFloatAsState(if (pressed && enabled) target else 1f, if (target > 1f) Motion.settle() else Motion.press, label = "press")
  return Triple(source, pressed && enabled, scale)
}

private fun Modifier.pressable(
    source: MutableInteractionSource,
    scale: Float,
    enabled: Boolean,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier =
    this.graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)

/** 处理中的转圈（代替图标） */
@Composable
fun Spinner(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
  val t = rememberInfiniteTransition(label = "spin")
  val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "angle")
  Canvas(modifier.size(size).graphicsLayer { rotationZ = angle }) {
    val w = this.size.minDimension * 0.12f
    val inset = w / 2
    drawArc(color.copy(alpha = 0.3f), 0f, 360f, false, topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
        size = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w), style = Stroke(w))
    drawArc(color, -90f, 90f, false, topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
        size = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w), style = Stroke(w, cap = StrokeCap.Round))
  }
}

/**
 * 主按钮：高 52、圆角 14、图标 20 + 文字 17 粗。
 * @param disabledText 不可点时显示的原因（如「先选签收方式」）
 * @param loading 处理中：转圈代替图标，不响应点击
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: CourierIcon? = null,
    color: Color = brand(),
    enabled: Boolean = true,
    disabledText: String? = null,
    loading: Boolean = false,
    height: Dp = 52.dp,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(14.dp),
) {
  val haptic = LocalHapticFeedback.current
  val active = enabled && !loading
  val (source, pressed, scale) = rememberPress(active)
  val bg by animateColorAsState(if (pressed) color.pressed() else color, Motion.standard(), label = "primaryBg")
  val alpha by animateFloatAsState(if (enabled) 1f else 0.45f, Motion.standard(), label = "primaryAlpha")
  val label = if (!enabled && disabledText != null) disabledText else text
  Box(
      modifier
          .height(height)
          .pressable(source, scale, active) {
            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
          }
          .alpha(alpha)
          .surfaceOr(glassKindFor(color), height / 2) { clip(shape).background(bg) }
          .padding(horizontal = 16.dp),
      contentAlignment = Alignment.Center) {
        // 文字、图标变化时淡入淡出（「先选签收方式」→「拍照签收」→「正在保存…」）
        AnimatedContent(
            targetState = Triple(label, icon, loading),
            transitionSpec = { fadeIn(Motion.standard()).togetherWith(fadeOut(Motion.standard())) },
            label = "primaryContent") { (t, ic, busy) ->
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                if (busy) Spinner(Color.White, Modifier.padding(end = 8.dp))
                else if (ic != null) CIcon(ic, null, size = 20.dp, tint = Color.White, modifier = Modifier.padding(end = 8.dp))
                Text(t, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
      }
}

/** 次按钮：浅灰底、墨色字（撤销、取消、稍后） */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: CourierIcon? = null,
    enabled: Boolean = true,
    height: Dp = 52.dp,
    color: Color = ink(),
) {
  val (source, pressed, scale) = rememberPress(enabled)
  val fill = softFill()
  val bg by animateColorAsState(if (pressed) fill.pressed() else fill, Motion.standard(), label = "secondaryBg")
  Row(
      modifier
          .height(height)
          .pressable(source, scale, enabled, onClick = onClick)
          .alpha(if (enabled) 1f else 0.45f)
          .surfaceOr(GlassKind.THIN, height / 2) { clip(RoundedCornerShape(14.dp)).outdoorOutline(RoundedCornerShape(14.dp)).background(bg) }
          .padding(horizontal = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center) {
        if (icon != null) CIcon(icon, null, size = 20.dp, tint = color, modifier = Modifier.padding(end = 8.dp))
        Text(text, color = color, fontSize = 17.sp, maxLines = 1)
      }
}

/**
 * 地图浮钮：44 × 44、圆角 14、白底轻阴影、图标 22。
 * [active] 为真（如跟随定位中）时变主色、图标反白。
 */
@Composable
fun MapFab(
    icon: CourierIcon,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: Dp = 48.dp,
) {
  val (source, _, scale) = rememberPress(true, 0.92f)
  val bg by animateColorAsState(if (active) brand() else surface(), Motion.standard(), label = "fabBg")
  Box(
      modifier
          .pressable(source, scale, true, onClick = onClick)
          .semantics { contentDescription = description }
          .surfaceOr(if (active) GlassKind.BLUE else GlassKind.REGULAR, size / 2) { shadow(4.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).outdoorOutline(RoundedCornerShape(14.dp)).background(bg) }
          .size(size),
      contentAlignment = Alignment.Center) {
        CIcon(icon, null, size = 22.dp, tint = if (active) Color.White else ink(), accent = if (active) Color.White else brand())
      }
}

/** 带字的地图浮钮（校正位置） */
@Composable
fun MapPill(icon: CourierIcon, text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val (source, _, scale) = rememberPress(true, 0.95f)
  Row(
      modifier
          .pressable(source, scale, true, onClick = onClick)
          .surfaceOr(GlassKind.REGULAR, 22.dp) { shadow(4.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).outdoorOutline(RoundedCornerShape(14.dp)).background(surface()) }
          .height(48.dp)
          .padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically) {
        CIcon(icon, null, size = 20.dp, tint = ink(), accent = brand())
        Text(text, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp))
      }
}

/** 圆形实心动作（导航 52、电话 44），可带下方小字 */
@Composable
fun RoundAction(
    icon: CourierIcon,
    description: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    iconSize: Dp = 24.dp,
    label: String? = null,
    labelColor: Color = color,
    enabled: Boolean = true,
    iconTint: Color = Color.White,
) {
  val haptic = LocalHapticFeedback.current
  val (source, pressed, scale) = rememberPress(enabled, 0.92f)
  val bg by animateColorAsState(if (pressed) color.pressed() else color, Motion.standard(), label = "roundBg")
  Column(
      modifier
          .pressable(source, scale, enabled) {
            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
          }
          .semantics { contentDescription = description },
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(size).surfaceOr(glassKindFor(color), size / 2) { clip(CircleShape).background(bg) }, contentAlignment = Alignment.Center) {
          CIcon(icon, null, size = iconSize, tint = iconTint)
        }
        if (label != null) Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = labelColor)
      }
}

/** 底部功能键：高 56、圆角 16、图标 22 在上 + 文字 13 */
@Composable
fun ToolKey(
    icon: CourierIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bg: Color = softFill(),
    fg: Color = ink(),
    accent: Color = fg,
    enabled: Boolean = true,
    glassKind: GlassKind = GlassKind.REGULAR,
) {
  val (source, pressed, scale) = rememberPress(enabled, 0.94f)
  val fill by animateColorAsState(if (pressed) bg.pressed() else bg, Motion.standard(), label = "toolBg")
  val glass = glassMode()
  val fgc = if (glass) glassContentColor(glassKind) else fg
  val acc = if (glass && glassKind == GlassKind.AMBER) fgc else if (glass && accent == fg) fgc else accent
  Column(
      modifier
          .height(56.dp)
          .pressable(source, scale, enabled, onClick = onClick)
          .alpha(if (enabled) 1f else 0.45f)
          .surfaceOr(glassKind, 20.dp) { clip(RoundedCornerShape(16.dp)).outdoorOutline(RoundedCornerShape(16.dp)).background(fill) }
          .padding(horizontal = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center) {
        // 下面已经写了文字：图标不再带说明，读屏不会念两遍
        CIcon(icon, null, size = 22.dp, tint = fgc, accent = acc)
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = fgc, maxLines = 1)
      }
}

/** 异常键（琥珀色） */
@Composable
fun ExceptionKey(onClick: () -> Unit, modifier: Modifier = Modifier, label: String = "异常") {
  val dark = isDark()
  val c = tone(Tone.WARN)
  // 户外：白底黑边、琥珀色字（实色底上的白字按钮在一排里太重）
  ToolKey(Ic.Exception, label, onClick, modifier, bg = if (outdoor()) Color.White else c.bg, fg = if (outdoor()) toneInk(Tone.WARN) else c.fg, glassKind = GlassKind.AMBER)
}

/**
 * 选项块（签收方式）：高 52、圆角 12、图标 22 在左。
 * 选中：主色实心、图标反白，颜色平滑过渡。
 */
@Composable
fun ChoiceChip(icon: CourierIcon, text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val haptic = LocalHapticFeedback.current
  val (source, _, scale) = rememberPress(true, 0.96f)
  val bg by animateColorAsState(if (selected) brand() else softFill(), Motion.standard(), label = "chipBg")
  val fg = if (selected) Color.White else ink()
  Row(
      modifier
          .height(52.dp)
          .semantics { this.selected = selected }
          .pressable(source, scale, true, Role.RadioButton) {
            if (!selected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onClick()
          }
          .surfaceOr(if (selected) GlassKind.BLUE else GlassKind.THIN, 26.dp) { clip(RoundedCornerShape(12.dp)).let { m -> if (selected) m else m.outdoorOutline(RoundedCornerShape(12.dp)) }.background(bg) }
          .padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically) {
        CIcon(icon, null, size = 22.dp, tint = fg, accent = if (selected) Color.White else brand())
        Text(
            text,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp))
      }
}

/** 勾选行：选中时 ✓ 一笔画出来 */
@Composable
fun CheckRow(text: String, checked: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
  val haptic = LocalHapticFeedback.current
  val (source, _, scale) = rememberPress(true, 0.98f)
  val box by animateColorAsState(if (checked) brand() else Color.Transparent, Motion.standard(), label = "checkBox")
  val border by animateColorAsState(if (checked) brand() else inkSoft(), Motion.standard(), label = "checkBorder")
  Row(
      modifier
          .fillMaxWidth()
          // 读屏念出「已勾选 / 未勾选」
          .semantics { toggleableState = if (checked) androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off }
          .pressable(source, scale, true, Role.Checkbox) {
            haptic.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
            onToggle()
          }
          .padding(vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(24.dp).surfaceOr(if (checked) GlassKind.BLUE else null, 8.dp) { clip(RoundedCornerShape(6.dp)).background(box).border(2.dp, border, RoundedCornerShape(6.dp)) },
            contentAlignment = Alignment.Center) {
              if (checked) DrawInIcon(Ic.Check, null, size = 18.dp, tint = Color.White, strokeWidth = 2.6f, key = checked, durationMillis = 260)
            }
        Text(text, fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp))
      }
}

/**
 * 分段切换（交通方式）：白色滑块跟着选中项滑过去，选中项图标双色。
 */
@Composable
fun <T> Segmented(
    options: List<Triple<T, CourierIcon, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
) {
  val haptic = LocalHapticFeedback.current
  val index = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
  BoxWithConstraints(modifier.height(height).surfaceOr(GlassKind.THIN, height / 2) { clip(RoundedCornerShape(12.dp)).background(softFill()) }.padding(2.dp)) {
    val w = maxWidth / options.size
    val x by animateDpAsState(w * index, Motion.settle(), label = "segX")
    // 选中块：玻璃模式下是一颗亮玻璃「液滴」，滑动时略微拉长
    val stretch by animateFloatAsState(if (kotlin.math.abs(x.value - (w * index).value) > 1f) 1.12f else 1f, Motion.settle(), label = "segStretch")
    Box(
        Modifier.offset(x = x)
            .width(w)
            .fillMaxHeight()
            .graphicsLayer { scaleX = stretch }
            .surfaceOr(GlassKind.LENS, (height - 4.dp) / 2) { shadow(2.dp, RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp)).background(surface()) })
    Row(Modifier.fillMaxWidth().fillMaxHeight()) {
      options.forEachIndexed { i, (value, icon, label) ->
        val on = i == index
        Row(
            Modifier.width(w)
                .fillMaxHeight()
                .semantics { this.selected = on }
                .clickable(interactionSource = null, indication = null, role = Role.Tab) {
                  if (!on) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onSelect(value)
                  }
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically) {
              CIcon(icon, null, size = 18.dp, tint = if (on) ink() else inkSoft(), accent = if (on) brand() else inkSoft())
              Text(
                  label,
                  fontSize = 14.sp,
                  fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                  color = if (on) ink() else inkSoft(),
                  modifier = Modifier.padding(start = 6.dp))
            }
      }
    }
  }
}

/** 登记入口：扫码大块（96 高主色） */
@Composable
fun BigEntryTile(icon: CourierIcon, title: String, subtitle: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val haptic = LocalHapticFeedback.current
  val (source, pressed, scale) = rememberPress(true, 0.97f)
  val color = brand()
  val bg by animateColorAsState(if (pressed) color.pressed() else color, Motion.standard(), label = "bigTile")
  Row(
      modifier
          .fillMaxWidth()
          .height(96.dp)
          .pressable(source, scale, true) {
            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
          }
          .surfaceOr(GlassKind.BLUE, 28.dp) { clip(RoundedCornerShape(18.dp)).background(bg) }
          .padding(horizontal = 20.dp),
      verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
          CIcon(icon, null, size = 30.dp, tint = Color.White)
        }
        Column(Modifier.padding(start = 16.dp)) {
          Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
          Text(subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
        }
      }
}

/** 登记入口：小块（84 高白底描边，图标 28 双色） */
@Composable
fun EntryTile(icon: CourierIcon, title: String, subtitle: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val (source, pressed, scale) = rememberPress(true, 0.95f)
  val base = surface()
  val bg by animateColorAsState(if (pressed) softFill() else base, Motion.standard(), label = "tile")
  Column(
      modifier
          .height(84.dp)
          .pressable(source, scale, true, onClick = onClick)
          .surfaceOr(GlassKind.REGULAR, 22.dp) { clip(RoundedCornerShape(16.dp)).background(bg).border(1.dp, MiuixTheme.colorScheme.dividerLine, RoundedCornerShape(16.dp)) },
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center) {
        CIcon(icon, null, size = 28.dp, tint = ink(), accent = brand())
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
        if (subtitle != null) Text(subtitle, fontSize = 11.sp, color = inkSoft())
      }
}

/**
 * 取景框上的圆钮（扫码页）：52 圆、半透明白底、图标反白；[on] 时琥珀底（闪光灯开）。
 * 图标切换时旧图标缩小淡出、新图标弹出。
 */
@Composable
fun DarkRoundButton(
    icon: CourierIcon,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    size: Dp = 52.dp,
    label: String? = null,
) {
  val haptic = LocalHapticFeedback.current
  val (source, _, scale) = rememberPress(true, 0.9f)
  val bg by animateColorAsState(if (on) FlashAmber else Color.White.copy(alpha = 0.16f), Motion.standard(), label = "darkBg")
  Column(
      modifier
          .pressable(source, scale, true) {
            haptic.performHapticFeedback(if (on) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
            onClick()
          }
          .semantics { contentDescription = description },
      horizontalAlignment = Alignment.CenterHorizontally) {
        // 液态玻璃：相机画面上的深色玻璃圆钮，打开的闪光灯是琥珀玻璃
        val face = if (glassMode()) Modifier.glassSurface(if (on) GlassKind.AMBER else GlassKind.REGULAR, size / 2, dark = true) else Modifier.clip(CircleShape).background(bg)
        Box(Modifier.size(size).then(face), contentAlignment = Alignment.Center) {
          SwapIcon(icon, null, size = 24.dp, tint = if (on) (if (glassMode()) Color(0xFFFFD27A) else Ink) else Color.White)
        }
        if (label != null) Text(label, fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 4.dp))
      }
}

/** 撑开剩余空间的占位 */
@Composable fun androidx.compose.foundation.layout.RowScope.Fill() = Spacer(Modifier.weight(1f))

/** 滑块上的双箭头：轻轻往右「推」，提示滑动方向 */
@Composable
fun NudgingSlideIcon(color: Color, accent: Color) {
  val t = rememberInfiniteTransition(label = "nudge")
  val dx by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse), label = "dx")
  CIcon(Ic.Slide, null, size = 26.dp, tint = color, accent = accent, modifier = Modifier.graphicsLayer { translationX = dx * 3.dp.toPx() })
}

/** 滑到头：✓ 一笔画出 */
@Composable
fun SlideDoneIcon(color: Color) {
  DrawInIcon(Ic.Check, "已确认", size = 26.dp, tint = color, strokeWidth = 2.6f, durationMillis = 280)
}

/** 状态切换的内容（文字 ↔ 转圈等）：缩放淡入 */
@Composable
fun <T> PopSwap(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
  AnimatedContent(
      targetState = target,
      modifier = modifier,
      transitionSpec = {
        (scaleIn(Motion.settle(), initialScale = 0.8f) + fadeIn(Motion.standard())).togetherWith(scaleOut(Motion.standard(), targetScale = 0.8f) + fadeOut(Motion.standard()))
      },
      label = "popSwap") { content(it) }
}
