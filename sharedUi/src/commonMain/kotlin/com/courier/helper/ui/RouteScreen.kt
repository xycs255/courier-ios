package com.courier.helper.ui

import com.courier.helper.data.inTransaction

import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.courier.helper.ResultKeys
import com.courier.helper.Routes
import com.courier.helper.data.TravelMode
import com.courier.helper.logic.AddressParser
import com.courier.helper.logic.GeoPoint
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.catch
import com.courier.helper.logic.LiveRoute
import com.courier.helper.logic.RoutePlanner
import com.courier.helper.logic.Stop
import com.courier.helper.logic.Stops
import com.courier.helper.ui.theme.Amber
import com.courier.helper.ui.theme.Green
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.Ic
import com.courier.helper.ui.icons.SwapIcon
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical


private fun hm(ms: Long): String = com.courier.helper.logic.Dates.hm(ms)

fun modeIcon(m: TravelMode) =
    when (m) {
      TravelMode.RIDE -> Ic.Scooter
      TravelMode.DRIVE -> Ic.Car
      TravelMode.WALK -> Ic.Walk
    }

/**
 * 路径规划：地图上按派送顺序显示带序号的站点和带箭头的弧线，底部可拖动的站点列表。
 * 同一地址的多件合并为一站（显示「N 单」）。
 */
@Composable
fun RouteScreen(nav: NavController, date: String) {
  val safe = rememberSafeNav(nav)
  val app = services()
  val pf = platform()
  val locPermState = platformViews().rememberPermission(Permission.LOCATION)
  val scope = rememberCoroutineScope()
  val dao = app.db.parcels()

  val all by remember(date) { dao.observeByDate(date) }.collectAsState(initial = null)
  var start by remember { mutableStateOf<GeoPoint?>(null) }
  var located by remember { mutableStateOf(false) }
  /** 实时位置：页面在前台时约每 3 秒更新（签收距离、当前站距离、地图上的「我」都用它） */
  var live by remember { mutableStateOf<GeoPoint?>(null) }
  var mode by remember { mutableStateOf(app.prefs.travelMode) }
  var showModes by remember { mutableStateOf(false) }
  var planning by remember { mutableStateOf(false) }
  var planned by remember { mutableStateOf(false) }
  var map by remember { mutableStateOf<MapController?>(null) }
  val listState = rememberLazyListState()

  // 站点：按派送顺序。已送达 / 异常的站不再出现在列表和地图上（顶部进度里仍计数）
  val stops = remember(all) {
    Stops.group(all.orEmpty()).sortedWith(compareBy<Stop> { it.delivered }.thenBy { it.seq ?: Int.MAX_VALUE }.thenBy { it.first.createdAt })
  }
  val pending = remember(stops) { stops.filter { !it.delivered } }
  val noGeo = all.orEmpty().count { it.pending && !it.located }
  // 点「N 件未定位」：打开第一件去校正位置
  val onNoGeo = { all.orEmpty().firstOrNull { it.pending && !it.located }?.let { safe.navigate(Routes.detail(it.id)) }; Unit }
  // 各段距离（直线 × 1.3 估算道路距离）与预计到达时间
  val legs = remember(pending, start) {
    val s = start ?: return@remember emptyList<Double>()
    (listOf(s) + pending.map { it.point }).zipWithNext { a, b -> RoutePlanner.haversine(a, b) * 1.3 }
  }
  val etas = remember(legs, mode) { Stops.etas(com.courier.helper.data.nowMillis(), legs, pending.map { it.pendingCount }, mode) }

  suspend fun locate() {
    // 已经有实时位置：直接用，不用再等一次定位
    live?.let {
      start = it
      located = true
      return
    }
    start =
        runCatching { withTimeout(20_000) { app.geo.currentLocation() } }
            .onSuccess { located = true }
            .getOrElse {
              located = false
              pending.firstOrNull()?.point
            }
  }

  fun plan() {
    scope.launch {
      planning = true
      try {
        locate()
        val s = start ?: return@launch
        val todo = Stops.group(dao.pendingByDate(date))
        if (todo.isEmpty()) return@launch
        val pts = todo.map { it.point }
        // 开车才用高德的驾车道路距离（单行道、高架对电动车和步行不适用，会排出来回绕的顺序）；
        // 电动车、步行按单与单之间的直线距离排
        val drive = mode == TravelMode.DRIVE
        val matrix = if (drive) runCatching { com.courier.helper.util.hardTimeout(25_000) { app.geo.distanceMatrix(listOf(s) + pts) } }.getOrNull() else null
        val plan = withContext(kotlinx.coroutines.Dispatchers.Default) { RoutePlanner.plan(s, pts, matrix) }
        // 一个事务里写完，避免列表 / 地图被逐条刷新几十次
        app.db.inTransaction { plan.order.forEachIndexed { k, i -> todo[i].parcels.forEach { dao.setSeq(it.id, k + 1) } } }
        if (!located) pf.toast("未获取到当前位置，以第一站为起点")
        else if (drive && matrix == null && pts.size > 1) pf.toast("没拿到驾车距离，按直线距离排序")
        planned = true
      } finally {
        planning = false
      }
    }
  }

  val requestThenPlan =
      rememberPermissionRunner(Permission.LOCATION, deniedMsg = "未授予定位权限，以第一站为起点", onDenied = { plan() }) { plan() }

  // 首次进入：都已有顺序就只定位，否则自动规划
  LaunchedEffect(all == null) {
    if (all == null || planned) return@LaunchedEffect
    if (pending.isNotEmpty() && pending.all { it.seq != null }) {
      if (locPermState.granted) locate() else start = pending.first().point
      planned = true
    } else if (pending.isNotEmpty()) {
      requestThenPlan()
    }
  }

  // ---------- 实时定位 ----------
  // 有定位权限时持续定位；切到后台（如打开高德导航）自动暂停，回来继续
  val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
  val locPerm = locPermState.granted
  LaunchedEffect(locPerm, located) {
    if (!locPerm) return@LaunchedEffect
    lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
      app.geo.locationFixes().catch {}.collect { fix -> if (LiveRoute.accept(fix, live != null)) live = fix.point }
    }
  }
  /** 当前所在位置：优先实时位置，其次规划时拿到的位置 */
  val here = live ?: start?.takeIf { located }

  // ---------- 地图绘制 ----------
  val bottomPad = sheetBottomPaddingPx(0.52f)
  val leftPad = mapLeftPaddingPx(120)
  // 「我」的标记单独管理：位置更新时只挪它，不重画路线、不挪镜头
  val meHolder = remember(map) { arrayOfNulls<MapMarker>(1) }
  LaunchedEffect(map, here) {
    val m = map ?: return@LaunchedEffect
    val p = here ?: return@LaunchedEffect
    meHolder[0]?.setPosition(p) ?: run { meHolder[0] = m.addMarker(p, MarkerIcon.Me, anchorX = 0.5f, anchorY = 0.5f, z = 3f) }
  }
  val overlays = remember { mutableListOf<Any>() }
  val darkMap = isDark()
  LaunchedEffect(map, pending, start, darkMap) {
    val m = map ?: return@LaunchedEffect
    overlays.forEach {
      when (it) {
        is MapMarker -> it.remove()
        is MapLine -> it.remove()
      }
    }
    overlays.clear()
    val bounds = mutableListOf<GeoPoint>()
    start?.let { bounds += it }
    // 连线：当前位置 → 第 1 站 → 第 2 站 …（弧线 + 中点箭头）
    val chain = listOfNotNull(start) + pending.map { it.point }
    chain.zipWithNext().forEach { (a, b) ->
      val curve = Stops.curve(a, b)
      if (darkMap) {
        // 夜间地图：深色描边 + 亮绿主线，避免和浅灰道路、深色底图混在一起
        m.addLine(curve, MapInk.CasingDark, MapInk.px(m.density, 9f), z = 1f)?.let(overlays::add)
        m.addLine(curve, MapInk.RouteDark, MapInk.px(m.density, 5f), z = 1.1f)?.let(overlays::add)
      } else {
        m.addLine(curve, Green, 10f, z = 1f)?.let(overlays::add)
      }
      val mid = curve[curve.size / 2]
      val dir = Stops.bearing(curve[curve.size / 2 - 1], curve[curve.size / 2 + 1])
      val arrow = if (darkMap) MarkerIcon.Arrow(MapInk.RouteDark, outline = MapInk.CasingDark) else MarkerIcon.Arrow(Green)
      m.addMarker(mid, arrow, anchorX = 0.5f, anchorY = 0.5f, z = 2f, rotation = (360 - dir).toFloat(), flat = true)?.let(overlays::add)
    }
    pending.forEachIndexed { i, st ->
      val color = when {
        i == 0 -> if (darkMap) MapInk.CurrentDark else Navy
        !st.first.geoReliable -> Amber
        else -> Green
      }
      m.addMarker(st.point, MarkerIcon.Pin("${i + 1}", color, outline = darkMap), anchorX = 0.5f, anchorY = 1f, z = if (i == 0) 5f else 4f, tag = i)?.let(overlays::add)
      bounds += st.point
    }
    // 只有一个点时显示它周围约 300 米
    if (bounds.isNotEmpty()) m.fit(if (bounds.size == 1) listOf(pending.firstOrNull()?.point ?: start!!) else bounds, left = leftPad, top = 220, right = 120, bottom = bottomPad)
  }

  // 刚在本页标记送达的件，可撤销
  var undo by remember { mutableStateOf<List<Long>>(emptyList()) }
  var pickPhone by remember { mutableStateOf<Stop?>(null) }
  LaunchedEffect(undo) {
    if (undo.isNotEmpty()) {
      kotlinx.coroutines.delay(8_000)
      undo = emptyList()
    }
  }

  // 当前站变了（送达、撤销）：列表回到顶部，让新的当前站完整显示
  // （被送达的那一站挪到列表底部时，列表默认会跟着它滚动）
  val currentId = pending.firstOrNull()?.first?.id
  LaunchedEffect(currentId) {
    if (currentId != null && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) listState.animateScrollToItem(0)
  }

  // 撤销条收起动画期间仍显示原来的件数
  var lastUndoCount by remember { mutableStateOf(0) }
  LaunchedEffect(undo) { if (undo.isNotEmpty()) lastUndoCount = undo.size }
  val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

  // 送达后下一站的卡片会出现在同一位置：短时间内的第二下点击忽略，防止连点送掉两站
  var lastDeliver by remember { mutableStateOf(0L) }

  // ---------- 签收：核对地址、选签收方式、拍照后才算送达（与详情页一致） ----------
  val entry = androidx.lifecycle.compose.LocalLifecycleOwner.current as? androidx.navigation.NavBackStackEntry
  /** 正在签收的那一站（用它第一件的 id 记，页面重建后也能找回） */
  var signStopId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0L) }
  var signType by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
  var signNote by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
  var showSign by remember { mutableStateOf(false) }
  val takeSignPhoto =
      rememberPermissionRunner(Permission.CAMERA, deniedMsg = "需要相机权限才能拍照签收") {
        safe.navigate(Routes.scan(ScanMode.PROOF, tag = "sign"))
      }
  LaunchedEffect(entry) {
    val handle = entry?.savedStateHandle ?: return@LaunchedEffect
    handle.getStateFlow<String?>(ResultKeys.SCAN, null).collect { raw ->
      val b = com.courier.helper.recognize.ScanResult.parse(raw)
      val path = b?.photo ?: return@collect
      handle[ResultKeys.SCAN] = null
      if (b.tag != "sign" || signType.isBlank()) {
        runCatching { okio.FileSystem.SYSTEM.delete(with(okio.Path) { path.toPath() }, mustExist = false) }
        return@collect
      }
      val cur = dao.get(signStopId) ?: return@collect
      val ids = (listOf(cur) + sameStop(cur, dao.byDate(cur.deliveryDate))).filter { it.pending }.map { it.id }
      signParcels(app.db, ids, signType, signNote, path)
      signType = ""
      signNote = ""
      haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
      // 连续签收多站时都能撤销
      undo = undo + ids
    }
  }

  fun deliver(st: Stop) {
    val now = com.courier.helper.data.nowMillis()
    if (now - lastDeliver < 1_000) return
    lastDeliver = now
    signStopId = st.first.id
    showSign = true
  }

  fun call(st: Stop) {
    // 隐私号码（中间打码）拨不通，只列能拨的号码
    val phones = st.parcels.filter { AddressParser.isDialable(it.phone) }.distinctBy { it.phone }
    when {
      phones.isEmpty() && st.parcels.any { it.phone.isNotBlank() } -> pf.toast("隐私号码，请用快递公司 App 联系收件人")
      phones.isEmpty() -> pf.toast("没有收件人电话")
      phones.size == 1 -> pf.dial(phones.first().phone)
      else -> pickPhone = st
    }
  }

  val delivered = all.orEmpty().count { it.delivered }
  val total = all.orEmpty().size

  MapSheetLayout(
      collapsedFraction = 0.52f,
      map = {
        platformViews().Map(Modifier.fillMaxSize(), onRelease = { map = null }) { m ->
          map = m
          m.setControls(zoomButtons = false, rotate = false)
          m.onMarkerClick { tag ->
            (tag as? Int)?.let { idx -> scope.launch { listState.animateScrollToItem(idx) } }
            true
          }
        }
      },
      overlay = { sheetTop ->
        // 顶部只留返回；地图控件放在面板上方、拇指可及
        // 液态玻璃（样稿 ⑳）：进度胶囊和出行方式放到地图顶部，各是一块玻璃
        val glass = glassMode()
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          MapFab(Ic.Back, "返回", onClick = { safe.back() })
          if (glass) {
            Row(
                Modifier.padding(start = 8.dp).height(44.dp).glassSurface(GlassKind.REGULAR, 22.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                  Text("已送 ", fontSize = 14.sp, color = inkSoft())
                  AnimatedCount(delivered) { n -> Text("$n", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                  Text(" / $total · 剩 ${pending.size} 站", fontSize = 14.sp, color = inkSoft())
                }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.touchTarget()
                    .height(44.dp)
                    .glassSurface(GlassKind.REGULAR, 22.dp)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { showModes = true }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                  SwapIcon(modeIcon(mode), "出行方式", size = 18.dp, tint = MiuixTheme.colorScheme.onSurface, accent = brand())
                  Text(" ${mode.label.substringBefore('/')}", fontSize = 13.sp)
                }
          }
        }
        Column(
            Modifier.fillMaxWidth().padding(end = 12.dp).offset(y = sheetTop - 124.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
              MapFab(Ic.Locate, "定位到我", onClick = {
                here?.let { s -> map?.moveTo(s, 16f, animate = true) } ?: pf.toast("还没有获取到你的位置")
              })
              MapFab(Ic.Recheck, "重新规划", onClick = { if (!planning) requestThenPlan() }, active = planning)
            }
      },
      sheetHeader = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          val glass = glassMode()
          Row(verticalAlignment = Alignment.Bottom) {
            // 液态玻璃时进度在地图顶部的胶囊里
            if (!glass) {
              Text("已送 ", fontSize = 15.sp, color = inkSoft())
              AnimatedCount(delivered) { n -> Text("$n", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
              Text(" / $total · 剩 ${pending.size} 站", fontSize = 15.sp, color = inkSoft())
              Spacer(Modifier.weight(1f))
            }
            if (pending.isNotEmpty() && etas.isNotEmpty()) {
              Text("预计 ", fontSize = 14.sp, color = inkSoft())
              Text(hm(etas.last() + (3 + pending.last().pendingCount - 1) * 60_000L), fontSize = 14.sp, fontWeight = FontWeight.Bold)
              Text(" 送完", fontSize = 14.sp, color = inkSoft())
            }
          }
          Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(softFill())) {
            val frac by androidx.compose.animation.core.animateFloatAsState(if (total > 0) delivered.toFloat() / total else 0f, Motion.settle(), label = "routeProgress")
            if (frac > 0.001f) {
              Box(Modifier.fillMaxWidth(frac).height(6.dp).clip(RoundedCornerShape(3.dp)).background(StopGreen))
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
              if (legs.isNotEmpty()) Text("全程约 ${com.courier.helper.logic.fixed(legs.sum() / 1000, 1)} 公里", fontSize = 13.sp, color = inkSoft())
              if (noGeo > 0) {
                if (legs.isNotEmpty()) Text(" · ", fontSize = 13.sp, color = inkSoft())
                Text(
                    "$noGeo 件未定位 ›",
                    fontSize = 13.sp,
                    color = tone(Tone.WARN).fg,
                    fontWeight = if (outdoor()) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.touchTarget().clip(RoundedCornerShape(8.dp)).background(tone(Tone.WARN).bg).clickable { onNoGeo() }.padding(horizontal = 8.dp, vertical = 6.dp))
              }
            }
            if (planning) InfiniteProgressIndicator(color = MiuixTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
            if (!glass) Row(
                Modifier.touchTarget()
                    .clip(RoundedCornerShape(20.dp))
                    .background(softFill())
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { showModes = true }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                  SwapIcon(modeIcon(mode), "出行方式", size = 16.dp, tint = MiuixTheme.colorScheme.onSurface, accent = brand())
                  Text(" ${mode.label}", fontSize = 13.sp)
                }
          }
          // 撤销条：送达后从上方展开，8 秒后收起
          androidx.compose.animation.AnimatedVisibility(
              visible = undo.isNotEmpty(),
              enter = androidx.compose.animation.expandVertically(Motion.standard()) + androidx.compose.animation.fadeIn(Motion.standard()),
              exit = androidx.compose.animation.shrinkVertically(Motion.standard()) + androidx.compose.animation.fadeOut(Motion.standard())) {
                  Row(
                      Modifier.fillMaxWidth().tonePanel(Tone.OK, RoundedCornerShape(12.dp)).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                      verticalAlignment = Alignment.CenterVertically) {
                        Text("已送达 ${lastUndoCount} 件", color = tonePanelColors(Tone.OK).fg, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        top.yukonga.miuix.kmp.basic.TextButton(
                            text = "撤销",
                            onClick = {
                              val ids = undo
                              undo = emptyList()
                              scope.launch {
                                app.db.inTransaction { ids.forEach { dao.undoDelivered(it) } }
                                ids.forEach { app.core.verifyLater(it) }
                                pf.toast("已撤销送达 ${ids.size} 件")
                              }
                            })
                      }
                          }
        }
      },
      sheetContent = {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().overScrollVertical(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            overscrollEffect = null) {
              itemsIndexed(pending, key = { _, s -> s.first.id }) { pi, st ->
                // 送达后：这一站淡出，下一站平滑升为当前站
                Column(
                    Modifier.animateItem(fadeInSpec = androidx.compose.animation.core.tween(220), placementSpec = Motion.itemPlacement, fadeOutSpec = androidx.compose.animation.core.tween(160))
                        .animateContentSize(Motion.standard())) {
                when {
                  pi == 0 ->
                      CurrentStopCard(
                          index = pi + 1,
                          stop = st,
                          // 按实时位置估算（直线 × 1.3）；没有实时位置时用规划时的数据
                          meters = live?.let { LiveRoute.remaining(it, st.point, null, null, null, mode).first } ?: legs.firstOrNull().takeIf { located },
                          minutes =
                              live?.let { LiveRoute.remaining(it, st.point, null, null, null, mode).second.toLong().coerceAtLeast(1) }
                                  ?: etas.firstOrNull()?.takeIf { located }?.let { ((it - com.courier.helper.data.nowMillis()) / 60_000).coerceAtLeast(1) },
                          onClick = { safe.navigate(Routes.detail(st.first.id)) },
                          onCall = { call(st) },
                          onNavigate = { pf.navigateTo(st.point, st.first.address, mode) },
                          onDeliver = { deliver(st) })
                  else -> {
                    if (pi == 1) Caption("接下来", Modifier.padding(top = 10.dp, bottom = 2.dp), color = inkSoft())
                    val step = (etas.getOrNull(pi) ?: 0L) - (etas.getOrNull(pi - 1) ?: 0L)
                    NextStopRow(pi + 1, st, if (etas.size > pi) "+${(step / 60_000).coerceAtLeast(1)} 分" else null) { safe.navigate(Routes.detail(st.first.id)) }
                  }
                }
                }
              }
              if (all != null && pending.isEmpty() && stops.isNotEmpty()) {
                item(key = "done") { Text("全部送完了 🎉", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 16.dp)) }
              }
              if (all != null && stops.isEmpty()) {
                item { Caption("没有已定位的快件", Modifier.padding(32.dp)) }
              }
            }
      },
  )

  val signStop = stops.firstOrNull { it.first.id == signStopId }
  SignOffDialog(
      show = showSign,
      parcels = signStop?.parcels?.filter { it.pending }.orEmpty(),
      // 实时位置到这一站的直线距离；没拿到位置时为空，签收页会提醒仔细核对
      distance = here?.let { s -> signStop?.point?.let { RoutePlanner.haversine(s, it) } },
      onDismiss = { showSign = false }) { t, n ->
        signType = t
        signNote = n
        showSign = false
        takeSignPhoto()
      }

  TravelModeDialog(showModes, mode, onPick = {
    showModes = false
    mode = it
    app.prefs.travelMode = it
  }, onDismiss = { showModes = false })

  top.yukonga.miuix.kmp.window.WindowDialog(show = pickPhone != null, title = "拨打哪位收件人", onDismissRequest = { pickPhone = null }) {
    Column {
      pickPhone?.parcels?.filter { AddressParser.isDialable(it.phone) }?.distinctBy { it.phone }?.forEach { p ->
        Text(
            "${p.name.ifBlank { "未填姓名" }}  ${AddressParser.maskPhone(p.phone)}",
            fontSize = 17.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { pickPhone = null; pf.dial(p.phone) }.padding(14.dp))
      }
    }
  }
}

/** 当前站：大卡片，电话 / 高德导航 / 送达 N 件 */
@Composable
private fun CurrentStopCard(
    index: Int,
    stop: Stop,
    meters: Double?,
    minutes: Long?,
    onClick: () -> Unit,
    onCall: () -> Unit,
    onNavigate: () -> Unit,
    onDeliver: () -> Unit,
) {
  val dark = isDark()
  Column(
      Modifier.fillMaxWidth()
          .pressClick(scaleDown = 0.985f, onClick = onClick)
          .then(
              if (glassMode())
                  Modifier.glassSurface(GlassKind.LENS, 22.dp).border(1.5.dp, MiuixTheme.colorScheme.primary.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
              else Modifier.clip(RoundedCornerShape(18.dp)).background(if (dark) Color(0xFF1E2532) else Color(0xFFF2F5FB)))
          .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Box(Modifier.size(36.dp).clip(CircleShape).background(if (dark) Color(0xFF2F5BA8) else Navy), contentAlignment = Alignment.Center) {
            Text("$index", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
          }
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                listOfNotNull("当前站", meters?.let { "${com.courier.helper.logic.fixed(it / 1000, 1)} 公里" }, minutes?.let { "约 $it 分钟" }).joinToString(" · "),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = toneInk(Tone.INFO))
            Text(addressTitle(stop.first.address), fontSize = 21.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
            Text(
                listOfNotNull(stop.parcels.joinToString("、") { it.name.ifBlank { "未填姓名" } }, com.courier.helper.logic.Verifier.districtOf(stop.first.address))
                    .joinToString(" · "),
                fontSize = 14.sp,
                color = inkSoft())
            stop.parcels.firstNotNullOfOrNull { it.remark.takeIf { r -> r.isNotBlank() } }?.let {
              ToneChip("备注：$it", Tone.INFO, icon = Ic.Note, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
            }
          }
          if (stop.parcels.size > 1) {
            Text(
                "${stop.parcels.size} 单",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(TagOrange).padding(horizontal = 8.dp, vertical = 2.dp))
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Box(
              Modifier.size(52.dp)
                  .pressClick(scaleDown = 0.92f, onClick = onCall)
                  .cardSurface(radius = 14.dp, glassRadius = 26.dp, glass = GlassKind.THIN),
              contentAlignment = Alignment.Center) {
                CIcon(Ic.Phone, "拨打电话", size = 22.dp, tint = MiuixTheme.colorScheme.onSurface, accent = StopGreen)
              }
          PrimaryButton("高德导航", onNavigate, Modifier.weight(1f), icon = Ic.Navigate)
          PrimaryButton("送达 ${stop.pendingCount} 件", onDeliver, Modifier.weight(1f), icon = Ic.Delivered, color = StopGreen)
        }
      }
}

/** 「接下来」与已送达的站点行 */
@Composable
private fun NextStopRow(index: Int, stop: Stop, step: String?, onClick: () -> Unit) {
  val muted = stop.delivered
  val allDelivered = stop.parcels.all { it.delivered }
  Row(
      Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(if (muted) Color(0xFFBFC5CC) else StopGreen),
            contentAlignment = Alignment.Center) {
              if (allDelivered) CIcon(Ic.Check, "已送达", size = 16.dp, tint = Color.White, strokeWidth = 2.6f)
              else Text("$index", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        Column(Modifier.weight(1f)) {
          Text(
              addressTitle(stop.first.address),
              fontSize = 16.sp,
              fontWeight = FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              color = if (muted) inkSoft() else MiuixTheme.colorScheme.onSurface)
          val sub =
              when {
                muted && stop.exceptionCount > 0 -> "异常：${stop.parcels.firstNotNullOfOrNull { it.exception }}"
                else -> stop.parcels.joinToString("、") { it.name.ifBlank { "未填姓名" } }
              }
          Text(sub, fontSize = 13.sp, color = if (muted && stop.exceptionCount > 0) toneInk(Tone.WARN) else inkSoft(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (stop.parcels.size > 1) {
          Text(
              "${stop.parcels.size} 单",
              color = Color.White,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (muted) Color(0xFFBFC5CC) else TagOrange).padding(horizontal = 6.dp, vertical = 1.dp))
        }
        if (step != null) Text(step, fontSize = 13.sp, color = inkSoft())
      }
}

