package com.courier.helper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape

/*
 * 液态玻璃界面（样稿 ⑬–⑳，「我的 → 主题设置 → 液态玻璃」打开且 Android 13+ 时使用）：
 * 地图为底，玻璃为面。首页和列表页用模糊地图作壁纸；地图页透出真实地图；扫码页透出相机画面。
 */

/** 玻璃种类（规范 ⑲）：三种厚度 + 着色玻璃 + 亮玻璃「液滴」 */
enum class GlassKind {
  /** 薄：叠在玻璃上的小块（分段、标签、次按钮） */
  THIN,
  /** 常规：浮钮、底栏、标题卡、设置分组 */
  REGULAR,
  /** 厚：底部面板、签收页（大段文字） */
  THICK,
  /** 蓝色玻璃：扫码登记、导航、选中项 */
  BLUE,
  /** 绿色玻璃：滑动送达、拍照签收、拨打 */
  GREEN,
  /** 琥珀玻璃：异常、备注、提醒 */
  AMBER,
  /** 亮玻璃：分段选中块、下一站卡片、滑块 */
  LENS,
}

/** 是否使用液态玻璃界面 */
/** 液态玻璃开着且设备支持；户外高对比时不用玻璃（半透明在强光下看不清） */
@Composable fun glassMode(): Boolean = LocalUiSettings.current.let { it.liquidGlass && !it.outdoor } && effectsSupported()

/** 当前区域里玻璃要透出的背景（壁纸、地图或相机画面）；null 时玻璃退回半透明填色 + 光边 */
val LocalGlassBackdrop = compositionLocalOf<Backdrop?> { null }

/** 玻璃材质（模糊半径 + 颜色层），与样稿的透明度一致 */
private fun material(kind: GlassKind, dark: Boolean): GlassMaterial {
  fun over(argb: Long, blur: Dp, soft: Long? = null) =
      GlassMaterial(
          blurRadius = blur,
          first = GlassColorLayer(Color(argb), GlassColorBlendMode.SrcOver),
          second = soft?.let { GlassColorLayer(Color(it), GlassColorBlendMode.SoftLight) })
  return if (!dark) {
    when (kind) {
      GlassKind.THIN -> over(0x42FFFFFF, 14.dp)
      GlassKind.REGULAR -> over(0x70FFFFFF, 22.dp, 0x55FFFFFF)
      GlassKind.THICK -> over(0xA8FFFFFF, 30.dp, 0x40FFFFFF)
      GlassKind.BLUE -> over(0xCC2F6FEB, 18.dp)
      GlassKind.GREEN -> over(0xD11A7F52, 18.dp)
      GlassKind.AMBER -> over(0x6BFFC864, 20.dp)
      GlassKind.LENS -> over(0xC7FFFFFF, 10.dp)
    }
  } else {
    when (kind) {
      GlassKind.THIN -> over(0x4D282C34, 14.dp)
      GlassKind.REGULAR -> over(0x751E2128, 22.dp)
      GlassKind.THICK -> over(0xA3181A20, 30.dp)
      GlassKind.BLUE -> over(0xB8407CFF, 18.dp)
      GlassKind.GREEN -> over(0xBD249662, 18.dp)
      GlassKind.AMBER -> over(0x4DFFBE50, 20.dp)
      GlassKind.LENS -> over(0x29FFFFFF, 10.dp)
    }
  }
}

/** 没有背景可透时（弹窗、低版本）用的填色：接近玻璃的平均颜色 */
fun glassFallbackColor(kind: GlassKind, dark: Boolean): Color =
    if (!dark) {
      when (kind) {
        GlassKind.THIN -> Color(0xFFEEF1F4)
        GlassKind.REGULAR -> Color(0xFFF4F6F8)
        GlassKind.THICK -> Color(0xFFF8F9FA)
        GlassKind.BLUE -> Color(0xFF2F6FEB)
        GlassKind.GREEN -> Color(0xFF1A7F52)
        GlassKind.AMBER -> Color(0xFFFFF0D2)
        GlassKind.LENS -> Color(0xFFFFFFFF)
      }
    } else {
      when (kind) {
        GlassKind.THIN -> Color(0xFF2A2E36)
        GlassKind.REGULAR -> Color(0xFF23262D)
        GlassKind.THICK -> Color(0xFF1C1E24)
        GlassKind.BLUE -> Color(0xFF3F6FD8)
        GlassKind.GREEN -> Color(0xFF238C5A)
        GlassKind.AMBER -> Color(0xFF4A3A1C)
        GlassKind.LENS -> Color(0xFF3A3E46)
      }
    }

/** 玻璃上文字颜色：着色玻璃用白字，琥珀用深棕，其余跟随主题 */
@Composable
fun glassContentColor(kind: GlassKind, dark: Boolean = isDark()): Color =
    when (kind) {
      GlassKind.BLUE, GlassKind.GREEN -> Color.White
      GlassKind.AMBER -> if (dark) Color(0xFFFFD27A) else Color(0xFF6B4100)
      else -> if (dark) Color(0xFFF2F4F7) else Ink
    }

/**
 * 画一块玻璃：背景模糊 + 颜色层 + 光边 + 投影（小块再加折射和光照，像水滴）。
 * @param dark 强制深色玻璃（扫码页的相机画面上）
 */
@Composable
fun Modifier.glassSurface(kind: GlassKind, shape: GlassShape, dark: Boolean = isDark(), shadow: Boolean = kind != GlassKind.THICK): Modifier {
  val backdrop = LocalGlassBackdrop.current
  // 大面板不折射（看起来扭曲），小块折射 + 光照
  val shading = kind != GlassKind.THICK && kind != GlassKind.THIN
  // 浅色模式下光照会把着色玻璃提得很亮：垫一层较深、较实的颜色，白字对比度 ≥ 4.5:1（阳光下也看得清）
  val underlay =
      when {
        dark -> null
        kind == GlassKind.BLUE -> Color(0xFF1F5FD6).copy(alpha = 0.92f)
        kind == GlassKind.GREEN -> Color(0xFF15724A).copy(alpha = 0.92f)
        else -> null
      }
  return this.glassPanel(
          backdrop = backdrop,
          shape = shape,
          style = GlassDefaults.style(dark),
          material = material(kind, dark),
          stroke = GlassEdgeStrokes.forTheme(dark),
          shadow = if (shadow) GlassShadows.Regular else null,
          shading = shading,
          fallback = Modifier.clip(shape).background(glassFallbackColor(kind, dark)))
      .then(if (underlay != null) Modifier.background(underlay, shape) else Modifier)
}

@Composable
fun Modifier.glassSurface(kind: GlassKind, radius: Dp, dark: Boolean = isDark(), shadow: Boolean = kind != GlassKind.THICK): Modifier {
  val shape = remember(radius) { GlassShape(radius) }
  // 模糊背景按圆角裁掉：不然胶囊四角外会露出一块方形的模糊（手机上也看得到）；
  // 投影画在裁剪之外（先画投影、再裁剪玻璃本身）
  val clipShape = remember(radius) { RoundedCornerShape(radius) }
  val outer = if (shadow) Modifier.shadow(6.dp, clipShape, clip = false, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.16f)) else Modifier
  return this.then(outer).clip(clipShape).glassSurface(kind, shape, dark, shadow = false)
}

/** 按钮颜色对应的着色玻璃：绿色→绿玻璃，其余→蓝玻璃 */
fun glassKindFor(color: Color): GlassKind = if (color == StopGreen || color == Color(0xFF1F8A4C)) GlassKind.GREEN else GlassKind.BLUE

/**
 * 模糊的地图壁纸（首页、我的、设置页）：只是底色，不画路线和站点——看地图请进路径页。
 */
@Composable
fun MapWallpaper(modifier: Modifier = Modifier) {
  val dark = isDark()
  val land = if (dark) Color(0xFF1A1E24) else Color(0xFFE8EDE6)
  val park = if (dark) Color(0xFF1F2B22) else Color(0xFFCFE6C4)
  val water = if (dark) Color(0xFF16273A) else Color(0xFFB9DBF4)
  val road = if (dark) Color(0xFF2E343D) else Color.White
  val block = if (dark) Color(0xFF262B33) else Color(0xFFF7F8F5)
  Box(modifier.fillMaxSize().background(land)) {
    Canvas(Modifier.fillMaxSize().blur(16.dp)) {
      // 按 390 × 844 的样稿坐标画，铺满屏幕
      val sx = size.width / 390f
      val sy = size.height / 844f
      fun x(v: Float) = v * sx
      fun y(v: Float) = v * sy
      val river =
          Path().apply {
            moveTo(x(-10f), y(610f))
            cubicTo(x(80f), y(580f), x(170f), y(640f), x(260f), y(600f))
            cubicTo(x(330f), y(570f), x(400f), y(560f), x(420f), y(590f))
            lineTo(x(420f), y(680f))
            cubicTo(x(330f), y(700f), x(240f), y(660f), x(150f), y(700f))
            cubicTo(x(80f), y(720f), x(20f), y(720f), x(-10f), y(700f))
            close()
          }
      drawPath(river, water)
      drawRoundRect(park, Offset(x(230f), y(120f)), Size(x(140f), y(110f)), CornerRadius(x(18f)))
      drawRoundRect(park, Offset(x(20f), y(420f)), Size(x(110f), y(90f)), CornerRadius(x(16f)))
      listOf(
              floatArrayOf(30f, 40f, 90f, 60f), floatArrayOf(150f, 30f, 60f, 70f), floatArrayOf(30f, 250f, 70f, 120f),
              floatArrayOf(130f, 250f, 80f, 60f), floatArrayOf(250f, 270f, 120f, 80f), floatArrayOf(160f, 400f, 70f, 70f),
              floatArrayOf(260f, 400f, 110f, 90f), floatArrayOf(40f, 760f, 120f, 60f), floatArrayOf(200f, 740f, 150f, 80f))
          .forEach { (bx, by, bw, bh) -> drawRoundRect(block, Offset(x(bx), y(by)), Size(x(bw), y(bh)), CornerRadius(x(6f))) }
      listOf(
              floatArrayOf(-10f, 110f, 420f, 95f), floatArrayOf(-10f, 235f, 420f, 250f), floatArrayOf(-10f, 390f, 420f, 380f),
              floatArrayOf(-10f, 540f, 420f, 555f), floatArrayOf(-10f, 735f, 420f, 720f), floatArrayOf(120f, -10f, 135f, 860f),
              floatArrayOf(225f, -10f, 240f, 860f), floatArrayOf(335f, -10f, 330f, 860f))
          .forEach { (x1, y1, x2, y2) -> drawLine(road, Offset(x(x1), y(y1)), Offset(x(x2), y(y2)), strokeWidth = x(11f), cap = StrokeCap.Butt) }
    }
    // 提亮（浅色）/ 压暗（深色），保证玻璃上的文字清楚
    Box(Modifier.fillMaxSize().background(if (dark) Color.Black.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.14f)))
  }
}
