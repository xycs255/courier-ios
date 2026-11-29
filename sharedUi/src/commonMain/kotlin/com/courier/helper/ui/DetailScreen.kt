package com.courier.helper.ui

import com.courier.helper.data.inTransaction

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.courier.helper.ResultKeys
import com.courier.helper.Routes
import com.courier.helper.amap.RouteLeg
import com.courier.helper.data.CheckStatus
import com.courier.helper.data.EXCEPTION_REASONS
import com.courier.helper.data.Parcel
import com.courier.helper.data.TravelMode
import com.courier.helper.logic.AddressParser
import com.courier.helper.logic.Carrier
import com.courier.helper.logic.Dates
import com.courier.helper.logic.GeoPoint
import com.courier.helper.logic.HomeModel
import com.courier.helper.logic.LiveRoute
import kotlinx.coroutines.flow.catch
import androidx.lifecycle.repeatOnLifecycle
import com.courier.helper.logic.Level
import com.courier.helper.logic.RoutePlanner
import com.courier.helper.logic.Stops
import com.courier.helper.logic.Verifier
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.Ic
import com.courier.helper.ui.icons.SwapIcon
import com.courier.helper.ui.theme.Amber
import com.courier.helper.ui.theme.Green
import com.courier.helper.ui.theme.Red
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.courier.helper.util.hardTimeout
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.window.WindowDialog

private val RouteColor = Color(0xFF8A3A12)

/** 时间：默认「MM-dd HH:mm」，[timeOnly] 时只要「HH:mm」 */
private fun fmtTime(ms: Long?, timeOnly: Boolean = false) = ms?.let { if (timeOnly) com.courier.helper.logic.Dates.hm(it) else monthDayTime(it) } ?: "—"

/** 大屏两栏时详情嵌在首页右栏：换件、关闭都交给首页，而不是跳页 / 返回 */
class DetailPane(val onOpen: (Long) -> Unit, val onClose: () -> Unit)

/**
 * 订单详情：上方地图显示从当前位置到送货地的路线和距离，下方面板显示预计送达时间、
 * 起点 / 送货地址、收件人电话、二次核对结果、运单信息、面单照片；底部滑动送达。
 */
@Composable
fun DetailScreen(nav: NavController, entry: NavBackStackEntry, id: Long, pane: DetailPane? = null) {
  val safe = rememberSafeNav(nav)
  val app = services()
  val pf = platform()
  val cb = androidx.compose.ui.platform.LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  val dao = app.db.parcels()
  val parcel by remember(id) { dao.observe(id) }.collectAsState(initial = null)
  val sameDay by remember(parcel?.deliveryDate) { dao.observeByDate(parcel?.deliveryDate ?: "") }.collectAsState(initial = emptyList())

  // ---------- 实时定位 ----------
  var me by remember { mutableStateOf<GeoPoint?>(null) }
  var leg by remember { mutableStateOf<RouteLeg?>(null) }
  /** 当前道路路线是从哪里、什么时候、按哪种出行方式规划的 */
  var routeFrom by remember { mutableStateOf<GeoPoint?>(null) }
  var routeAt by remember { mutableStateOf(0L) }
  var routeMode by remember { mutableStateOf<TravelMode?>(null) }
  var routing by remember { mutableStateOf(false) }
  /** 已拿到定位权限、正在持续定位 */
  var tracking by remember { mutableStateOf(false) }
  var trackFailed by remember { mutableStateOf(false) }
  var mode by remember { mutableStateOf(app.prefs.travelMode) }
  var showModes by remember { mutableStateOf(false) }
  var map by remember { mutableStateOf<MapController?>(null) }
  var showPhoto by remember { mutableStateOf<String?>(null) }
  var confirmDelete by remember { mutableStateOf(false) }
  var showMore by remember { mutableStateOf(false) }
  var showReasons by remember { mutableStateOf(false) }
  var showReschedule by remember { mutableStateOf(false) }
  var nextPrompt by remember { mutableStateOf<Parcel?>(null) }
  /** 刚才那一步（送达 / 异常 / 改约）的撤销：下一站提示里用，返回提示文字 */
  var nextUndo by remember { mutableStateOf<(suspend () -> String)?>(null) }
  var showOtherReason by remember { mutableStateOf(false) }
  var showOcr by remember { mutableStateOf(false) }
  /** 运单 · 面单照片 · 后台核对：平时收起，第一屏只放送货要用的（样稿 ㉑）；已送达的件默认展开看送达照片 */
  // 平板横屏（侧栏够高）默认展开
  val tallSide = sideSheet()
  var showInfo by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(tallSide) }
  // 「放门卫 / 快递柜」拍照后算送达：送达完成后提示下一站
  var afterProof by remember { mutableStateOf(false) }
  /** 重新定位的次数：每次「点此重试」都让持续定位从头开始 */
  var trackGen by remember { mutableStateOf(0) }
  /** 最近一次路线请求失败的时间：失败后 15 秒内不再重试 */
  var routeFailAt by remember { mutableStateOf(0L) }

  val p = parcel
  val dest = p?.takeIf { it.located }?.let { GeoPoint(it.lat!!, it.lng!!) }

  val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
  val startTracking =
      rememberPermissionRunner(Permission.LOCATION, deniedMsg = "未授予定位权限，无法显示你的位置和路线") {
        trackFailed = false
        tracking = true
        trackGen++
      }
  // 进入页面请求一次定位权限；之后不再反复弹
  var asked by remember { mutableStateOf(false) }
  LaunchedEffect(dest) {
    if (dest != null && !asked) {
      asked = true
      startTracking()
    }
  }
  // 持续定位：页面在前台时约每 3 秒更新；切到后台（如打开高德导航）自动暂停，回来继续
  LaunchedEffect(tracking, trackGen) {
    if (!tracking) return@LaunchedEffect
    lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
      app.geo.locationFixes()
          .catch { trackFailed = true }
          .collect { fix ->
            if (LiveRoute.accept(fix, me != null)) {
              me = fix.point
              trackFailed = false
            }
          }
    }
  }
  // 20 秒还没有第一个位置：提示重试
  LaunchedEffect(tracking, trackGen, me == null) {
    if (tracking && me == null) {
      kotlinx.coroutines.delay(20_000)
      if (me == null) trackFailed = true
    }
  }
  val loadingRoute = tracking && me == null && !trackFailed

  // 道路路线：第一次定位、走出 100 米（且距上次 15 秒以上）或换出行方式时才重新规划
  LaunchedEffect(me, dest, mode) {
    val m = me ?: return@LaunchedEffect
    val d = dest ?: return@LaunchedEffect
    if (routing || parcel?.delivered == true) return@LaunchedEffect
    val now = com.courier.helper.data.nowMillis()
    if (now - routeFailAt < LiveRoute.REROUTE_INTERVAL_MS) return@LaunchedEffect
    if (!LiveRoute.shouldReroute(m, routeFrom, routeAt, now, routeMode != null && routeMode != mode)) return@LaunchedEffect
    routing = true
    // 不随下一次定位取消：放到页面的协程里跑完
    scope.launch {
      try {
        val r = runCatching { hardTimeout(15_000) { app.geo.route(m, d, mode) } }.getOrNull()
        if (r != null) {
          leg = r
          routeFrom = m
          routeAt = now
          routeMode = mode
        } else {
          // 请求失败（信号差）：保留原来的路线，过一会儿再试
          routeFailAt = now
        }
      } finally {
        routing = false
      }
    }
  }

  /** 「重新定位」按钮：没在定位就开始定位；已在定位就把地图移到当前位置并重新规划路线 */
  fun locateThenRoute() {
    if (!tracking || trackFailed) startTracking()
    routeAt = 0L
    routeFrom = null
  }

  // 拍照：签收（tag = "sign"）或补拍送达照片。用途随相机页一起传递、随结果带回，取消拍照不会留下标记
  var proofTag by remember { mutableStateOf("") }
  // 签收页选的签收方式，拍照回来后用（页面在返回栈里，进程被回收也能恢复）
  var showSign by remember { mutableStateOf(false) }
  var signType by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
  var signNote by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
  val takeProofRunner =
      rememberPermissionRunner(Permission.CAMERA, deniedMsg = "需要相机权限才能拍照签收") {
        safe.navigate(Routes.scan(ScanMode.PROOF, tag = proofTag))
      }
  fun takeProof(tag: String = "") {
    proofTag = tag
    takeProofRunner()
  }
  LaunchedEffect(entry) {
    entry.savedStateHandle.getStateFlow<String?>(ResultKeys.SCAN, null).collect { raw ->
      val b = com.courier.helper.recognize.ScanResult.parse(raw)
      val path = b?.photo ?: return@collect
      entry.savedStateHandle[ResultKeys.SCAN] = null
      val cur = dao.get(id) ?: return@collect
      if (b.tag == "sign" && signType.isNotBlank()) {
        // 签收这一站：本件 + 同地址还没送的件（按拍照完成时的数据）
        val ids = listOf(cur.id) + sameStop(cur, dao.byDate(cur.deliveryDate)).filter { it.pending }.map { it.id }
        signParcels(app.db, ids, signType, signNote, path)
        signType = ""
        signNote = ""
        afterProof = true
      } else {
        cur.proofPath?.let { runCatching { okio.FileSystem.SYSTEM.delete(with(okio.Path) { it.toPath() }, mustExist = false) } }
        dao.setProof(id, path)
        pf.toast("已保存送达照片")
      }
    }
  }

  // 地图选点校正后回写
  LaunchedEffect(entry) {
    entry.savedStateHandle.getStateFlow<DoubleArray?>(ResultKeys.PICKED, null).collect { r ->
      val cur = dao.get(id)
      if (r != null && cur != null) {
        dao.update(cur.copy(lat = r[0], lng = r[1], geoReliable = true, seq = null))
        entry.savedStateHandle[ResultKeys.PICKED] = null
        pf.toast("位置已校正，正在重新核对")
        app.core.recheckLater(id)
      }
    }
  }

  // 剩余距离、用时：按当前位置实时估算（道路路线按比例缩放，没有路线时直线 × 1.3）
  val remaining = me?.let { m -> dest?.let { d -> LiveRoute.remaining(m, d, leg?.distance, leg?.duration, routeFrom, mode) } }
  val distance = remaining?.first
  val minutes = remaining?.second
  val nearby = me != null && dest != null && LiveRoute.arrived(me!!, dest)
  // 刚走到附近：轻震一下
  val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
  LaunchedEffect(nearby) { if (nearby && parcel?.delivered == false) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm) }

  // ---------- 地图绘制 ----------
  // 送货地和道路路线只在路线变化时重画；「我的位置」随定位移动，不重画其他、不挪镜头
  val fallbackPad = sheetBottomPaddingPx(0.62f)
  // 面板按内容收高：视野按面板实际的顶边让出底部（拖动时只记下，不触发重组）
  val sheetTopPx = remember { floatArrayOf(-1f) }
  val density = androidx.compose.ui.platform.LocalDensity.current
  val screenPx = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height
  val sideMode = sideSheet()
  val leftPad = mapLeftPaddingPx(140)
  val ov = remember(map) { DetailOverlays() }
  fun fit() {
    val m = map ?: return
    val pts = listOfNotNull(me, dest) + leg?.points.orEmpty()
    if (pts.isEmpty()) return
    // 只有一个点：直接显示它周围；多个点：平滑移过去
    val bottomPad =
        if (sideMode || sheetTopPx[0] <= 0f) fallbackPad
        else (screenPx - sheetTopPx[0] + with(density) { 24.dp.toPx() }).toInt().coerceAtLeast(with(density) { 120.dp.roundToPx() })
    m.fit(pts.take(if (pts.size == 1) 1 else pts.size), left = leftPad, top = 300, right = 140, bottom = bottomPad, animate = pts.size > 1)
  }
  val darkMap = isDark()
  /** 夜间地图上原来的深棕色看不清，换亮橙 */
  val routeColor = if (darkMap) Color(0xFFFF9452) else RouteColor
  LaunchedEffect(map, dest, leg, parcel?.delivered, darkMap) {
    val m = map ?: return@LaunchedEffect
    ov.route.forEach {
      when (it) {
        is MapMarker -> it.remove()
        is MapLine -> it.remove()
      }
    }
    ov.route.clear()
    if (dest != null) {
      m.addMarker(dest, MarkerIcon.Pin("送", Green, done = parcel?.delivered == true, outline = darkMap), anchorX = 0.5f, anchorY = 1f, z = 3f)?.let(ov.route::add)
    }
    leg?.points?.takeIf { it.size > 1 }?.let { road ->
      if (darkMap) {
        m.addLine(road, MapInk.CasingDark, MapInk.px(m.density, 10f), z = 1f)?.let(ov.route::add)
        m.addLine(road, routeColor, MapInk.px(m.density, 6f), z = 1.1f)?.let(ov.route::add)
      } else {
        m.addLine(road, RouteColor, 16f, z = 1f)?.let(ov.route::add)
      }
    }
  }
  LaunchedEffect(map, me, dest, leg, distance?.let { (it / 10).toInt() }, darkMap) {
    val m = map ?: return@LaunchedEffect
    val pos = me ?: return@LaunchedEffect
    ov.me?.setPosition(pos) ?: run { ov.me = m.addMarker(pos, MarkerIcon.Me, anchorX = 0.5f, anchorY = 0.5f, z = 4f) }
    // 还没有道路路线：画一条从当前位置到送货地的虚线，跟着位置更新
    if (leg == null && dest != null) {
      val pts = listOf(pos, dest)
      // 切换深浅色后换一条对应颜色的虚线
      ov.line?.takeIf { it.color != routeColor }?.let {
        it.remove()
        ov.line = null
      }
      ov.line?.setPoints(pts) ?: run { ov.line = m.addLine(pts, routeColor, if (darkMap) MapInk.px(m.density, 5f) else 12f, z = 1f, dotted = true) }
    } else {
      ov.line?.remove()
      ov.line = null
    }
    // 距离气泡：文字变了才换图
    distance?.let { d ->
      val (v, u) = if (d >= 1000) com.courier.helper.logic.fixed(d / 1000, 1) to "公里" else "${d.toInt()}" to "米"
      val text = "$v$u"
      if (ov.bubble == null || ov.bubbleText != text) {
        ov.bubble?.remove()
        ov.bubble = m.addMarker(pos, MarkerIcon.Bubble(v, u, "送货地", Red), anchorX = 0.5f, anchorY = 1.25f, z = 5f)
        ov.bubbleText = text
      } else ov.bubble?.setPosition(pos)
    }
  }
  // 镜头只在「信息变多」时自动调整一次（先只有送货地 → 有了我的位置 → 有了道路路线），之后不再跟着跳
  LaunchedEffect(map, dest != null, me != null, leg != null) {
    if (map == null) return@LaunchedEffect
    val stage = (if (dest != null) 1 else 0) + (if (me != null) 1 else 0) + (if (leg != null) 1 else 0)
    if (stage > ov.fitStage) {
      ov.fitStage = stage
      fit()
    }
  }

  if (p == null) {
    Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background))
    return
  }

  // 同地址（或 30 米内）的其他快件
  val others = sameStop(p, sameDay)
  val issues = Verifier.decode(p.checkNotes)
  // 同地址还没送的件：一起送达
  val togetherIds = listOf(p.id) + others.filter { it.pending }.map { it.id }

  /**
   * 这一站处理完：提示下一站。[handled] 是这次处理掉的件（送达时是整站，异常 / 改约时只有本件），
   * 同地址还没处理的件会作为下一站提示出来，不会被跳过。
   */
  suspend fun promptNext(doneMsg: String, handled: List<Long> = listOf(p.id), undo: suspend () -> String) {
    val next = dao.pendingByDate(p.deliveryDate).firstOrNull { it.id !in handled }
    if (next != null) {
      nextUndo = undo
      nextPrompt = next
    } else pf.toast("$doneMsg，${Dates.label(p.deliveryDate)}的件全部处理完了")
  }

  /** 撤销送达：同一次签收的件一起 */
  suspend fun undoDeliver(): String = undoStop(app, p).let { n -> if (n > 1) "已撤销送达 $n 件" else "已撤销送达" }

  /** 标记异常；撤销时恢复原来的异常状态 */
  fun markException(reason: String) {
    val before = p
    scope.launch {
      dao.setException(p.id, reason, com.courier.helper.data.nowMillis())
      promptNext("已标记异常：$reason") {
        dao.setException(before.id, before.exception, before.exceptionAt)
        "已撤销异常"
      }
    }
  }

  // 需要处理的问题（异常、未定位单独显示）：提到地址上面
  val problem = HomeModel.problemOf(p).takeIf { p.exception == null && p.located }
  val dialable = AddressParser.isDialable(p.phone)
  val located = dest != null

  // 「放门卫 / 快递柜」拍照后算送达，然后提示下一站
  LaunchedEffect(afterProof) {
    if (afterProof) {
      afterProof = false
      promptNext(if (togetherIds.size > 1) "已签收 ${togetherIds.size} 件" else "已签收", handled = togetherIds) { undoDeliver() }
    }
  }

  fun reschedule(d: String) {
    val before = p
    scope.launch {
      dao.reschedule(p.id, d, rescheduleRemark(p.remark, p.deliveryDate))
      app.core.verifyLater(p.id)
      promptNext("已改约到${Dates.label(d)}") {
        // 改回原来的派送日期、顺序、备注和异常状态
        dao.get(before.id)?.let { cur ->
          dao.update(cur.copy(deliveryDate = before.deliveryDate, seq = before.seq, remark = before.remark, exception = before.exception, exceptionAt = before.exceptionAt))
        }
        app.core.verifyLater(before.id)
        "已撤销改约"
      }
    }
  }

  MapSheetLayout(
      // 没有点位可画时地图只留一小条，面板拉高
      collapsedFraction = if (located) 0.62f else 0.82f,
      expandedFraction = 0.9f,
      map = {
        platformViews().Map(Modifier.fillMaxSize(), onRelease = { map = null }) { m ->
          map = m
          m.setControls(zoomButtons = false, rotate = false)
        }
      },
      overlay = { sheetTop ->
        androidx.compose.runtime.SideEffect { sheetTopPx[0] = with(density) { sheetTop.toPx() } }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
          if (pane == null) MapFab(Ic.Back, "返回", onClick = { safe.back() })
          Spacer(Modifier.weight(1f))
          if (located) {
            MapPill(Ic.FixLocation, "校正位置", onClick = { safe.navigate(Routes.pick(p.lat, p.lng)) })
          }
        }
        // 面板上方：全览、重新定位
        if (located) {
          Row(
              Modifier.fillMaxWidth().padding(end = 12.dp).offset(y = sheetTop - 56.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                MapFab(Ic.FitAll, "全览", onClick = { fit() })
                MapFab(Ic.Locate, "重新定位", onClick = {
                  locateThenRoute()
                  me?.let { map?.moveTo(it, 17f, animate = true) }
                })
              }
        }
      },
      sheetHeader = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.Top) {
          val headerState = when {
            p.delivered -> 0
            p.exception != null -> 1
            !located -> 2
            else -> 3
          }
          AnimatedContent(
              headerState,
              modifier = Modifier.weight(1f),
              transitionSpec = { (fadeIn(Motion.standard()) + slideInVertically(Motion.standard()) { it / 3 }) togetherWith fadeOut(tween(120)) },
              label = "detailHeader") { hs ->
          // 按动画的目标状态画内容：0 已送达、1 异常、2 未定位、3 派送中
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val active = hs == 3
            val seqText = p.seq?.takeIf { hs >= 2 }?.let { "第 $it 站" }
            when {
              hs == 0 ->
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    // 送达图标：包裹 + ✓，✓ 一笔画出来
                    com.courier.helper.ui.icons.DrawInIcon(Ic.Delivered, null, size = 26.dp, tint = StopGreen, durationMillis = 520)
                    Text(
                        " 已送达 ${fmtTime(p.deliveredAt, timeOnly = true)}" + (p.signType?.let { " · $it" } ?: ""),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = StopGreen)
                  }
              hs == 1 -> Text("异常件 · 暂不派送", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = toneInk(Tone.WARN))
              active && nearby ->
                  Text(
                      "已到附近 · 约 ${distance?.toInt() ?: 0} 米",
                      fontSize = 22.sp,
                      fontWeight = FontWeight.Bold,
                      color = StopGreen)
              hs == 2 -> Text("${Dates.label(p.deliveryDate)}派送 · 未定位", fontSize = 20.sp, fontWeight = FontWeight.Bold)
              minutes != null ->
                  Row(verticalAlignment = Alignment.Bottom) {
                    Text("约 ", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("${minutes.toInt().coerceAtLeast(1)}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TagOrange)
                    Text(" 分钟到达", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    distance?.let { d ->
                      Text(" · ${if (d >= 1000) "${com.courier.helper.logic.fixed(d / 1000, 1)} 公里" else "${d.toInt()} 米"}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                  }
              else -> Text(listOfNotNull("${Dates.label(p.deliveryDate)}派送", seqText).joinToString(" · "), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            // 副标题：到达时间 / 定位状态 / 运单
            when {
              active && nearby -> Text("到了就滑动送达", fontSize = 13.sp, color = inkSoft())
              active && minutes != null ->
                  Text(
                      listOfNotNull(
                              "${fmtTime(com.courier.helper.data.nowMillis() + (minutes * 60_000).toLong(), timeOnly = true)} 前",
                              "${Dates.label(p.deliveryDate)}派送",
                              seqText)
                          .joinToString(" · "),
                      fontSize = 13.sp,
                      color = inkSoft())
              active && loadingRoute -> Text("正在定位…", fontSize = 13.sp, color = inkSoft())
              active && me == null ->
                  Text(
                      "未获取到你的位置 · 点此重试",
                      fontSize = 13.sp,
                      color = MiuixTheme.colorScheme.primary,
                      modifier = Modifier.touchTarget().clip(RoundedCornerShape(8.dp)).clickable { locateThenRoute() }.padding(vertical = 6.dp))
              else ->
                  Text(
                      listOfNotNull(
                              "${Carrier.of(p.waybillNo).label} ${p.waybillNo}",
                              "不参与路线规划".takeIf { hs == 2 })
                          .joinToString(" · "),
                      fontSize = 13.sp,
                      color = inkSoft())
            }
          }
          }
          if (located && !p.delivered) {
            // 出行方式（影响路线和用时）
            Row(
                Modifier.padding(start = 8.dp)
                    .touchTarget()
                    .then(if (glassMode()) Modifier.glassSurface(GlassKind.THIN, 20.dp) else Modifier.clip(RoundedCornerShape(20.dp)).background(softFill()))
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { showModes = true }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically) {
                  SwapIcon(modeIcon(mode), "出行方式", size = 16.dp, tint = MiuixTheme.colorScheme.onSurface, accent = brand())
                  Text(" ${mode.label.substringBefore('/')}", fontSize = 13.sp)
                }
          }
        }
      },
      sheetContent = {
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .overScrollVertical()
                // 量内容本来的高度（滚动容器会把内容撑到至少和面板一样高）
                .wrapContentHeight(Alignment.Top)
                // 内容的实际高度（含给底部滑动送达留的位置）：面板按它收高
                .onSizeChanged(LocalSheetContentHeight.current.let { report -> { s: androidx.compose.ui.unit.IntSize -> report(s.height) } })
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp)
                // 提示条出现 / 消失（撤销异常、校正后）时内容平滑挪动
                .animateContentSize(Motion.standard()),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
              // ---------- 问题提示：异常 / 未定位 / 核对有问题 ----------
              when {
                p.exception != null && !p.delivered ->
                    Banner(
                        title = p.exception.orEmpty(),
                        detail = "${fmtTime(p.exceptionAt, timeOnly = true)} 上报 · 不参与路线规划",
                        t = Tone.WARN,
                        action = "撤销异常") {
                          scope.launch {
                            dao.setException(p.id, null, null)
                            pf.toast("已撤销异常")
                          }
                        }
                !located && !p.delivered -> {
                    val red = tonePanelColors(Tone.DANGER)
                    val redInk = toneInk(Tone.DANGER)
                    Column(
                        Modifier.fillMaxWidth().tonePanel(Tone.DANGER, RoundedCornerShape(16.dp)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                          Text("地址没能在地图上找到", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = red.fg)
                          Text("地址可能太简略（只有小区名），或当时没有信号", fontSize = 13.sp, color = red.fg)
                          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val solid = redInk
                            val onSolid = if (isDark()) red.bg else Color.White
                            BigAction("在地图上选点", solid, onSolid, Modifier.weight(1f), Ic.PickPoint) {
                              safe.navigate(Routes.pick(null, null))
                            }
                            BigAction("重新解析", if (isDark()) red.bg else Color.White, if (isDark()) red.fg else redInk, Modifier.width(112.dp)) {
                              pf.toast("正在重新解析地址…")
                              // 在 APP 级别做完：离开本页也不会卡在「核对中」
                              app.core.recheckLater(p.id) {
                                pf.toast(if (dao.get(p.id)?.located == true) "已定位" else "还是没找到，请在地图上选点或补充地址")
                              }
                            }
                          }
                        }
                }
              }

              // ---------- 地址：街道门牌突出，导航在右 ----------
              Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  val title = addressTitle(p.address)
                  val full = AddressParser.collapseRepeats(p.address)
                  Text(title, fontSize = 23.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp)
                  full.removeSuffix(title).takeIf { it.isNotBlank() && it != full }?.let { Text(it, fontSize = 13.sp, color = inkSoft()) }
                  // 问题、备注：一枚标签各说一次（样稿 ㉑），问题标签点了直接去处理
                  val showProblem = problem != null && !p.delivered
                  if (showProblem || p.remark.isNotBlank()) {
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                          if (showProblem && problem != null) {
                            val detail = problem.text.substringAfter(" · ", "")
                            val aboutLocation = problem.tag.let { it.contains("定位") || it.contains("道路") || it.contains("区") || it.contains("本市") || it.contains("太远") } ||
                                detail.contains("定位")
                            ToneChip(
                                "${problem.tag} · ${if (aboutLocation) "点此校正" else "点此修改"}",
                                if (problem.severe) Tone.DANGER else Tone.WARN,
                                icon = Ic.Exception,
                                big = true,
                                modifier = Modifier.semantics { contentDescription = "${problem.text}，${if (aboutLocation) "点此校正位置" else "点此修改"}" }) {
                                  if (aboutLocation) safe.navigate(Routes.pick(p.lat, p.lng)) else safe.navigate(Routes.register(id = p.id))
                                }
                          }
                          if (p.remark.isNotBlank()) ToneChip("备注：${p.remark}", Tone.INFO, icon = Ic.Note, big = true, maxLines = 3)
                        }
                  }
                  if (!located && !p.delivered) {
                    Text(
                        "补充详细地址 ›",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.touchTarget().clip(RoundedCornerShape(8.dp)).clickable { safe.navigate(Routes.register(id = p.id)) }.padding(vertical = 6.dp))
                  }
                }
                if (dest != null) {
                  RoundAction(
                      Ic.Navigate,
                      "高德导航",
                      MiuixTheme.colorScheme.primary,
                      onClick = { pf.navigateTo(dest, p.name.ifBlank { p.address }, mode) },
                      modifier = Modifier.padding(start = 12.dp).widthIn(min = 64.dp),
                      label = "高德导航")
                }
              }

              // ---------- 收件人：点卡片拨打；隐私号码说明怎么联系 ----------
              Row(
                  Modifier.fillMaxWidth()
                      .pressClick(enabled = dialable, scaleDown = 0.98f) { pf.dial(p.phone) }
                      .then(
                          if (glassMode()) Modifier.glassSurface(GlassKind.LENS, 20.dp)
                          else Modifier.clip(RoundedCornerShape(16.dp)).outdoorOutline(RoundedCornerShape(16.dp)).background(MiuixTheme.colorScheme.surfaceContainer))
                      .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                  verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                      Row(verticalAlignment = Alignment.Bottom) {
                        Text(p.name.ifBlank { "收件人" }, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text("  ${if (p.phone.isBlank()) "无电话" else AddressParser.maskPhone(p.phone)}", fontSize = 16.sp, color = inkSoft())
                      }
                      Text(
                          when {
                            dialable && !located && !p.delivered -> "打电话问清楼栋门牌"
                            dialable -> "点击拨打"
                            p.phone.isBlank() -> "面单上没有电话"
                            else -> "隐私号码，请用快递公司 App 联系收件人"
                          },
                          fontSize = 13.sp,
                          color = if (dialable) toneInk(Tone.OK) else inkSoft())
                    }
                    // 打电话：右手拇指一按就到（样稿 ㉑）
                    if (dialable) {
                      Box(
                          Modifier.padding(start = 10.dp)
                              .size(48.dp)
                              .then(
                                  if (glassMode()) Modifier.glassSurface(GlassKind.GREEN, 24.dp)
                                  else Modifier.clip(RoundedCornerShape(14.dp)).outdoorOutline(RoundedCornerShape(14.dp)).background(if (outdoor()) Color.White else StopGreen))
                              .semantics { contentDescription = "拨打 ${p.name}" },
                          contentAlignment = Alignment.Center) {
                            CIcon(Ic.Phone, null, size = 22.dp, tint = if (outdoor()) StopGreen else Color.White)
                          }
                    }
                  }

              // ---------- 同地址的其他件：一起送达 ----------
              if (others.isNotEmpty()) {
                val pendingOthers = others.filter { it.pending }
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(TagOrange.copy(alpha = 0.08f))
                        .clickable { pane?.onOpen?.invoke(others.first().id) ?: safe.navigate(Routes.detail(others.first().id)) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                      Text(
                          "${others.size + 1} 单",
                          color = Color.White,
                          fontSize = 13.sp,
                          fontWeight = FontWeight.Bold,
                          modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(TagOrange).padding(horizontal = 8.dp, vertical = 2.dp))
                      Text(
                          "  同地址还有 " +
                              others.joinToString("、") { o ->
                                o.name.ifBlank { "未填姓名" } + if (o.delivered) "（已送达）" else if (!AddressParser.isDialable(o.phone) && o.phone.isNotBlank()) " · 隐私号码" else ""
                              },
                          fontSize = 14.sp,
                          maxLines = 2,
                          modifier = Modifier.weight(1f))
                      if (pendingOthers.isNotEmpty() && !p.delivered) Text("一起送达", fontSize = 13.sp, color = inkSoft())
                    }
              }

              // ---------- 次要信息：收进一行，点开再看 ----------
              val open = showInfo || p.delivered
              Row(
                  Modifier.fillMaxWidth()
                      .height(46.dp)
                      .clip(RoundedCornerShape(14.dp))
                      .then(if (outdoor()) Modifier.outdoorOutline(RoundedCornerShape(14.dp)) else Modifier.border(1.dp, MiuixTheme.colorScheme.dividerLine, RoundedCornerShape(14.dp)))
                      .clickable { showInfo = !open }
                      .semantics { contentDescription = if (open) "收起运单、面单照片、后台核对" else "展开运单、面单照片、后台核对" },
                  horizontalArrangement = Arrangement.Center,
                  verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (p.delivered) "运单 · 送达照片 · 面单" else "运单 · 面单照片 · 后台核对",
                        fontSize = 15.sp,
                        fontWeight = if (outdoor()) FontWeight.Bold else FontWeight.Medium)
                    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, Motion.standard(), label = "infoChevron")
                    CIcon(Ic.Chevron, null, size = 18.dp, modifier = Modifier.padding(start = 6.dp).graphicsLayer { rotationZ = 90f + turn })
                  }
              androidx.compose.animation.AnimatedVisibility(
                  open,
                  enter = androidx.compose.animation.expandVertically(Motion.standard()) + fadeIn(Motion.standard()),
                  exit = androidx.compose.animation.shrinkVertically(Motion.standard()) + fadeOut(tween(120))) {
              Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
              DetailBlock("后台核对") {
                val (label, color) = checkLabel(p.checkStatus)?.let { (l, t) -> l to toneInk(t) } ?: ("核对中…" to MiuixTheme.colorScheme.onSurfaceVariantSummary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Pill(label, color)
                  p.checkedAt?.let { Caption("  ${fmtTime(it)} 核对") }
                  Spacer(Modifier.weight(1f))
                  Text("重新核对", color = MiuixTheme.colorScheme.primary, fontSize = 14.sp, modifier = Modifier.touchTarget().clip(RoundedCornerShape(8.dp)).clickable { app.core.recheckLater(p.id) }.padding(horizontal = 4.dp, vertical = 6.dp))
                }
                if (p.checkStatus == CheckStatus.OK && issues.isEmpty()) Caption("运单号、地址、定位、电话均无问题", Modifier.padding(top = 6.dp))
                issues.forEach { i ->
                  Row(Modifier.padding(top = 6.dp)) {
                    Text(
                        if (i.level == Level.INFO) "○" else "●",
                        color = when (i.level) {
                          Level.ERROR -> toneInk(Tone.DANGER)
                          Level.WARN -> toneInk(Tone.WARN)
                          Level.INFO -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 3.dp, end = 6.dp))
                    Text(i.text, fontSize = 14.sp)
                  }
                }
              }

              DetailBlock("运单") {
                InfoRow("运单号", p.waybillNo) {
                  cb.setText(androidx.compose.ui.text.AnnotatedString(p.waybillNo))
                  pf.toast("已复制运单号")
                }
                InfoRow("快递公司", Carrier.of(p.waybillNo).label)
                InfoRow("派送日期", "${Dates.label(p.deliveryDate)}（${p.deliveryDate}）" + (p.seq?.let { " · 第 $it 站" } ?: ""))
                InfoRow("登记时间", fmtTime(p.createdAt))
                if (p.delivered) InfoRow("送达时间", fmtTime(p.deliveredAt))
                p.signType?.let { InfoRow("签收方式", it + p.signNote.takeIf { n -> n.isNotBlank() }?.let { n -> "（$n）" }.orEmpty()) }
              }

              if (p.proofPath != null) {
                DetailBlock("送达照片") {
                  rememberPhoto(p.proofPath, 1080)?.let {
                    Image(
                        it,
                        contentDescription = "送达照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)).clickable { showPhoto = p.proofPath })
                  }
                }
              }
              if (p.photoPath != null || !p.ocrText.isNullOrBlank()) {
                DetailBlock("面单") {
                  val bmp = rememberPhoto(p.photoPath, 1080)
                  if (bmp != null) {
                    Image(
                        bmp,
                        contentDescription = "面单照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)).clickable { showPhoto = p.photoPath })
                  }
                  if (!p.ocrText.isNullOrBlank()) {
                    Text(
                        if (showOcr) "收起识别原文" else "查看识别原文",
                        color = MiuixTheme.colorScheme.primary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 4.dp).touchTarget().clip(RoundedCornerShape(8.dp)).clickable { showOcr = !showOcr }.padding(vertical = 6.dp))
                    if (showOcr) Caption(p.ocrText.orEmpty(), Modifier.padding(top = 6.dp))
                  }
                }
              }
              }
              }
            }
      },
      bottomBar = {
        // 异常 | 更多 | 滑动送达（电话在收件人卡片上，不再重复）
        Row(
            // 液态玻璃：底部操作直接浮在玻璃面板上（不再铺一条白底）
            // 液态玻璃：底部操作放在一条和面板同材质的厚玻璃上（面板内容从下面滚过时不会露出来）
            Modifier.fillMaxWidth()
                .then(if (glassMode()) Modifier.glassSurface(GlassKind.THICK, 0.dp, shadow = false) else Modifier.background(MiuixTheme.colorScheme.surface))
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
              if (!p.delivered && p.exception == null) {
                ExceptionKey(onClick = { showReasons = true }, modifier = Modifier.width(64.dp))
              }
              ToolKey(Ic.More, "更多", onClick = { showMore = true }, modifier = Modifier.width(56.dp))
              AnimatedContent(
                  p.delivered,
                  modifier = Modifier.weight(1f),
                  transitionSpec = { fadeIn(Motion.standard()) + scaleIn(Motion.standard(), initialScale = 0.96f) togetherWith fadeOut(tween(150)) },
                  label = "deliverBar") { delivered ->
              if (delivered) {
                val signedCount = signedTogether(p, sameDay).size
                SecondaryButton(
                    if (signedCount > 1) "已送达 $signedCount 件 · 撤销" else "已送达 · 撤销",
                    onClick = { scope.launch { pf.toast(undoDeliver()) } },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Ic.Undo,
                    height = 56.dp)
              } else {
                SlideToConfirm(
                    if (togetherIds.size > 1) "滑动送达 ${togetherIds.size} 件" else "滑动送达",
                    StopGreen,
                    // 滑到头：打开签收页（核对地址、选签收方式、拍照后才算送达）
                    onConfirm = { showSign = true },
                    modifier = Modifier.fillMaxWidth())
              }
              }
            }
      },
  )

  if (showPhoto != null) {
    val big = rememberPhoto(showPhoto, 2000)
    Box(Modifier.fillMaxSize().background(Color.Black).clickable { showPhoto = null }, contentAlignment = Alignment.Center) {
      if (big != null) Image(big, "面单照片", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
      Caption("点击任意处关闭", Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), color = Color.White)
    }
  }

  // 更多：编辑、改约、补拍留证、删除
  WindowDialog(show = showMore, title = "更多操作", onDismissRequest = { showMore = false }) {
    Column {
      DialogOption("编辑快件信息") {
        showMore = false
        safe.navigate(Routes.register(id = p.id))
      }
      if (!p.delivered) {
        DialogOption("改约到其他日期") {
          showMore = false
          showReschedule = true
        }
      }
      if (p.delivered || p.proofPath != null) {
        DialogOption(if (p.proofPath == null) "补拍送达照片" else "重拍送达照片") {
          showMore = false
          takeProof()
        }
      }
      DialogOption("删除快件", color = toneInk(Tone.DANGER)) {
        showMore = false
        confirmDelete = true
      }
      TextButton(text = "取消", onClick = { showMore = false }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    }
  }

  // 异常：一步选原因；约定再派直接选日期；放门卫 / 快递柜拍照算送达
  WindowDialog(
      show = showReasons,
      title = "这一站送不了？",
      summary = "选原因后这件不参与路线，可随时撤销；接着提示下一站",
      onDismissRequest = { showReasons = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          // 「其他」也是一个格子：点了先写一句原因，不会一点就标记
          EXCEPTION_REASONS.filter { !it.contains("再派") }.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              row.forEach { r ->
                ReasonTile(if (r == "其他") "其他原因…" else r, Modifier.weight(1f)) {
                  showReasons = false
                  if (r == "其他") showOtherReason = true else markException(r)
                }
              }
              if (row.size == 1) Spacer(Modifier.weight(1f))
            }
          }
          // 约定再派
          val later = listOf(1, 2).map { Dates.day(it) }.filter { it > p.deliveryDate }
          val blue = tonePanelColors(Tone.INFO)
          val blueInk = toneInk(Tone.INFO)
          // 次按钮：浅色白底蓝字，深色深底亮字，户外白底
          val plainBg = if (isDark()) MiuixTheme.colorScheme.surface else Color.White
          Column(
              Modifier.fillMaxWidth().tonePanel(Tone.INFO, RoundedCornerShape(14.dp)).padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("收件人不在，约定改天再派", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = blue.fg)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  later.forEachIndexed { i, d ->
                    BigAction(Dates.label(d), if (i == 0) MiuixTheme.colorScheme.primary else plainBg, if (i == 0) Color.White else blueInk, Modifier.weight(1f), height = 44.dp) {
                      showReasons = false
                      reschedule(d)
                    }
                  }
                  BigAction("选日期…", plainBg, blueInk, Modifier.weight(1f), height = 44.dp) {
                    showReasons = false
                    showReschedule = true
                  }
                }
              }
          TextButton(text = "取消", onClick = { showReasons = false }, modifier = Modifier.fillMaxWidth())
        }
      }

  // 其他原因：写一句说明（可不填）再确认
  var otherNote by remember(showOtherReason) { mutableStateOf("") }
  WindowDialog(show = showOtherReason, title = "其他原因", summary = "写一句原因，方便回网点说明（可不填）", onDismissRequest = { showOtherReason = false }) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      top.yukonga.miuix.kmp.basic.TextField(otherNote, { otherNote = it.take(40) }, label = "如：小区封闭进不去", singleLine = true, modifier = Modifier.fillMaxWidth())
      Row {
        TextButton(text = "取消", onClick = { showOtherReason = false }, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        TextButton(
            text = "标记异常",
            onClick = {
              showOtherReason = false
              markException(otherNote.trim().let { if (it.isEmpty()) "其他" else "其他：$it" })
            },
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.textButtonColorsPrimary())
      }
    }
  }

  WindowDialog(show = showReschedule, title = "改约到", onDismissRequest = { showReschedule = false }) {
    Column {
      (0..6).map { Dates.day(it) }.filter { it != p.deliveryDate }.forEach { d ->
        DialogOption(Dates.label(d).let { l -> if (l.contains('-')) d else "$l  $d" }) {
          showReschedule = false
          reschedule(d)
        }
      }
      TextButton(text = "取消", onClick = { showReschedule = false }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    }
  }

  // 签收：核对地址、选签收方式、拍照
  SignOffDialog(
      show = showSign,
      parcels = listOf(p) + others.filter { it.pending },
      distance = me?.let { m -> dest?.let { d -> RoutePlanner.haversine(m, d) } },
      onDismiss = { showSign = false }) { t, n ->
        signType = t
        signNote = n
        showSign = false
        takeProof("sign")
      }

  // 送达后提示下一站
  val np = nextPrompt
  WindowDialog(
      show = np != null,
      title = if (p.delivered) "已送达" else "这一站处理好了",
      summary = np?.let { "下一站：${it.name.ifBlank { "未填姓名" }}\n${AddressParser.collapseRepeats(it.address)}" },
      onDismissRequest = { nextPrompt = null }) {
        Column {
        Row {
          TextButton(
              text = "返回",
              onClick = {
                nextPrompt = null
                // 两栏时清单就在旁边，不用返回
                if (pane == null) safe.back()
              },
              modifier = Modifier.weight(1f))
          Spacer(Modifier.width(12.dp))
          TextButton(
              text = "去下一站",
              onClick = {
                val n = np ?: return@TextButton
                nextPrompt = null
                if (pane != null) pane.onOpen(n.id) else safe.navigate(Routes.detail(n.id)) { popUpTo(Routes.DETAIL) { inclusive = true } }
              },
              modifier = Modifier.weight(1f),
              colors = ButtonDefaults.textButtonColorsPrimary())
        }
        // 点错了：撤销刚才的送达 / 异常 / 改约，留在这一件
        nextUndo?.let { undo ->
          SecondaryButton(
              "撤销，留在这一件",
              onClick = {
                nextPrompt = null
                nextUndo = null
                scope.launch { pf.toast(undo()) }
              },
              modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
              icon = Ic.Undo,
              height = 48.dp)
        }
        }
      }

  TravelModeDialog(showModes, mode, onPick = {
    showModes = false
    mode = it
    app.prefs.travelMode = it
  }, onDismiss = { showModes = false })

  WindowDialog(show = confirmDelete, title = "删除快件", summary = "确定删除运单 ${p.waybillNo}？面单照片会一起删除。", onDismissRequest = { confirmDelete = false }) {
    Row {
      TextButton(text = "取消", onClick = { confirmDelete = false }, modifier = Modifier.weight(1f))
      Spacer(Modifier.width(12.dp))
      TextButton(
          text = "删除",
          onClick = {
            confirmDelete = false
            scope.launch {
              app.core.deleteParcel(p)
              pf.toast("已删除运单 ${p.waybillNo}")
              if (pane != null) pane.onClose() else safe.back()
            }
          },
          modifier = Modifier.weight(1f),
          colors = ButtonDefaults.textButtonColors(textColor = toneInk(Tone.DANGER)))
    }
  }
}

/** 详情页地图上的覆盖物（跟随地图实例；地图重建时一起重建） */
private class DetailOverlays {
  val route = mutableListOf<Any>()
  var me: MapMarker? = null
  var line: MapLine? = null
  var bubble: MapMarker? = null
  var bubbleText = ""
  var fitStage = 0
}

/** 问题提示条：标题 + 说明 + 右侧处理按钮 */
@Composable
private fun Banner(title: String, detail: String?, t: Tone, action: String, onAction: () -> Unit) {
  val c = tonePanelColors(t)
  val fg = c.fg
  // 按钮：状态色实心（深色模式用亮色底深字）
  val btnBg = toneInk(t)
  val btnFg = if (isDark()) c.bg else Color.White
  Row(
      Modifier.fillMaxWidth().tonePanel(t, RoundedCornerShape(14.dp)).padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically) {
        CIcon(Ic.Exception, null, size = 20.dp, tint = fg)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
          Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = fg)
          if (detail != null) Text(detail, fontSize = 13.sp, color = fg)
        }
        Text(
            action,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = btnFg,
            modifier = Modifier.touchTarget().pressClick(scaleDown = 0.94f, onClick = onAction).clip(RoundedCornerShape(20.dp)).background(btnBg).padding(horizontal = 16.dp, vertical = 11.dp))
      }
}

@Composable
private fun BigAction(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier,
    icon: com.courier.helper.ui.icons.CourierIcon? = null,
    height: androidx.compose.ui.unit.Dp = 48.dp,
    onClick: () -> Unit,
) {
  Row(
      modifier.height(height).pressClick(scaleDown = 0.96f, onClick = onClick).clip(RoundedCornerShape(14.dp)).background(bg),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) CIcon(icon, null, size = 18.dp, tint = fg, modifier = Modifier.padding(end = 6.dp))
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = fg)
      }
}

@Composable
private fun ReasonTile(text: String, modifier: Modifier, onClick: () -> Unit) {
  Box(
      modifier.height(56.dp).pressClick(scaleDown = 0.96f, onClick = onClick).clip(RoundedCornerShape(14.dp)).background(softFill()).padding(horizontal = 14.dp),
      contentAlignment = Alignment.CenterStart) {
        Text(text, fontSize = 16.sp, color = MiuixTheme.colorScheme.onSurface)
      }
}

@Composable
private fun DetailBlock(title: String, content: @Composable () -> Unit) {
  Column(
      Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
          .fillMaxWidth()
          .cardSurface(radius = 14.dp, glassRadius = 20.dp, glass = GlassKind.LENS)
          .padding(14.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
        content()
      }
}

@Composable
private fun InfoRow(label: String, value: String, onClick: (() -> Unit)? = null) {
  Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 8.dp)) {
    Caption(label, Modifier.width(76.dp))
    Text(value, fontSize = 14.sp, modifier = Modifier.weight(1f))
    if (onClick != null) Caption("复制")
  }
}

/** 读取面单照片（按目标宽度缩小解码） */


@Composable
private fun DialogOption(text: String, color: Color = Color.Unspecified, onClick: () -> Unit) {
  Text(
      text,
      fontSize = 17.sp,
      color = if (color == Color.Unspecified) MiuixTheme.colorScheme.onSurface else color,
      modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 14.dp))
}
