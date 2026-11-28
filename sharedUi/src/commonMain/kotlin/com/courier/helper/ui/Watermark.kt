package com.courier.helper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 首页水印文字 */
const val HOME_WATERMARK = "禁止盗用 Nomyhome"

/**
 * 在内容上面铺一层斜着的淡色文字水印。只画不拦截：不影响点击、滚动，也不会被读屏软件读出来。
 */
@Composable
fun Modifier.watermark(text: String = HOME_WATERMARK): Modifier {
  val density = LocalDensity.current
  // 浅色 / 深色都很淡，不抢内容；户外高对比时再淡一点（背景更白，字更显眼）
  val color = MiuixTheme.colorScheme.onSurface.copy(alpha = if (outdoor()) 0.05f else if (isDark()) 0.08f else 0.065f)
  val measurer = rememberTextMeasurer()
  val layout = remember(text, color, density) { measurer.measure(text, TextStyle(color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)) }
  val stepX = with(density) { 210.dp.toPx() }
  val stepY = with(density) { 140.dp.toPx() }
  return this.drawWithContent {
    drawContent()
    // 旋转后要铺满整屏：按对角线长度画一个更大的网格
    val diag = kotlin.math.hypot(size.width, size.height)
    rotate(-24f) {
      val cx = size.width / 2
      val cy = size.height / 2
      var row = 0
      var y = cy - diag / 2
      while (y < cy + diag / 2) {
        // 隔行错开半格，不排成一条条竖线
        var x = cx - diag / 2 + if (row % 2 == 0) 0f else stepX / 2
        while (x < cx + diag / 2) {
          // 以 (x, y) 为文字基线中点，和以前用 Paint 居中画的位置一样
          drawText(layout, topLeft = androidx.compose.ui.geometry.Offset(x - layout.size.width / 2f, y - layout.firstBaseline))
          x += stepX
        }
        y += stepY
        row++
      }
    }
  }
}
