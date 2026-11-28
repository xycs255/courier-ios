package com.courier.helper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.data.CheckStatus
import com.courier.helper.ui.theme.Amber
import com.courier.helper.ui.theme.Green
import com.courier.helper.ui.theme.Red
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

// ---------- 页面骨架（miuix） ----------

@Composable
fun BackButton(onBack: () -> Unit) {
  IconButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp)) {
    com.courier.helper.ui.icons.CIcon(com.courier.helper.ui.icons.Ic.Back, "返回", size = 24.dp, tint = MiuixTheme.colorScheme.onBackground)
  }
}

/**
 * 列表类页面：HyperOS 风格大标题，上滑折叠，弹性滚动。
 * @param onBack 为空时不显示返回按钮（首页）
 */
@Composable
fun ListPage(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    state: LazyListState = rememberLazyListState(),
    /** 大屏：放在列表左边的一栏（如登记核对时的面单照片，样稿 ㉙） */
    side: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
  val behavior = MiuixScrollBehavior()
  // 大屏：表单内容最宽 640dp 居中（样稿 ㉝）；左边有一栏时不居中
  val inset = if (side == null) centeredPadding(LocalPaneWidth.current) else 0.dp
  // 模糊：页面内容作为背景采样，顶栏、底栏做成毛玻璃（内容从栏下面滚过）
  val backdrop = top.yukonga.miuix.kmp.blur.rememberLayerBackdrop()
  // 液态玻璃：模糊地图壁纸单独记录，分组卡片透出壁纸（不采样自己）
  val wallpaper = top.yukonga.miuix.kmp.blur.rememberLayerBackdrop()
  val glass = glassMode()
  val blur = blurActive() || glass
  val pageBg = MiuixTheme.colorScheme.surface
  androidx.compose.runtime.CompositionLocalProvider(
      LocalPageBackdrop provides if (blur) backdrop else null,
      LocalGlassBackdrop provides if (glass) wallpaper else null) {
    Scaffold(
        topBar = {
          TopAppBar(
              title = title,
              modifier = Modifier.barSurface().padding(horizontal = inset),
              color = Color.Transparent,
              scrollBehavior = behavior,
              navigationIcon = { if (onBack != null) BackButton(onBack) },
              actions = actions,
          )
        },
        bottomBar = {
          if (inset > 0.dp) Box(Modifier.fillMaxWidth().barSurface().padding(horizontal = inset)) { bottomBar() } else bottomBar()
        },
    ) { pad ->
      Box(
          Modifier.fillMaxSize()
              .then(if (blur) Modifier.layerBackdrop(backdrop) else Modifier)
              .background(pageBg)) {
            if (glass) Box(Modifier.fillMaxSize().layerBackdrop(wallpaper)) { MapWallpaper() }
            val list = @Composable { m: Modifier ->
              LazyColumn(
                  state = state,
                  modifier =
                      m.fillMaxHeight()
                          .imePadding()
                          .scrollEndHaptic()
                          .overScrollVertical()
                          .nestedScroll(behavior.nestedScrollConnection),
                  contentPadding = PaddingValues(start = inset, end = inset, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 24.dp),
                  overscrollEffect = null,
                  content = content,
              )
            }
            if (side != null) {
              Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(0.46f).fillMaxHeight().padding(start = 12.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 12.dp)) { side() }
                PaneWidthScope(Modifier.weight(0.54f).fillMaxHeight()) { list(Modifier) }
              }
            } else list(Modifier)
          }
    }
  }
}

/** 地图、相机等全屏内容页面：小标题栏 */
@Composable
fun PlainPage(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
  Scaffold(
      topBar = { SmallTopAppBar(title = title, navigationIcon = { BackButton(onBack) }, actions = actions) },
      content = content,
  )
}

/** 分组：小标题 + 圆角卡片 */
fun LazyListScope.section(
    title: String?,
    key: String? = null,
    /** 放输入框、文字时用 12dp 内边距；放设置项（自带边距）时用 0 */
    padded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
  item(key = key) {
    Column {
      if (title != null) SmallTitle(text = title)
      if (glassMode()) {
        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 6.dp)
                .glassSurface(GlassKind.REGULAR, 22.dp)
                .padding(if (padded) 12.dp else 0.dp),
            content = content)
      } else {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 6.dp),
            insideMargin = PaddingValues(if (padded) 12.dp else 0.dp),
            content = content)
      }
    }
  }
}

/** 彩色小标签 */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
  Text(
      text,
      color = color,
      fontSize = 12.sp,
      fontWeight = FontWeight.Medium,
      modifier =
          modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp))
}

fun checkLabel(status: Int): Pair<String, Color>? =
    when (status) {
      CheckStatus.OK -> "核对通过" to Green
      CheckStatus.WARN -> "需留意" to Amber
      CheckStatus.ERROR -> "核对异常" to Red
      else -> null
    }

/** 次要说明文字颜色 */
@Composable fun summaryColor() = MiuixTheme.colorScheme.onSurfaceVariantSummary

/** 改约时在备注里记录原派送日期 */
fun rescheduleRemark(remark: String, from: String): String {
  val note = "改约自 ${from.substring(5)}"
  return if (remark.isBlank()) note else if (remark.contains("改约自")) remark.replace(Regex("改约自 \\d{2}-\\d{2}"), note) else "$remark；$note"
}

/** 页面里常用的「单号 / 时间」小字 */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary) {
  Text(text, color = color, fontSize = 13.sp, modifier = modifier)
}
