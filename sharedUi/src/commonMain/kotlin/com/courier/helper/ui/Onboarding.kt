package com.courier.helper.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.courier.helper.PRIVACY_TEXT
import com.courier.helper.data.TravelMode
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.CourierIcon
import com.courier.helper.ui.icons.Ic
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import kotlin.math.absoluteValue

/** 引导的各页（样稿 ㉞–㊴、㊷） */
enum class ObPage {
  WELCOME,
  SCAN,
  ROUTE,
  PRIVACY,
  PERMS,
  MAP,
  SETUP,
}

private val ObBlue = Color(0xFF2F6FEB)
private val ObGreen = Color(0xFF1A7F52)
private val ObNavy = Color(0xFF14315C)

/**
 * 新手引导：第一次打开时显示（代替隐私弹窗）。
 * 隐私必须同意才能继续；已经有高德 Key 时跳过「连上地图」这一页。
 * [review] 从「我的 → 关于」重看：隐私已同意，结束后返回。
 * [onFinish] 参数为 true 时直接打开扫码登记。
 */
@Composable
fun OnboardingScreen(review: Boolean = false, onFinish: (startScan: Boolean) -> Unit, onDecline: () -> Unit) {
  val app = services()
  val scope = rememberCoroutineScope()
  // 开始时就有 Key（安装包里带的、或之前填过）：不需要「连上地图」这一页
  val pages = remember { ObPage.entries.filter { it != ObPage.MAP || app.prefs.amapKey.isBlank() || review } }
  val pager = rememberPagerState { pages.size }
  var agreed by remember { mutableStateOf(app.prefs.privacyAgreed) }
  val privacyIndex = pages.indexOf(ObPage.PRIVACY)
  val page = pages[pager.currentPage]
  fun go(p: Int) = scope.launch { pager.animateScrollToPage(p.coerceIn(0, pages.size - 1)) }
  fun next() = go(pager.currentPage + 1)
  fun finish(scan: Boolean) {
    app.prefs.onboardingDone = true
    onFinish(scan)
  }
  // 跳过：还没同意隐私就跳到隐私页（必须同意），同意后直接进首页
  fun skip() = if (!agreed) go(privacyIndex) else finish(false)
  var showTutorial by remember { mutableStateOf(false) }
  @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
  androidx.compose.ui.backhandler.BackHandler(enabled = showTutorial || pager.currentPage > 0) {
    if (showTutorial) showTutorial = false else go(pager.currentPage - 1)
  }

  val wide = widthClass() != WidthClass.COMPACT
  Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
    HorizontalPager(
        state = pager,
        // 隐私没同意前不能翻过隐私页
        userScrollEnabled = agreed || pager.currentPage < privacyIndex,
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize()) { i ->
          val p = pages[i]
          // 翻页时插画轻微视差
          val offset = (pager.currentPage - i + pager.currentPageOffsetFraction)
          ObPageLayout(
              wide = wide,
              art = { ObArt(p, Modifier.graphicsLayer { translationX = offset * size.width * 0.25f }) },
              index = i,
              count = pages.size,
              artTint = if (p == ObPage.ROUTE || p == ObPage.MAP) mapTint() else artTint()) {
                when (p) {
                  ObPage.WELCOME -> WelcomeBody()
                  ObPage.SCAN -> ScanBody()
                  ObPage.ROUTE -> RouteBody()
                  ObPage.PRIVACY -> PrivacyBody()
                  ObPage.PERMS -> PermsBody()
                  ObPage.MAP -> MapBody(onTutorial = { showTutorial = true })
                  ObPage.SETUP -> SetupBody(agreed)
                }
              }
        }
    // 右上角「跳过」：欢迎、隐私、最后一页不显示
    if (page != ObPage.WELCOME && page != ObPage.PRIVACY && page != ObPage.SETUP && !review) {
      Text(
          "跳过",
          fontSize = 15.sp,
          color = inkSoft(),
          modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp).clip(RoundedCornerShape(16.dp)).clickable { skip() }.padding(horizontal = 12.dp, vertical = 8.dp))
    }
    // 底部按钮（宽屏时放在右栏下面）
    Column(
        Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter)
            .then(if (wide) Modifier.fillMaxWidth(0.55f) else Modifier.fillMaxWidth())
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 20.dp)
            .widthIn(max = 560.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
          val (primary, secondary) =
              when (page) {
                ObPage.WELCOME -> "开始使用" to null
                ObPage.PRIVACY -> (if (agreed) "继续" else "同意并继续") to (if (agreed) null else "不同意，退出")
                ObPage.PERMS -> "下一步" to "以后再说"
                ObPage.MAP -> "下一步" to (if (app.prefs.amapKey.isBlank()) "以后再说（地图和路线暂时用不了）" else null)
                ObPage.SETUP -> (if (review) "完成" else "开始扫码登记") to (if (review) null else "先看看")
                else -> "下一步" to null
              }
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (wide && pager.currentPage > 0) SecondaryButton("上一步", onClick = { go(pager.currentPage - 1) }, modifier = Modifier.width(120.dp), height = 56.dp)
            PrimaryButton(
                primary,
                onClick = {
                  when (page) {
                    ObPage.PRIVACY -> {
                      if (!agreed) {
                        app.prefs.privacyAgreed = true
                        app.onPrivacyAgreed()
                        agreed = true
                      }
                      next()
                    }
                    ObPage.SETUP -> finish(!review)
                    else -> next()
                  }
                },
                modifier = Modifier.weight(1f),
                icon = if (page == ObPage.SETUP && !review) Ic.Scan else null,
                height = 56.dp,
                shape = RoundedCornerShape(28.dp))
          }
          if (secondary != null) {
            Text(
                secondary,
                fontSize = 15.sp,
                color = inkSoft(),
                modifier =
                    Modifier.padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).clickable {
                      when (page) {
                        ObPage.PRIVACY -> onDecline()
                        ObPage.SETUP -> finish(false)
                        else -> next()
                      }
                    }.padding(horizontal = 12.dp, vertical = 8.dp))
          } else Spacer(Modifier.height(10.dp))
        }
    // 申请 Key 教程：盖在引导上面
    AnimatedVisibility(showTutorial, enter = fadeIn(), exit = fadeOut()) {
      KeyTutorialOverlay(onClose = { showTutorial = false })
    }
  }
}

@Composable private fun artTint(): Color = if (isDark()) Color(0xFF1B2433) else Color(0xFFEEF4FF)

@Composable private fun mapTint(): Color = if (isDark()) Color(0xFF1D2330) else Color(0xFFECEEE8)

/** 一页：手机上插画在上、文字在下；折叠屏 / 平板上插画在左、文字在右（样稿 ㊵） */
@Composable
private fun ObPageLayout(wide: Boolean, art: @Composable BoxScope.() -> Unit, index: Int, count: Int, artTint: Color, body: @Composable () -> Unit) {
  if (wide) {
    Row(Modifier.fillMaxSize().statusBarsPadding().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.weight(0.45f).fillMaxHeight(0.8f).clip(RoundedCornerShape(32.dp)).background(artTint), contentAlignment = Alignment.Center, content = art)
      Column(Modifier.weight(0.55f).fillMaxHeight().padding(start = 32.dp, top = 48.dp, bottom = 110.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
        Dots(index, count)
        body()
      }
    }
    return
  }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val artH = (maxHeight * 0.42f).coerceIn(240.dp, 380.dp)
    Column(Modifier.fillMaxSize()) {
      Box(
          Modifier.fillMaxWidth().height(artH).clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp)).background(artTint).statusBarsPadding(),
          contentAlignment = Alignment.Center,
          content = art)
      Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 140.dp)) {
        Dots(index, count)
        body()
      }
    }
  }
}

@Composable
private fun Dots(index: Int, count: Int) {
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { contentDescription = "第 ${index + 1} 页，共 $count 页" }) {
    repeat(count) { i ->
      val w by animateDpAsState(if (i == index) 22.dp else 7.dp, Motion.standard(), label = "dot")
      Box(Modifier.size(w, 7.dp).clip(CircleShape).background(if (i == index) brand() else MiuixTheme.colorScheme.dividerLine))
    }
  }
}

@Composable
private fun Heading(title: String, sub: String) {
  Text(title, fontSize = 27.sp, fontWeight = FontWeight.Bold, lineHeight = 36.sp, modifier = Modifier.padding(top = 16.dp))
  Text(sub, fontSize = 16.sp, lineHeight = 25.sp, color = inkSoft(), modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
}

@Composable
private fun Bullet(icon: CourierIcon, color: Color, text: String) {
  Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(color.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
      CIcon(icon, null, size = 19.dp, tint = color)
    }
    Text(text, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(start = 12.dp))
  }
}

// ---------------- 各页文字 ----------------

@Composable
private fun WelcomeBody() {
  Heading("派件，从扫一下开始", "扫码登记、自动定位、排好路线，一个人也能送得又快又准。")
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    listOf(Triple(Ic.Scan, ObBlue, "扫码登记"), Triple(Ic.Route, ObGreen, "排好路线"), Triple(Ic.Delivered, ObGreen, "滑动送达")).forEachIndexed { i, (ic, c, t) ->
      if (i > 0) Text("→", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
      Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(softFill()).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CIcon(ic, null, size = 22.dp, tint = c)
        Text(t, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
      }
    }
  }
}

@Composable
private fun ScanBody() {
  Heading("扫一下，收件信息就填好了", "连续扫码时每扫一件「嘀」一声，不用一件件点保存。")
  Bullet(Ic.Scan, ObBlue, "条码和面单文字一起认，扫一下就填好")
  Bullet(Ic.Exception, toneInk(Tone.WARN), "没认清的地方会提醒你核对，不会悄悄填错")
  Bullet(Ic.Pin, ObGreen, "常送的地址自动纠正错字")
}

@Composable
private fun RouteBody() {
  Heading("自动排好派送顺序", "同一地址的几件合成一站，一次送完。")
  Bullet(Ic.Route, ObBlue, "按距离自动排好派送顺序，送完一站跳下一站")
  Bullet(Ic.Navigate, ObBlue, "一键打开高德导航")
  Bullet(Ic.Camera, ObGreen, "到了滑动送达，选签收方式，拍照留证")
}

@Composable
private fun PrivacyBody() {
  var showFull by remember { mutableStateOf(false) }
  Heading("数据只存在这台手机上", "收件人信息要妥善保管，不得用于派件以外的用途。")
  listOf(
          Triple(Ic.Key, ObNavy, "收件人姓名、电话、地址和面单照片只保存在这台手机上"),
          Triple(Ic.Route, ObGreen, "地址和位置会发给高德地图，用来定位和排路线"),
          Triple(Ic.CloudOcr, ObBlue, "面单默认在手机上识别；只有你自己开了云端识别才会上传"),
          Triple(Ic.Trash, toneInk(Tone.DANGER), "派送日期过后自动删除（默认 7 天，可修改）"))
      .forEach { (ic, c, t) ->
        Row(Modifier.padding(vertical = 5.dp)) {
          CIcon(ic, null, size = 18.dp, tint = c, modifier = Modifier.padding(top = 2.dp))
          Text(t, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(start = 10.dp))
        }
      }
  Text("查看完整隐私说明 ›", fontSize = 14.sp, color = brand(), modifier = Modifier.padding(top = 6.dp).clickable { showFull = true }.padding(vertical = 6.dp))
  WindowDialog(show = showFull, title = "隐私说明", onDismissRequest = { showFull = false }) {
    Column {
      Text(PRIVACY_TEXT, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.height(360.dp).verticalScroll(rememberScrollState()))
      TextButton(text = "知道了", onClick = { showFull = false }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
    }
  }
}

@Composable
private fun PermsBody() {
  val views = platformViews()
  // 回到前台时各平台会重新读取（从系统设置改完回来也对）
  val camera = views.rememberPermission(Permission.CAMERA)
  val location = views.rememberPermission(Permission.LOCATION)
  Heading("需要两个权限", "只在用到时才会打开相机和定位。不允许也能用，只是要手动输入、手动选点。")
  PermCard(Ic.Camera, ObBlue, "相机", "扫条码、拍面单、送达拍照留证", camera.granted) { camera.request() }
  PermCard(Ic.Pin, ObGreen, "位置", "排路线、算距离、到了附近提醒你", location.granted) { location.request() }
}

@Composable
private fun PermCard(icon: CourierIcon, color: Color, title: String, desc: String, ok: Boolean, onAsk: () -> Unit) {
  Row(
      Modifier.padding(bottom = 10.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(softFill()).outdoorOutline(RoundedCornerShape(18.dp)).padding(14.dp),
      verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(color), contentAlignment = Alignment.Center) { CIcon(icon, null, size = 22.dp, tint = Color.White) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
          Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
          Text(desc, fontSize = 13.sp, color = inkSoft())
        }
        if (ok) ToneChip("已允许", Tone.OK, icon = Ic.Check, big = true)
        else
            Text(
                "允许",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(brand()).clickable(onClick = onAsk).padding(horizontal = 16.dp, vertical = 8.dp).semantics { contentDescription = "允许$title" })
      }
}

@Composable
private fun MapBody(onTutorial: () -> Unit) {
  val app = services()
  var mode by rememberSaveable { mutableStateOf(if (app.prefs.amapKey.isNotBlank()) 1 else 0) }
  var status by remember { mutableStateOf<KeyStatus>(KeyStatus.Unchecked) }
  Heading("连上高德地图", "地图、定位核对、路线都要用高德的 Key。一个网点申请一次，大家共用同一个。")
  if (mode == 0) {
    MapOption(Ic.Paste, ObBlue, "我有 Key", "管理员或同事发给你的，粘贴进来", primary = true) { mode = 1 }
    MapOption(Ic.Scan, ObNavy, "扫同事的二维码", "同事的「我的 → 地图与定位」里能出示") { mode = 1 }
    MapOption(Ic.Info, ObGreen, "我自己申请", "照教程走，约 5 分钟，免费", onClick = onTutorial)
  } else {
    if (status != KeyStatus.Unchecked) KeyStatusCard(status, hasKey = true, onRecheck = {}, modifier = Modifier.padding(bottom = 10.dp))
    KeyEditor(status, onStatus = { status = it })
    Text("还没有 Key？看看怎么申请 ›", fontSize = 14.sp, color = brand(), modifier = Modifier.padding(top = 8.dp).clickable(onClick = onTutorial).padding(vertical = 6.dp))
  }
}

@Composable
private fun MapOption(icon: CourierIcon, color: Color, title: String, desc: String, primary: Boolean = false, onClick: () -> Unit) {
  val shape = RoundedCornerShape(18.dp)
  Row(
      Modifier.padding(bottom = 10.dp)
          .fillMaxWidth()
          .clip(shape)
          .background(if (primary) tone(Tone.INFO).bg.takeUnless { outdoor() } ?: MiuixTheme.colorScheme.surface else softFill())
          .then(if (primary) Modifier.border(2.dp, brand(), shape) else Modifier.outdoorOutline(shape))
          .clickable(onClick = onClick)
          .padding(14.dp),
      verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(color), contentAlignment = Alignment.Center) { CIcon(icon, null, size = 21.dp, tint = Color.White) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
          Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
          Text(desc, fontSize = 13.sp, color = inkSoft())
        }
        CIcon(Ic.Chevron, null, size = 18.dp, tint = inkSoft())
      }
}

@Composable
private fun SetupBody(agreed: Boolean) {
  val app = services()
  val cameraPerm = platformViews().rememberPermission(Permission.CAMERA)
  var name by remember { mutableStateOf(app.prefs.courierName) }
  var city by remember { mutableStateOf(app.prefs.city) }
  var mode by remember { mutableStateOf(app.prefs.travelMode) }
  Heading("最后设置一下", "都能在「我的」里随时改。")
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 12.dp)) {
    if (agreed) ToneChip("隐私已同意", Tone.OK, icon = Ic.Check)
    val cam = cameraPerm.granted
    ToneChip(if (cam) "相机已允许" else "相机稍后", if (cam) Tone.OK else Tone.INFO, icon = if (cam) Ic.Check else Ic.Camera)
    val key = app.prefs.amapKey.isNotBlank()
    ToneChip(if (key) "地图已连上" else "地图稍后", if (key) Tone.OK else Tone.INFO, icon = if (key) Ic.Check else Ic.Pin)
  }
  LabeledField(name, { name = it; app.prefs.courierName = it }, label = "你的称呼", optional = true, hint = "如：小王", modifier = Modifier.fillMaxWidth())
  LabeledField(city, { city = it; app.prefs.city = it }, label = "派送城市", hint = "如：广州（提高地址定位准确度）", modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
  Text("平时怎么送（影响路线和预计时间）", fontSize = 13.sp, color = inkSoft(), modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
  Segmented(
      listOf(Triple(TravelMode.WALK, Ic.Walk, "步行"), Triple(TravelMode.RIDE, Ic.Scooter, "电动车"), Triple(TravelMode.DRIVE, Ic.Car, "汽车")),
      mode,
      onSelect = {
        mode = it
        app.prefs.travelMode = it
      },
      modifier = Modifier.fillMaxWidth())
}

/** 引导里打开的申请教程 */
@Composable
private fun KeyTutorialOverlay(onClose: () -> Unit) {
  val app = services()
  val pf = platform()
  val cb = androidx.compose.ui.platform.LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  var status by remember { mutableStateOf<KeyStatus>(KeyStatus.Unchecked) }
  Column(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface).statusBarsPadding()) {
    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      BackButton(onClose)
      Text("申请高德 Key", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp).widthIn(max = 640.dp).align(Alignment.CenterHorizontally)) {
      KeyTutorial(
          onPaste = {
            val k = clipboardKey(cb)
            if (k == null) pf.toast("剪贴板里没有 Key，先在高德控制台复制")
            else {
              status = KeyStatus.Checking
              scope.launch {
                status = saveAndCheckKey(app, k)
                if (status == KeyStatus.Ok) {
                  pf.toast("高德 Key 可以用了")
                  onClose()
                }
              }
            }
          },
          status = status,
          onRecheck = {
            status = KeyStatus.Checking
            scope.launch { status = saveAndCheckKey(app, app.prefs.amapKey) }
          })
    }
  }
}

// ---------------- 插画 ----------------

@Composable
private fun ObArt(page: ObPage, modifier: Modifier) {
  Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    when (page) {
      ObPage.WELCOME -> WelcomeArt()
      ObPage.SCAN -> ScanArt()
      ObPage.ROUTE -> RouteArt()
      ObPage.PRIVACY -> BadgeArt(Ic.Key, ObBlue, listOf("只存本机", "7 天后自动删除"))
      ObPage.PERMS -> PermsArt()
      ObPage.MAP -> BadgeArt(Ic.Key, ObGreen, listOf("地图 · 定位核对 · 排路线"))
      ObPage.SETUP -> BadgeArt(Ic.User, ObBlue, listOf("快好了"))
    }
  }
}

@Composable
private fun FloatChip(text: String, icon: CourierIcon?, color: Color, modifier: Modifier = Modifier) {
  Row(
      modifier.clip(RoundedCornerShape(17.dp)).background(MiuixTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) CIcon(icon, null, size = 16.dp, tint = color, strokeWidth = 2.4f)
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.padding(start = if (icon != null) 6.dp else 0.dp))
      }
}

@Composable
private fun WelcomeArt() {
  Box(Modifier.size(320.dp, 300.dp)) {
    // 手机
    Column(
        Modifier.align(Alignment.Center).rotate(-4f).size(160.dp, 270.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xFF16181D)).padding(6.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("明天 · 6 件", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16181D))
          Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color(0xFFE3E6EB))) { Box(Modifier.fillMaxWidth(0.3f).height(5.dp).background(Color(0xFF22A06B))) }
          listOf("天河北路561号", "东风西路197号", "人民中路555号", "大德路111号").forEachIndexed { i, a ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(if (i == 0) Color(0xFFEEF4FF) else Color(0xFFF4F5F7)).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                  Box(Modifier.size(16.dp).clip(CircleShape).background(if (i == 0) ObNavy else ObGreen), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", fontSize = 9.sp, color = Color.White, fontWeight = FontWeight.Bold)
                  }
                  Text(a, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16181D), modifier = Modifier.padding(start = 5.dp))
                }
          }
        }
    Box(Modifier.align(Alignment.TopEnd).padding(top = 30.dp, end = 10.dp).rotate(8f).size(60.dp).clip(RoundedCornerShape(18.dp)).background(ObGreen), contentAlignment = Alignment.Center) {
      CIcon(Ic.Navigate, null, size = 28.dp, tint = Color.White)
    }
    FloatChip("已登记 · 核对通过", Ic.Check, ObGreen, Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 30.dp))
  }
}

@Composable
private fun ScanArt() {
  Box(Modifier.size(320.dp, 300.dp)) {
    Column(
        Modifier.align(Alignment.Center).size(220.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFFBF7EE)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
          Canvas(Modifier.fillMaxWidth().height(34.dp)) {
            var x = 0f
            var k = 0
            while (x < size.width) {
              val w = ((k % 3) + 1) * 2f
              drawRect(Color(0xFF16181D), Offset(x, 0f), androidx.compose.ui.geometry.Size(w, size.height))
              x += w + 3f
              k++
            }
          }
          listOf(0.58f to Color(0xFFE08A3C), 0.78f to ObBlue, 0.9f to ObGreen, 0.66f to ObGreen).forEach { (w, c) ->
            Box(Modifier.fillMaxWidth(w).height(15.dp).clip(RoundedCornerShape(3.dp)).background(c.copy(alpha = 0.18f)).border(2.dp, c, RoundedCornerShape(3.dp)))
          }
        }
    Box(Modifier.align(Alignment.Center).size(250.dp).border(3.dp, Color(0xFF3DDC84), RoundedCornerShape(22.dp)))
    FloatChip("收件人 陈小梅", null, ObBlue, Modifier.align(Alignment.TopEnd).padding(top = 70.dp))
    FloatChip("电话 138****0125", null, ObBlue, Modifier.align(Alignment.CenterStart).padding(top = 40.dp))
    FloatChip("地址 东风西路197号", null, ObGreen, Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
  }
}

@Composable
private fun RouteArt() {
  val pinColors = listOf(ObNavy, ObGreen, ObGreen, ObGreen)
  val dark = isDark()
  Box(Modifier.size(320.dp, 280.dp)) {
    Canvas(Modifier.fillMaxSize()) {
      val road = if (dark) Color(0xFF3A4252) else Color.White
      for (y in listOf(0.25f, 0.55f, 0.85f)) drawLine(road, Offset(0f, size.height * y), Offset(size.width, size.height * y - 10f), 22f)
      for (x in listOf(0.25f, 0.55f, 0.8f)) drawLine(road, Offset(size.width * x, 0f), Offset(size.width * x + 10f, size.height), 18f)
      val pts = listOf(Offset(0.08f, 0.9f), Offset(0.2f, 0.72f), Offset(0.42f, 0.45f), Offset(0.66f, 0.6f), Offset(0.86f, 0.22f)).map { Offset(it.x * size.width, it.y * size.height) }
      val path = Path().apply {
        moveTo(pts[0].x, pts[0].y)
        pts.drop(1).forEach { lineTo(it.x, it.y) }
      }
      drawPath(path, Color.White, style = Stroke(22f, cap = StrokeCap.Round, join = StrokeJoin.Round))
      drawPath(path, Color(0xFF22A06B), style = Stroke(12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
      drawCircle(Color(0x332F6FEB), 22f, pts[0])
      drawCircle(Color.White, 13f, pts[0])
      drawCircle(ObBlue, 9f, pts[0])
    }
    listOf(0.2f to 0.72f, 0.42f to 0.45f, 0.66f to 0.6f, 0.86f to 0.22f).forEachIndexed { i, (x, y) ->
      Box(Modifier.offset(x = 320.dp * x - 15.dp, y = 280.dp * y - 36.dp).size(30.dp).clip(RoundedCornerShape(15.dp)).background(pinColors[i]), contentAlignment = Alignment.Center) {
        Text("${i + 1}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
      }
    }
  }
}


@Composable
private fun BadgeArt(icon: CourierIcon, color: Color, chips: List<String>) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(200.dp).clip(CircleShape).background(color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
      Box(Modifier.size(130.dp).clip(RoundedCornerShape(40.dp)).background(color), contentAlignment = Alignment.Center) { CIcon(icon, null, size = 66.dp, tint = Color.White, strokeWidth = 1.8f) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 14.dp)) {
      chips.forEach { FloatChip(it, null, if (isDark()) Color.White else ObNavy) }
    }
  }
}

@Composable
private fun PermsArt() {
  Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
    listOf(Triple(Ic.Camera, ObBlue, "相机"), Triple(Ic.Pin, ObGreen, "位置")).forEachIndexed { i, (ic, c, t) ->
      Column(
          Modifier.padding(top = if (i == 1) 40.dp else 0.dp).rotate(if (i == 0) -6f else 6f).size(120.dp, 150.dp).clip(RoundedCornerShape(30.dp)).background(MiuixTheme.colorScheme.surface),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(c), contentAlignment = Alignment.Center) { CIcon(ic, null, size = 32.dp, tint = Color.White) }
            Text(t, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
          }
    }
  }
}

