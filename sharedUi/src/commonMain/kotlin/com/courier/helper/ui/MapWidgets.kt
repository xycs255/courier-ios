package com.courier.helper.ui

import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.clickable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.GlassShape
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.ui.theme.Green
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 深色（高德夜间地图）上的路线配色：更亮的线 + 深色描边，图钉加白边 */
object MapInk {
  /** 路线主线颜色 */
  val RouteDark = Color(0xFF3EE6A2)
  /** 路线外圈描边：把亮线和夜间地图上的浅灰道路分开 */
  val CasingDark = Color(0xE6081410)
  /** 当前站图钉：Navy 在夜间地图上几乎看不见，换亮蓝 */
  val CurrentDark = Color(0xFF3B7BF0)

  /** 线宽按屏幕密度换算（地图的线宽单位是像素） */
  fun px(density: Float, dp: Float): Float = dp * density
}

// ---------------- 地图上的悬浮控件 ----------------

/** 地图图例 */
@Composable
fun MapLegend(items: List<Pair<Color, String>>, modifier: Modifier = Modifier) {
  Column(
      modifier
          .shadow(3.dp, RoundedCornerShape(12.dp))
          .clip(RoundedCornerShape(12.dp))
          .background(MiuixTheme.colorScheme.surface)
          .padding(horizontal = 12.dp, vertical = 8.dp)) {
        items.forEach { (c, t) ->
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(c))
            Text(t, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
          }
        }
      }
}

// ---------------- 地图 + 可拖动底部面板 ----------------

/**
 * 面板内容报告自己的实际高度（像素）：面板按内容收高，内容少时不留一大片空白、多给地图。
 * 在可滚动的内容上 `.wrapContentHeight().onSizeChanged { LocalSheetContentHeight.current(it.height) }`（放在 verticalScroll 之后）。
 */
val LocalSheetContentHeight = androidx.compose.runtime.staticCompositionLocalOf<(Int) -> Unit> { {} }

/**
 * 上方地图、下方可上下拖动的白色面板（两档：[collapsedFraction] / [expandedFraction] 屏高）。
 * 拖动只在面板顶部把手区域生效，面板内容可以正常滚动。
 * 内容报告了高度（[LocalSheetContentHeight]）时，面板最高只到内容的高度。
 */
@Composable
fun MapSheetLayout(
    map: @Composable () -> Unit,
    overlay: @Composable (sheetTop: Dp) -> Unit,
    sheetHeader: @Composable ColumnScope.() -> Unit = {},
    sheetContent: @Composable ColumnScope.() -> Unit,
    collapsedFraction: Float = 0.45f,
    expandedFraction: Float = 0.85f,
    bottomBar: (@Composable () -> Unit)? = null,
) {
  BoxWithConstraints(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background)) {
    // 大屏（样稿 ㉚ ㉛）：地图铺满，面板改成浮在左侧的侧栏
    if (maxWidth >= SIDE_SHEET_MIN_DP.dp) {
      SideSheetLayout(map, overlay, sheetHeader, sheetContent, bottomBar, maxHeight)
      return@BoxWithConstraints
    }
    val density = LocalDensity.current
    val fullPx = with(density) { maxHeight.toPx() }
    // 面板需要的高度 = 把手 + 顶部信息 + 内容（内容报告了才知道；没报告时按比例）
    var headerPx by remember { mutableStateOf(0) }
    var contentPx by remember { mutableStateOf(0) }
    val handlePx = with(density) { 20.dp.toPx() }
    val needed = if (contentPx > 0) handlePx + headerPx + contentPx else Float.MAX_VALUE
    // 内容少：面板只到内容的高度（地图多露一些）；内容多：最高到 [collapsedFraction]，可再往上拖到 [expandedFraction]
    val collapsed = maxOf(fullPx * (1 - collapsedFraction), fullPx - needed)
    val expanded = maxOf(fullPx * (1 - expandedFraction), fullPx - needed).coerceAtMost(collapsed)
    val top = remember { Animatable(collapsed) }
    val scope = rememberCoroutineScope()
    /** 用户把面板拖到了上面一档 */
    var up by remember { mutableStateOf(false) }
    // 第一次直接就位；之后默认高度变化（未定位 → 已定位、展开运单信息）时平滑过渡
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(collapsed, expanded) {
      val target = if (up) expanded else collapsed
      if (!placed) {
        top.snapTo(target)
        placed = contentPx > 0
      } else top.animateTo(target, Motion.settle())
    }
    // 跟手拖动；松手时接上手指速度：快速上甩展开、下甩收起，否则停到较近的一档
    val dragState = rememberDraggableState { dy -> scope.launch { top.snapTo((top.value + dy).coerceIn(expanded, collapsed)) } }
    suspend fun settle(velocity: Float) {
      val target =
          when {
            velocity < -800f -> expanded
            velocity > 800f -> collapsed
            top.value < (collapsed + expanded) / 2 -> expanded
            else -> collapsed
          }
      up = target == expanded && expanded < collapsed
      top.animateTo(target, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow), initialVelocity = velocity)
    }

    // 液态玻璃：记录地图画面，面板、浮钮、底栏都透出真实地图
    val glass = glassMode()
    val mapBackdrop = rememberLayerBackdrop()
    val sheetShape = remember { GlassShape(30.dp, 30.dp, 0.dp, 0.dp) }
    // 地图始终铺满全屏、面板盖在上面（拖动面板时不改变地图尺寸，避免真机上卡顿闪烁）
    Box(Modifier.fillMaxSize().then(if (glass && !glassLiteMode()) Modifier.layerBackdrop(mapBackdrop) else Modifier)) { map() }
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassBackdrop provides if (glass) mapBackdrop else null) {
    // 浮钮跟着面板顶边走：单独一层重组，拖动面板时不重组面板内容
    SheetOverlay(overlay) { with(density) { top.value.toDp() } }
    // 面板高度固定为最高一档（多出的部分在屏幕下面）：拖动只改位置，不改玻璃和内容的尺寸，
    // 以前逐帧改面板高度，整块内容每帧重新排版、玻璃每帧重画，拖起来卡
    Column(
        Modifier.offset { IntOffset(0, top.value.roundToInt()) }
            .fillMaxWidth()
            .height(with(density) { (fullPx - expanded).toDp() })
            .then(
                if (glass) Modifier.glassSurface(GlassKind.THICK, sheetShape)
                else
                    Modifier.shadow(12.dp, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                        .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                        .background(MiuixTheme.colorScheme.surface))) {
          Column(
              Modifier.fillMaxWidth().onSizeChanged { headerPx = it.height - handlePx.roundToInt() }.draggable(dragState, Orientation.Vertical, onDragStopped = { v -> settle(v) })) {
                // 把手：点一下展开 / 收起
                Box(
                    Modifier.fillMaxWidth()
                        .height(20.dp)
                        .clickable(interactionSource = null, indication = null) {
                          val target = if (top.value > (collapsed + expanded) / 2) expanded else collapsed
                          up = target == expanded && expanded < collapsed
                          scope.launch { top.animateTo(target, Motion.settle()) }
                        },
                    contentAlignment = Alignment.Center) {
                      Box(Modifier.size(36.dp, 4.dp).clip(CircleShape).background(MiuixTheme.colorScheme.dividerLine))
                    }
                sheetHeader()
              }
          // 内容区只占屏幕上露出来的那段（排版阶段读面板位置，不触发重组），滚到底能看到最后一行
          Column(
              Modifier.fillMaxWidth().layout { m, c ->
                val visible = (fullPx - top.value - handlePx - headerPx).roundToInt().coerceIn(0, c.maxHeight)
                val pl = m.measure(c.copy(minHeight = visible, maxHeight = visible))
                layout(pl.width, c.maxHeight) { pl.place(0, 0) }
              }) {
                androidx.compose.runtime.CompositionLocalProvider(LocalSheetContentHeight provides { h -> contentPx = h }) { sheetContent() }
              }
        }
    if (bottomBar != null) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) { bottomBar() }
    }
  }
}

@Composable
private fun SheetOverlay(overlay: @Composable (sheetTop: Dp) -> Unit, top: () -> Dp) {
  overlay(top())
}

/** 大屏：地图铺满，左侧固定一块侧栏（顶部信息 + 可滚动内容 + 底部操作） */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.SideSheetLayout(
    map: @Composable () -> Unit,
    overlay: @Composable (sheetTop: Dp) -> Unit,
    sheetHeader: @Composable ColumnScope.() -> Unit,
    sheetContent: @Composable ColumnScope.() -> Unit,
    bottomBar: (@Composable () -> Unit)?,
    height: Dp,
) {
  val glass = glassMode()
  val mapBackdrop = rememberLayerBackdrop()
  val shape = RoundedCornerShape(24.dp)
  Box(Modifier.fillMaxSize().then(if (glass && !glassLiteMode()) Modifier.layerBackdrop(mapBackdrop) else Modifier)) { map() }
  androidx.compose.runtime.CompositionLocalProvider(LocalGlassBackdrop provides if (glass) mapBackdrop else null) {
    // 浮钮等：放在侧栏右边的地图上；「面板顶边」取屏幕底部，浮钮落在右下角
    Box(Modifier.fillMaxSize().padding(start = SideSheetWidth + 16.dp)) { overlay(height - 16.dp) }
    Column(
        Modifier.statusBarsPadding()
            .padding(start = 16.dp, top = 12.dp, bottom = 16.dp)
            .width(SideSheetWidth)
            .fillMaxHeight()
            .then(
                if (glass) Modifier.glassSurface(GlassKind.THICK, 24.dp)
                else Modifier.shadow(12.dp, shape).clip(shape).background(MiuixTheme.colorScheme.surface))) {
          Column(Modifier.fillMaxWidth().padding(top = 14.dp)) { sheetHeader() }
          Column(Modifier.weight(1f).fillMaxWidth()) { sheetContent() }
          if (bottomBar != null) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))) { bottomBar() }
        }
  }
}

// ---------------- 滑动确认按钮 ----------------

/**
 * 绿色「滑动送达」按钮（样稿 ⑩）：高 56、圆角 16、滑块 56 × 50。
 * 双箭头轻推提示方向；滑过的部分加深、文字变淡；过 85% 轻震一下，松手才算；到头 ✓ 一笔画出。
 */
@Composable
fun SlideToConfirm(text: String, color: Color, onConfirm: () -> Unit, modifier: Modifier = Modifier) {
  val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
  // 手势协程会一直运行：用最新的回调（同地址件数变化后，送达的是当时的那几件）
  val confirm by androidx.compose.runtime.rememberUpdatedState(onConfirm)
  val deep = color.pressed()
  val glass = glassMode()
  BoxWithConstraints(
      modifier.height(if (glass) 60.dp else 56.dp).then(if (glass) Modifier.glassSurface(GlassKind.GREEN, 30.dp) else Modifier.clip(RoundedCornerShape(16.dp)).background(color))) {
    val density = LocalDensity.current
    val thumbW = 56.dp
    val maxX = with(density) { (maxWidth - thumbW - 6.dp).toPx() }
    val x = remember { Animatable(0f) }
    var done by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val progress = if (maxX > 0) (x.value / maxX).coerceIn(0f, 1f) else 0f
    // 滑过的部分加深
    Box(
        Modifier.fillMaxHeight()
            .width(with(density) { (x.value + (thumbW + 3.dp).toPx()).toDp() })
            .clip(RoundedCornerShape(if (glass) 30.dp else 16.dp))
            .background(deep.copy(alpha = (progress * (if (glass) 0.9f else 1.6f)).coerceIn(0f, 1f))))
    // 拖得越远文字越淡
    Text(
        text,
        color = Color.White.copy(alpha = (1f - progress * 1.4f).coerceIn(0f, 1f)),
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.align(Alignment.Center).padding(start = thumbW))
    Box(
        Modifier.offset { IntOffset(x.value.roundToInt(), 0) }
            .padding(if (glass) 4.dp else 3.dp)
            .size(thumbW, if (glass) 52.dp else 50.dp)
            .then(
                if (glass) Modifier.glassSurface(GlassKind.LENS, 26.dp).background(Color.White.copy(alpha = 0.55f), RoundedCornerShape(26.dp))
                else Modifier.shadow(3.dp, RoundedCornerShape(13.dp)).clip(RoundedCornerShape(13.dp)).background(Color.White))
            // 读屏 / 开关控制：双击直接确认（拖不了滑块的人也能送达）
            .semantics {
              contentDescription = "滑动送达滑块"
              onClick(label = text) {
                confirm()
                true
              }
            }
            .pointerInput(maxX) {
              detectHorizontalDragGestures(
                  onDragEnd = {
                    scope.launch {
                      if (done) return@launch
                      armed = false
                      if (x.value > maxX * 0.85f) {
                        done = true
                        x.animateTo(maxX, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium))
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                        confirm()
                        // 页面若还在（例如送达后留在本页），停一下再弹回
                        kotlinx.coroutines.delay(700)
                        done = false
                        x.animateTo(0f, Motion.settle())
                      } else {
                        // 没拖到头：弹回起点
                        x.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
                      }
                    }
                  },
                  onHorizontalDrag = { change, dx ->
                    change.consume()
                    // 刚确认、还没复位时不再响应
                    if (!done) {
                      scope.launch { x.snapTo((x.value + dx).coerceIn(0f, maxX)) }
                      val over = x.value + dx > maxX * 0.85f
                      if (over != armed) {
                        armed = over
                        if (over) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                      }
                    }
                  })
            },
        contentAlignment = Alignment.Center) {
          if (done) SlideDoneIcon(color) else NudgingSlideIcon(color, androidx.compose.ui.graphics.lerp(color, Color.White, 0.45f))
        }
  }
}


/** 调整地图视野时底部需要让出的像素（面板收起时的高度 + 余量） */
@Composable
fun sheetBottomPaddingPx(collapsedFraction: Float): Int {
  val density = LocalDensity.current
  // 侧栏模式：底部没有面板
  if (sideSheet()) return with(density) { 120.dp.roundToPx() }
  val h = with(density) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp() }
  return with(density) { (h * collapsedFraction + 24.dp).roundToPx() }
}

/**
 * 选出行方式（电动车 / 驾车 / 步行）：三选一，选了才换（以前点一下就轮换，误触后路线和用时全变）。
 * 选择会存成默认出行方式。
 */
@androidx.compose.runtime.Composable
fun TravelModeDialog(show: Boolean, current: com.courier.helper.data.TravelMode, onPick: (com.courier.helper.data.TravelMode) -> Unit, onDismiss: () -> Unit) {
  top.yukonga.miuix.kmp.window.WindowDialog(show = show, title = "出行方式", summary = "影响路线、用时和导航，之后都按这个算", onDismissRequest = onDismiss) {
    androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
      com.courier.helper.data.TravelMode.entries.forEach { m ->
        ChoiceChip(modeIcon(m), m.label, selected = m == current, onClick = { onPick(m) }, modifier = Modifier.fillMaxWidth())
      }
      top.yukonga.miuix.kmp.basic.TextButton(text = "取消", onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
  }
}
