package com.courier.helper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.LayoutDirection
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

/**
 * 这个平台的玻璃是否用「轻量玻璃」：iOS 是，安卓不是。
 *
 * iOS 上 miuix 的完整玻璃（多遍着色器采样背景）有两个问题：Compose 在 iOS 上的绘制在主线程，每块玻璃多遍着色器，
 * 真机容易掉帧；路径页、扫码页的背景是原生视图（地图、相机），Skia 录不到，采样出来是空的。
 * 轻量玻璃不采样背景：不透明度更高的磨砂底色 + 顶部高光 + 底部暗角 + 亮边 + 软投影，全是普通 Canvas 绘制。
 */
internal expect fun glassLitePlatform(): Boolean

/** 覆盖「是否轻量玻璃」（null = 跟平台）：安卓测试、预览里用来出轻量玻璃的图 */
val LocalGlassLite = compositionLocalOf<Boolean?> { null }

@Composable internal fun glassLiteMode(): Boolean = LocalGlassLite.current ?: glassLitePlatform()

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
  // iOS：轻量玻璃（不用着色器、不采样背景），安卓这里恒为 false，下面的代码一行没动
  if (glassLiteMode()) return this.glassLite(kind, shape, dark, shadow)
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
  if (glassLiteMode()) return this.glassLite(kind, shape, dark, shadow)
  val outer = if (shadow) Modifier.shadow(6.dp, clipShape, clip = false, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.16f)) else Modifier
  return this.then(outer).clip(clipShape).glassSurface(kind, shape, dark, shadow = false)
}

// ---------------------------------------------------------------------------------------------
// 轻量玻璃（iOS）：不采样背景、不用着色器，普通 Canvas 绘制。
// 不透明度比安卓的玻璃高：背景可能是没法模糊的地图 / 相机，也可能是从底栏下面滚过的列表，字必须看得清。
// ---------------------------------------------------------------------------------------------

/** 一种玻璃的轻量画法（所有颜色），纯数据，方便测试 */
@Immutable
data class GlassLiteLook(
    /** 底色（含不透明度） */
    val tint: Color,
    /** 顶部高光：从上往下渐隐到一半高度 */
    val sheen: Color,
    /** 底部暗角：从 55% 高度往下渐深 */
    val shade: Color,
    /** 左上角的小高光（透明 = 不画） */
    val glint: Color,
    /** 亮边：左上、中间、右下三段 */
    val rimStart: Color,
    val rimMid: Color,
    val rimEnd: Color,
    /** 外沿一圈细线，让白玻璃和浅色背景分得开 */
    val hairline: Color,
    val shadow: Color,
    /** 投影浓度倍数（深色背景上要浓一点） */
    val shadowStrength: Float,
)

/** 各种玻璃的轻量画法（每种只算一次，重组时不新建对象） */
fun glassLiteLook(kind: GlassKind, dark: Boolean): GlassLiteLook = LITE_LOOKS[kind.ordinal * 2 + (if (dark) 1 else 0)]

private val LITE_LOOKS: List<GlassLiteLook> by lazy { GlassKind.entries.flatMap { k -> listOf(buildLook(k, false), buildLook(k, true)) } }

private fun buildLook(kind: GlassKind, dark: Boolean): GlassLiteLook {
  val white = Color.White
  val black = Color.Black
  return if (!dark) {
    val tinted = kind == GlassKind.BLUE || kind == GlassKind.GREEN
    val tint =
        when (kind) {
          GlassKind.THIN -> Color(0x99FFFFFF)
          GlassKind.REGULAR -> Color(0xD1FFFFFF)
          GlassKind.THICK -> Color(0xEBFFFFFF)
          // 着色玻璃：白字对比度 ≥ 4.5:1（阳光下也看得清），和安卓的垫底色一致
          GlassKind.BLUE -> Color(0xF51F5FD6)
          GlassKind.GREEN -> Color(0xFA15724A)
          GlassKind.AMBER -> Color(0xF5FFEBC2)
          GlassKind.LENS -> Color(0xE6FFFFFF)
        }
    GlassLiteLook(
        tint = tint,
        sheen = if (tinted) white.copy(alpha = 0.16f) else if (kind == GlassKind.AMBER) white.copy(alpha = 0.5f) else white.copy(alpha = 0.9f),
        shade = if (tinted) black.copy(alpha = 0.12f) else Color(0x1A8FA0BA),
        glint = if (kind == GlassKind.THIN || kind == GlassKind.THICK) Color.Transparent else white.copy(alpha = if (tinted) 0.30f else 0.45f),
        rimStart = white.copy(alpha = if (tinted) 0.70f else 0.95f),
        rimMid = white.copy(alpha = if (tinted) 0.15f else 0.30f),
        rimEnd = white.copy(alpha = if (tinted) 0.45f else 0.80f),
        hairline = if (tinted) black.copy(alpha = 0.18f) else Color(0x1F3C4E66),
        shadow = Color(0xFF1B2A44),
        shadowStrength = 1f)
  } else {
    val tinted = kind == GlassKind.BLUE || kind == GlassKind.GREEN || kind == GlassKind.AMBER
    val tint =
        when (kind) {
          GlassKind.THIN -> Color(0xCC2A2E36)
          GlassKind.REGULAR -> Color(0xD6262A32)
          GlassKind.THICK -> Color(0xEB1C1E24)
          GlassKind.BLUE -> Color(0xFA3463D0)
          GlassKind.GREEN -> Color(0xFA1B7A4C)
          GlassKind.AMBER -> Color(0xEB4A3A1C)
          GlassKind.LENS -> Color(0xD9383D46)
        }
    GlassLiteLook(
        tint = tint,
        sheen = white.copy(alpha = if (tinted) 0.14f else 0.09f),
        shade = black.copy(alpha = 0.22f),
        glint = if (kind == GlassKind.THIN || kind == GlassKind.THICK) Color.Transparent else white.copy(alpha = if (tinted) 0.20f else 0.14f),
        rimStart = white.copy(alpha = 0.42f),
        rimMid = white.copy(alpha = 0.06f),
        rimEnd = white.copy(alpha = 0.20f),
        hairline = black.copy(alpha = 0.45f),
        shadow = black,
        shadowStrength = 1.4f)
  }
}

/** 轻量玻璃：底色 + 高光 + 暗角 + 亮边 + 软投影；投影画在外面，其余按 [shape] 裁掉，里面的内容也按 [shape] 裁 */
private fun Modifier.glassLite(kind: GlassKind, shape: Shape, dark: Boolean, shadow: Boolean): Modifier =
    this.then(GlassLiteElement(glassLiteLook(kind, dark), shape, shadow)).clip(shape)

private class GlassLiteElement(val look: GlassLiteLook, val shape: Shape, val shadow: Boolean) : ModifierNodeElement<GlassLiteNode>() {
  override fun create() = GlassLiteNode(look, shape, shadow)

  override fun update(node: GlassLiteNode) {
    node.set(look, shape, shadow)
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "glassLite"
  }

  override fun equals(other: Any?) = other is GlassLiteElement && look == other.look && shape == other.shape && shadow == other.shadow

  override fun hashCode() = (look.hashCode() * 31 + shape.hashCode()) * 31 + shadow.hashCode()
}

/** 路径、渐变都按尺寸缓存：只在大小、方向、密度变了时重建，逐帧绘制不新建对象 */
private class GlassLiteNode(var look: GlassLiteLook, var shape: Shape, var shadow: Boolean) : Modifier.Node(), DrawModifierNode {
  private var cacheSize = Size.Zero
  private var cacheDir: LayoutDirection? = null
  private var cacheDensity = 0f
  private var body = Path()
  private var rings: Array<Path> = emptyArray()
  private var sheen: Brush? = null
  private var shade: Brush? = null
  private var glint: Brush? = null
  private var rim: Brush? = null
  private var hairStroke = Stroke(1f)
  private var rimStroke = Stroke(1f)
  private var ringStroke = Stroke(1f)

  fun set(look: GlassLiteLook, shape: Shape, shadow: Boolean) {
    if (this.look == look && this.shape == shape && this.shadow == shadow) return
    this.look = look
    this.shape = shape
    this.shadow = shadow
    cacheDir = null // 下次绘制时重建
    invalidateDraw()
  }

  private fun ContentDrawScope.rebuild() {
    val w = size.width
    val h = size.height
    val d = density
    cacheSize = size
    cacheDir = layoutDirection
    cacheDensity = d
    val outline = shape.createOutline(size, layoutDirection, this)
    body = Path().apply { addOutline(outline) }
    // 投影：把轮廓一圈圈往外放大、整体下移 1.5dp，越外越淡；画的时候把玻璃本身挖掉，半透明的玻璃下面不会发灰
    val rr =
        when (outline) {
          is Outline.Rounded -> outline.roundRect
          is Outline.Rectangle -> RoundRect(outline.rect)
          else -> null
        }
    val step = 2f * d
    rings =
        if (!shadow || rr == null) emptyArray()
        else
            Array(RING_ALPHA.size) { i ->
              val r = step * (i + 0.5f)
              fun grow(c: CornerRadius) = if (c.x > 0f && c.y > 0f) CornerRadius(c.x + r, c.y + r) else CornerRadius.Zero
              Path().apply {
                addRoundRect(
                    RoundRect(
                        left = rr.left - r,
                        top = rr.top - r + 1.5f * d,
                        right = rr.right + r,
                        bottom = rr.bottom + r + 1.5f * d,
                        topLeftCornerRadius = grow(rr.topLeftCornerRadius),
                        topRightCornerRadius = grow(rr.topRightCornerRadius),
                        bottomRightCornerRadius = grow(rr.bottomRightCornerRadius),
                        bottomLeftCornerRadius = grow(rr.bottomLeftCornerRadius)))
              }
            }
    ringStroke = Stroke(step)
    val l = look
    sheen = Brush.verticalGradient(colorStops = arrayOf(0f to l.sheen, 0.5f to l.sheen.copy(alpha = 0f)), startY = 0f, endY = h)
    shade = Brush.verticalGradient(colorStops = arrayOf(0.55f to l.shade.copy(alpha = 0f), 1f to l.shade), startY = 0f, endY = h)
    glint =
        if (l.glint.alpha <= 0f) null
        else {
          val r = minOf(w, h * 2.4f) * 0.55f
          Brush.radialGradient(listOf(l.glint, l.glint.copy(alpha = 0f)), center = Offset(w * 0.22f, 0f), radius = maxOf(r, 1f))
        }
    rim = Brush.linearGradient(colorStops = arrayOf(0f to l.rimStart, 0.45f to l.rimMid, 1f to l.rimEnd), start = Offset.Zero, end = Offset(w, h))
    hairStroke = Stroke(1f * d)
    // 亮边只留在里面的一半（外面一半被裁掉），所以画 2 倍宽
    rimStroke = Stroke(2.5f * d)
  }

  override fun ContentDrawScope.draw() {
    if (size.width > 0f && size.height > 0f) {
      if (cacheDir != layoutDirection || cacheSize != size || cacheDensity != density) rebuild()
      val l = look
      if (rings.isNotEmpty()) {
        clipPath(body, ClipOp.Difference) {
          for (i in rings.indices) drawPath(rings[i], l.shadow.copy(alpha = RING_ALPHA[i] * l.shadowStrength), style = ringStroke)
        }
      }
      clipPath(body) {
        drawRect(l.tint)
        sheen?.let { drawRect(it) }
        shade?.let { drawRect(it) }
        glint?.let { drawRect(it) }
        drawPath(body, rim!!, style = rimStroke)
      }
      drawPath(body, l.hairline, style = hairStroke)
    }
    drawContent()
  }

  private companion object {
    /** 投影每一圈的不透明度（由内向外） */
    val RING_ALPHA = floatArrayOf(0.070f, 0.048f, 0.028f, 0.012f)
  }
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
