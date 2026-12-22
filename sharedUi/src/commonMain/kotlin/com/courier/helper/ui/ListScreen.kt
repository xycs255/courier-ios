package com.courier.helper.ui

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.lifecycle.repeatOnLifecycle
import com.courier.helper.logic.Weather
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.courier.helper.Routes
import com.courier.helper.data.Parcel
import com.courier.helper.logic.AddressParser
import com.courier.helper.logic.Carrier
import com.courier.helper.logic.Dates
import com.courier.helper.logic.HomeFilter
import com.courier.helper.logic.HomeModel
import com.courier.helper.logic.HomeRow
import com.courier.helper.logic.Problem
import com.courier.helper.logic.Report
import com.courier.helper.logic.Verifier
import com.courier.helper.ui.theme.Amber
import com.courier.helper.ui.theme.Green
import com.courier.helper.ui.theme.Red
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import com.courier.helper.ui.icons.CIcon
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import androidx.lifecycle.compose.currentStateAsState
import com.courier.helper.ui.icons.Ic
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable private fun dark() = isDark()

/** 选中态的深色块（深色模式下反转为浅色块） */
@Composable private fun selBg(): Color = if (dark()) Color(0xFFE8EAED) else Ink

@Composable private fun selFg(): Color = if (dark()) Ink else Color.White


@Composable private fun navyBadge(): Color = if (dark()) Color(0xFF3B7BF0) else Navy

private fun hm(ms: Long?) = ms?.let { Dates.hm(it) }.orEmpty()

private fun dayTitle(date: String): String = Dates.chineseDate(date)

/**
 * 首页（按样稿）：日期 + 件数标题，进度卡，按派送顺序的站点列表（同地址合并、下一站突出、
 * 只给问题件打标签），底部固定操作栏（上传面单 / 扫码登记 / 路径规划），搜索收进右上角图标。
 */
@Composable
fun ListScreen(
    nav: NavController,
    /** 大屏两栏：右栏正在看的那一件（高亮），0 表示没有 */
    selectedId: Long = 0L,
    /** 大屏两栏：点卡片在右栏打开，而不是跳到详情页 */
    onOpen: ((Long) -> Unit)? = null,
) {
  val safe = rememberSafeNav(nav)
  val app = services()
  val pf = platform()
  val cb = androidx.compose.ui.platform.LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  val dao = app.db.parcels()

  var date by rememberSaveable { mutableStateOf(Dates.day(1)) }
  // 打开时：今天还有没送完的就显示今天（派送中），否则显示明天（登记）
  var dayDecided by rememberSaveable { mutableStateOf(false) }
  androidx.compose.runtime.LaunchedEffect(Unit) {
    if (!dayDecided) {
      dayDecided = true
      if (dao.pendingByDate(Dates.day(0)).isNotEmpty()) date = Dates.day(0)
    }
  }
  val quickDays = listOf(Dates.day(0), Dates.day(1), Dates.day(2))
  val list by remember(date) { dao.observeByDate(date) }.collectAsState(initial = emptyList())
  val counts by remember(quickDays) { dao.observeCounts(quickDays) }.collectAsState(initial = emptyList())
  var filter by rememberSaveable { mutableStateOf(HomeFilter.ALL) }
  var deliveredExpanded by rememberSaveable { mutableStateOf(false) }

  var searching by rememberSaveable { mutableStateOf(false) }
  var query by rememberSaveable { mutableStateOf("") }
  val results by remember(query) { dao.search("%${query.trim()}%") }.collectAsState(initial = emptyList())
  // 首页搜索也搜网点查询里的网点（导入了网点表才有）
  val outletCount by remember { app.db.outlets().observeCount() }.collectAsState(initial = 0)
  val outletHits = rememberOutletSearch(if (outletCount > 0) query else "")

  var crashLog by remember { mutableStateOf(app.readCrashLog()) }
  var showCrash by remember { mutableStateOf(false) }
  var showMore by remember { mutableStateOf(false) }
  // 头像上的称呼：从「我的」改完回来要更新
  val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  val myName = remember(lifecycleState) { app.prefs.courierName }
  var showExport by remember { mutableStateOf(false) }
  var showDates by remember { mutableStateOf(false) }
  var confirmMove by remember { mutableStateOf(false) }
  // 本机一件都没有、却有自动备份：可能是数据库损坏被重建或误清空，提示恢复
  val total by remember { dao.observeTotal() }.collectAsState(initial = -1)
  var rescue by remember { mutableStateOf<com.courier.helper.data.SnapshotInfo?>(null) }
  var showRescue by remember { mutableStateOf(false) }
  androidx.compose.runtime.LaunchedEffect(total) {
    rescue =
        if (total == 0) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.core.backup.rescueCandidate() }
        else null
  }

  val summary = HomeModel.summary(list, app.prefs.travelMode, com.courier.helper.data.nowMillis())
  val rows = HomeModel.rows(list, filter, deliveredExpanded, ::hm)
  val moveTo = if (date < Dates.day(0)) Dates.day(0) else Dates.day(1)
  val leftover = list.count { !it.delivered }
  // 一键改约的提示：过去的日子随时显示；今天到傍晚、或剩下的都是异常件时才显示（平时放在「更多」里）
  val showLeftover =
      leftover > 0 &&
          (date < Dates.day(0) ||
              (date == Dates.day(0) &&
                  (Dates.hourNow() >= 17 || list.none { it.pending })))

  fun open(p: Parcel) {
    if (onOpen != null) onOpen(p.id) else safe.navigate(Routes.detail(p.id))
  }

  // 大屏两栏：右栏默认显示下一站；正在看的那件不在当前清单里（换了日期、被删）时换成下一站
  if (onOpen != null) {
    val firstId =
        rows.firstNotNullOfOrNull {
          when (it) {
            is HomeRow.StopRow -> it.stop.first.id
            is HomeRow.ProblemRow -> it.parcel.id
            else -> null
          }
        } ?: list.firstOrNull()?.id
    androidx.compose.runtime.LaunchedEffect(firstId, date, list.isEmpty()) {
      if (firstId != null && (selectedId == 0L || list.none { it.id == selectedId })) onOpen(firstId)
    }
  }
  fun isSelected(ids: List<Long>) = selectedId != 0L && selectedId in ids

  // 搜索中按返回：退出搜索，而不是退出 APP
  @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
  androidx.compose.ui.backhandler.BackHandler(enabled = searching) {
    searching = false
    query = ""
  }

  // 首页列表作为背景采样：底栏模糊 / 液态玻璃用
  val homeBackdrop = top.yukonga.miuix.kmp.blur.rememberLayerBackdrop()
  // 液态玻璃：模糊地图壁纸单独记录，卡片透出壁纸
  val wallpaper = top.yukonga.miuix.kmp.blur.rememberLayerBackdrop()
  val ui = LocalUiSettings.current
  val glass = glassMode()
  val sampling = effectsSupported() && (ui.blur || ui.liquidGlass)
  // 液态玻璃：列表往上滑时底栏缩成小胶囊，往下滑展开
  var dockCollapsed by remember { mutableStateOf(false) }
  val dockScroll = remember {
    object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
      override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
        if (available.y < -6f) dockCollapsed = true else if (available.y > 6f) dockCollapsed = false
        return androidx.compose.ui.geometry.Offset.Zero
      }
    }
  }
  // ---------- 顶部固定 + 天气（样稿 ㊻–㊿） ----------
  val listState = androidx.compose.foundation.lazy.rememberLazyListState()
  val collapseAt = with(androidx.compose.ui.platform.LocalDensity.current) { 80.dp.toPx() }
  val topSlop = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.toPx() }
  var collapsed by rememberSaveable { mutableStateOf(false) }
  // 最近一次手指往下拉（看上面的内容）：只有这时滑到顶才展开，避免收起后列表变短被系统拉回顶部又展开、来回跳
  var pullingDown by remember { mutableStateOf(false) }
  val headerScroll = remember {
    object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
      override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
        if (available.y > 1f) pullingDown = true else if (available.y < -1f) pullingDown = false
        return androidx.compose.ui.geometry.Offset.Zero
      }
    }
  }
  androidx.compose.runtime.LaunchedEffect(listState) {
    androidx.compose.runtime.snapshotFlow { Triple(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, pullingDown) }
        .collect { (i, off, down) ->
          if (i > 0 || off > collapseAt) collapsed = true
          else if (i == 0 && off <= topSlop && down) collapsed = false
        }
  }
  // 换日期、搜索：回到顶部，顶部展开
  androidx.compose.runtime.LaunchedEffect(date, searching) {
    collapsed = false
    listState.scrollToItem(0)
  }
  var showWeather by remember { mutableStateOf(false) }
  val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  androidx.compose.runtime.LaunchedEffect(Unit) {
    if (!app.weather.auto) return@LaunchedEffect
    lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { app.weather.refresh() }
  }
  val wxReport = app.weather.report
  val wx =
      if (ui.weather && app.prefs.amapKey.isNotBlank() && !searching && Weather.fresh(wxReport, com.courier.helper.data.nowMillis())) Weather.view(wxReport!!, date, Dates.day(0))
      else null
  // 户外高对比不画背景
  val sky = wx?.kind?.takeIf { !outdoor() }
  val motion = ui.weatherMotion && systemAllowsMotion()

  Scaffold(
      bottomBar = {
        BottomDock(
            collapsed = glass && dockCollapsed && !searching,
            backdrop = if (sampling) homeBackdrop else null,
            onUpload = { safe.navigate(Routes.register(date = date, upload = true)) },
            onScan = { safe.navigate(Routes.register(date = date, scan = true)) },
            onRoute = { if (list.none { it.located }) pf.toast("没有已定位的快件") else safe.navigate(Routes.route(date)) })
      },
  ) { pad ->
    Box(
        Modifier.fillMaxSize()
            .then(if (sampling) Modifier.layerBackdrop(homeBackdrop) else Modifier)
            .background(MiuixTheme.colorScheme.surface)) {
    if (glass) Box(Modifier.fillMaxSize().layerBackdrop(wallpaper)) { MapWallpaper() }
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassBackdrop provides if (glass) wallpaper else null) {
    Column(Modifier.fillMaxSize()) {
      // ---------- 顶部：固定在最上面，不随列表滚走；往上滑收成一行（样稿 ㊻ ㊼） ----------
      Box(Modifier.fillMaxWidth()) {
        if (sky != null)
            WeatherSky(
                sky,
                bottom = if (glass) Color.Transparent else MiuixTheme.colorScheme.surface,
                animate = motion,
                sparse = collapsed,
                modifier = Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
          // 右上角：搜索、清单、我的（展开、收起共用）
          val actions: @Composable () -> Unit = {
            Row(
                if (glass) Modifier.glassSurface(GlassKind.REGULAR, 26.dp).padding(horizontal = 2.dp, vertical = 2.dp) else Modifier,
                verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { searching = true }) { CIcon(Ic.Search, "搜索", size = 24.dp, tint = MiuixTheme.colorScheme.onBackground, accent = MiuixTheme.colorScheme.primary) }
            // 当天清单：导出、未送达改约
            IconButton(onClick = { showMore = true }) {
              CIcon(Ic.Checklist, "清单", size = 24.dp, tint = MiuixTheme.colorScheme.onBackground, accent = MiuixTheme.colorScheme.primary)
            }
            // 我的：设置和配置都在这里
            // 地图服务没配好：头像上一个小红点（不再在列表顶部占一整条，样稿 ㉔）
            val needSetup = app.prefs.amapKey.isBlank()
            Box(
                Modifier.padding(start = 4.dp, end = if (glass) 4.dp else 8.dp)
                    .touchTarget()
                    .pressClick(scaleDown = 0.9f) { safe.navigate(Routes.ME) }
                    .semantics {
                      contentDescription = "我的"
                      if (needSetup) stateDescription = "地图服务未配置"
                    }) {
                  Avatar(myName, 40.dp)
                  if (needSetup)
                      Box(Modifier.align(Alignment.TopEnd).size(11.dp).clip(CircleShape).background(MiuixTheme.colorScheme.background).padding(2.dp).clip(CircleShape).background(Color(0xFFF04438)))
                }
            }
          }
          AnimatedContent(
              if (searching) 2 else if (collapsed) 1 else 0,
              transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
              label = "header") { mode ->
            when (mode) {
              2 ->
                  Row(Modifier.statusBarsPadding().padding(start = 12.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        label = if (outletCount > 0) "搜索快件或网点" else "搜索运单号 / 姓名 / 电话 / 地址",
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        leadingIcon = { CIcon(Ic.Search, null, size = 20.dp, tint = inkSoft(), modifier = Modifier.padding(start = 14.dp, end = 6.dp)) },
                        trailingIcon = {
                          if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { CIcon(Ic.Close, "清除", size = 20.dp, tint = inkSoft()) }
                        })
                    TextButton(
                        text = "取消",
                        onClick = {
                          searching = false
                          query = ""
                        })
                  }
              1 ->
                  Row(Modifier.statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${Dates.label(date)} · ${list.size} 件",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onBackground,
                        maxLines = 1)
                    wx?.let { WeatherPill(it, compact = true, onClick = { showWeather = true }, modifier = Modifier.padding(start = 10.dp)) }
                    Spacer(Modifier.weight(1f))
                    actions()
                  }
              else ->
                  Column {
                    Row(Modifier.statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 20.dp), verticalAlignment = Alignment.Bottom) {
                      Column(Modifier.weight(1f)) {
                        // 切换日期：标题淡入；件数变化：数字上下滚动
                        AnimatedContent(date, transitionSpec = { fadeIn(Motion.standard()) togetherWith fadeOut(tween(120)) }, label = "day") { d ->
                          Column {
                            Text(
                                dayTitle(d),
                                fontSize = 14.sp,
                                color = if (glass) MiuixTheme.colorScheme.onBackground else inkSoft(),
                                modifier = if (glass) Modifier.padding(bottom = 4.dp).glassSurface(GlassKind.THIN, 14.dp).padding(horizontal = 10.dp, vertical = 3.dp) else Modifier)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                              Text("${Dates.label(d)} · ", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onBackground)
                              AnimatedCount(list.size) { n -> Text("$n", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onBackground) }
                              Text(" 件", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onBackground)
                            }
                          }
                        }
                      }
                      actions()
                    }
                    wx?.let { v ->
                      // 天气和提示一行放不下时，提示换到下一行（不截断）
                      androidx.compose.foundation.layout.FlowRow(
                          Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
                          horizontalArrangement = Arrangement.spacedBy(6.dp),
                          verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            WeatherPill(v, compact = false, onClick = { showWeather = true })
                            v.hint?.let { WeatherHintChip(it, onClick = { showWeather = true }) }
                          }
                    }
                    // 天气没取到（仅 iOS 打开）：把原因亮出来，不然只看到「没有天气」，分不清是 Key、网络还是定位
                    val wxErr = app.weather.error
                    if (wx == null && app.weather.showFailureOnHome && wxErr != null && !app.weather.loading && ui.weather && app.prefs.amapKey.isNotBlank() && !searching) {
                      WeatherErrorChip(
                          wxErr,
                          onClick = { scope.launch { app.weather.refresh(force = true) } },
                          modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp))
                    }
                  }
            }
          }
          // ---------- 日期切换（带件数） ----------
          if (!searching) {
            Box(Modifier.padding(top = if (collapsed) 6.dp else 12.dp)) {
              Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                quickDays.forEach { d ->
                  val n = counts.firstOrNull { it.deliveryDate == d }?.n ?: 0
                  DayChip("${Dates.label(d)}${if (n > 0) " · $n" else ""}", selected = d == date) { date = d }
                }
                // 选了其他日期：日历按钮显示为选中（玻璃模式用蓝玻璃白图标，一眼看得出）
                val other = date !in quickDays
                val calBlue by androidx.compose.animation.core.animateFloatAsState(if (other) 0.92f else 0f, Motion.standard(), label = "calBlue")
                Box(
                    Modifier.touchTarget()
                        .size(42.dp)
                        .then(
                            if (glass) Modifier.glassSurface(GlassKind.THIN, 21.dp).background(Color(0xFF1F5FD6).copy(alpha = calBlue), CircleShape)
                            else Modifier.clip(CircleShape).background(if (other) selBg() else MiuixTheme.colorScheme.surfaceContainer))
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) { showDates = true }
                        .semantics { selected = other },
                    contentAlignment = Alignment.Center) {
                      val fg = if (other) (if (glass) Color.White else selFg()) else inkSoft()
                      CIcon(Ic.Calendar, "选择日期", size = 20.dp, tint = fg, accent = if (other) fg else MiuixTheme.colorScheme.primary)
                    }
              }
            }
          }
        }
      }
    Box(Modifier.fillMaxWidth().weight(1f)) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().nestedScroll(headerScroll).then(if (glass) Modifier.nestedScroll(dockScroll) else Modifier).overScrollVertical(),
        state = listState,
        contentPadding = PaddingValues(top = 4.dp, bottom = pad.calculateBottomPadding() + 16.dp),
        overscrollEffect = null,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (searching) {
            val hasOutlets = outletCount > 0
            item(key = "search-count") {
              Caption(
                  if (query.isBlank()) (if (hasOutlets) "输入运单号、姓名、电话后四位、地址，或网点代码 / 名称" else "输入运单号、姓名、电话后四位或地址")
                  else if (results.isEmpty() && outletHits.second > 0) "没有匹配的快件"
                  else "找到 ${results.size} 件（所有日期）",
                  Modifier.padding(horizontal = 20.dp))
            }
            if (query.isNotBlank())
                items(results, key = { "s-${it.id}" }) { p -> Box(Modifier.animateItem(placementSpec = Motion.itemPlacement)) { SimpleParcelRow(p, showDate = true) { open(p) } } }
            // 网点查询里的网点：搜代码、名称、片区、人名都行，点了直接看网点详情
            if (query.isNotBlank() && outletHits.second > 0) {
              item(key = "search-outlets") {
                Column(Modifier.animateItem(placementSpec = Motion.itemPlacement)) {
                  Caption("网点 · ${outletHits.second} 个", Modifier.padding(start = 20.dp, top = 8.dp, bottom = 6.dp))
                  Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().cardSurface(radius = 16.dp, glassRadius = 20.dp)) {
                    outletHits.first.forEachIndexed { i, o ->
                      if (i > 0) ThinDivider()
                      OutletItem(o, query) { openOutlet(safe, app, o.code) }
                    }
                    if (outletHits.second > outletHits.first.size) {
                      ThinDivider()
                      LinkRow("在网点查询里看全部 ${outletHits.second} 个", null, color = brand()) { safe.navigate(Routes.outlets(query.trim())) }
                    }
                  }
                }
              }
            }
            return@LazyColumn
          }

          // ---------- 提示 ----------
          if (crashLog != null) item(key = "crash") { Notice("上次运行时闪退了，点此查看并复制错误信息 ›", Tone.DANGER) { showCrash = true } }
          rescue?.let { sn ->
            item(key = "rescue") {
              Notice("本机没有快件，发现 ${Dates.monthDayHm(sn.savedAt)} 的自动备份（${sn.count} 件），点此恢复 ›", Tone.INFO) {
                showRescue = true
              }
            }
          }

          // ---------- 进度卡 ----------
          item(key = "progress") {
            ProgressCard(
                delivered = summary.delivered,
                total = summary.total,
                finish = summary.finishAt?.let(::hm),
                km = summary.remainingMeters / 1000,
                pending = summary.pending,
                attention = summary.attention,
                filter = filter,
                onFilter = { f -> filter = if (filter == f) HomeFilter.ALL else f })
          }
          if (showLeftover) {
            item(key = "leftover") { Notice("还有 $leftover 件未送达，一键改约到${Dates.label(moveTo)} ›", Tone.INFO) { confirmMove = true } }
          }

          item(key = "section") {
            Caption(
                when (filter) {
                  HomeFilter.ALL, HomeFilter.PENDING ->
                      when {
                        list.isEmpty() || summary.pending > 0 -> "待派送 · 按派送顺序（同地址合并）"
                        leftover > 0 -> "待派送的都送完了，还有 $leftover 件异常待处理"
                        else -> "${Dates.label(date)}的件全部送完了 🎉"
                      }
                  HomeFilter.ATTENTION -> "待处理 · 异常、未定位、核对有问题"
                  HomeFilter.DELIVERED -> "已送达"
                },
                Modifier.padding(start = 20.dp, top = 6.dp))
          }
          if (rows.isEmpty()) {
            item(key = "empty") {
              Caption(if (list.isEmpty()) "${Dates.label(date)}还没有登记的快件，点下方「扫码登记」开始" else "没有符合筛选的快件", Modifier.fillMaxWidth().padding(32.dp))
            }
          }
          items(rows, key = { it.key }) { r ->
            // 送达、筛选、展开已送达时：卡片淡入淡出、其余卡片平滑挪位
            Box(Modifier.animateItem(fadeInSpec = tween(220), placementSpec = Motion.itemPlacement, fadeOutSpec = tween(160))) {
            when (r) {
              is HomeRow.StopRow ->
                  StopCard(r, selected = isSelected(r.stop.parcels.map { it.id }), onClick = { open(r.stop.first) }, onNavigate = { pf.navigateTo(r.stop.point, r.stop.first.address, app.prefs.travelMode) })
              is HomeRow.ProblemRow -> ProblemCard(r.parcel, r.problem, selected = isSelected(listOf(r.parcel.id))) { open(r.parcel) }
              is HomeRow.DeliveredHeader ->
                  Row(
                      Modifier.fillMaxWidth().clickable { deliveredExpanded = !deliveredExpanded }.padding(horizontal = 20.dp, vertical = 10.dp),
                      verticalAlignment = Alignment.CenterVertically) {
                        Text("已送达 ${r.count} 件", fontSize = 15.sp, color = inkSoft(), modifier = Modifier.weight(1f))
                        Text(if (r.expanded) "收起" else "展开", fontSize = 15.sp, color = toneInk(Tone.INFO))
                      }
              is HomeRow.DeliveredRow -> SimpleParcelRow(r.parcel, showDate = false) { open(r.parcel) }
            }
            }
          }
        }
    // 收起时顶部下面一条淡阴影，把列表和顶部分开
    if (collapsed && !glass)
        Box(Modifier.fillMaxWidth().height(8.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black.copy(alpha = if (isDark()) 0.35f else 0.08f), Color.Transparent))))
    }
    }
    }
    }
  }

  WeatherSheet(show = showWeather, report = app.weather.report, view = wx, date = date, onDismiss = { showWeather = false })

  // ---------- 对话框 ----------
  WindowDialog(show = showMore, title = "${Dates.label(date)} · ${list.size} 件", onDismissRequest = { showMore = false }) {
    Column {
      MenuItem("导出${Dates.label(date)}的派件清单") {
        showMore = false
        if (list.isEmpty()) pf.toast("${Dates.label(date)}没有快件") else showExport = true
      }
      if (date <= Dates.day(0) && leftover > 0) {
        MenuItem("未送达的 $leftover 件改约到${Dates.label(moveTo)}") {
          showMore = false
          confirmMove = true
        }
      }
      // 阳光下看不清：一键开关户外高对比（以前要进「我的 → 主题设置」）
      val ui = LocalUiSettings.current
      val updateUi = LocalUpdateUi.current
      MenuItem(if (ui.outdoor) "关闭户外高对比" else "打开户外高对比（阳光下更清楚）") {
        showMore = false
        updateUi { it.copy(outdoor = !it.outdoor) }
      }
      TextButton(text = "取消", onClick = { showMore = false }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    }
  }

  WindowDialog(
      show = showRescue,
      title = "从自动备份恢复",
      summary = "恢复 ${rescue?.count ?: 0} 件快件的文字信息和定位（自动备份不含面单照片）。",
      onDismissRequest = { showRescue = false }) {
        Row {
          TextButton(text = "取消", onClick = { showRescue = false }, modifier = Modifier.weight(1f))
          Spacer(Modifier.width(12.dp))
          TextButton(
              text = "恢复",
              onClick = {
                showRescue = false
                val sn = rescue ?: return@TextButton
                scope.launch {
                  runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.core.backup.restoreSnapshot(sn.file) } }
                      .onSuccess {
                        app.core.verifyRestored()
                        pf.toast("已恢复 ${it.added} 件")
                      }
                      .onFailure { pf.toast("恢复失败：${it.message}") }
                }
              },
              modifier = Modifier.weight(1f),
              colors = ButtonDefaults.textButtonColorsPrimary())
        }
      }

  WindowDialog(show = showDates, title = "选择日期", onDismissRequest = { showDates = false }) {
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
      (-3..6).map { Dates.day(it) }.forEach { d ->
        MenuItem(Dates.label(d).let { l -> if (l.contains('-')) dayTitle(d) else "$l  ${dayTitle(d)}" }, selected = d == date) {
          date = d
          showDates = false
        }
      }
    }
  }

  WindowDialog(
      show = confirmMove,
      title = "改约到${Dates.label(moveTo)}",
      summary = "把${Dates.label(date)}未送达的 $leftover 件（含异常件）改到${Dates.label(moveTo)}派送，备注会记录原日期。",
      onDismissRequest = { confirmMove = false }) {
        Row {
          TextButton(text = "取消", onClick = { confirmMove = false }, modifier = Modifier.weight(1f))
          Spacer(Modifier.width(12.dp))
          TextButton(
              text = "改约",
              onClick = {
                confirmMove = false
                val items = list.filter { !it.delivered }
                scope.launch {
                  items.forEach { p ->
                    dao.reschedule(p.id, moveTo, rescheduleRemark(p.remark, p.deliveryDate))
                    app.core.verifyLater(p.id)
                  }
                  pf.toast("已改约 ${items.size} 件到 $moveTo")
                }
              },
              modifier = Modifier.weight(1f),
              colors = ButtonDefaults.textButtonColorsPrimary())
        }
      }

  WindowDialog(
      show = showExport,
      title = "导出${Dates.label(date)}的派件清单",
      summary = "共 ${list.size} 件。清单含收件人信息，请只发给网点内部人员。",
      onDismissRequest = { showExport = false }) {
        Column {
          Button(
              onClick = {
                showExport = false
                pf.shareText("派件清单 $date", Report.text(date, list))
              },
              modifier = Modifier.fillMaxWidth(),
              colors = ButtonDefaults.buttonColorsPrimary()) {
                Text("分享文字清单（电话已打码）", color = MiuixTheme.colorScheme.onPrimary)
              }
          Button(
              onClick = {
                showExport = false
                pf.shareFile("派件清单-$date.csv", "text/csv", Report.csv(list))
              },
              modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Text("导出 Excel 表格（CSV，完整信息）")
              }
          TextButton(text = "取消", onClick = { showExport = false }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
        }
      }

  WindowDialog(show = showCrash, title = "错误信息", onDismissRequest = { showCrash = false }) {
    val log = crashLog.orEmpty()
    Column {
      Text(log, fontSize = 11.sp, modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()))
      Row(Modifier.padding(top = 16.dp)) {
        TextButton(
            text = "已处理，删除",
            onClick = {
              app.clearCrashLog()
              crashLog = null
              showCrash = false
            },
            modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        TextButton(
            text = "复制",
            onClick = {
              cb.setText(androidx.compose.ui.text.AnnotatedString(log))
              pf.toast("已复制，可直接粘贴发送")
            },
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.textButtonColorsPrimary())
      }
    }
  }
}

// ---------------- 组件 ----------------

@Composable
private fun DayChip(text: String, selected: Boolean, onClick: () -> Unit) {
  val bg by animateColorAsState(if (selected) selBg() else MiuixTheme.colorScheme.surfaceContainer, Motion.standard(), label = "chipBg")
  val fg by animateColorAsState(if (selected) selFg() else MiuixTheme.colorScheme.onSurfaceContainer, Motion.standard(), label = "chipFg")
  val glass = glassMode()
  // 玻璃模式：选中是深蓝底白字（以前只差一点亮度，看不出选了哪天）；
  // 玻璃种类固定，蓝色作为一层渐显的底色，切换日期时平滑过渡（以前换玻璃种类是跳变）
  val blueA by androidx.compose.animation.core.animateFloatAsState(if (selected) 0.92f else 0f, Motion.standard(), label = "chipBlue")
  val glassFg by animateColorAsState(if (selected) Color.White else MiuixTheme.colorScheme.onBackground, Motion.standard(), label = "chipGlassFg")
  Text(
      text,
      fontSize = 15.sp,
      fontWeight = if (selected) (if (glass) FontWeight.Bold else FontWeight.Medium) else FontWeight.Normal,
      color = if (glass) glassFg else fg,
      modifier =
          Modifier.touchTarget()
              .semantics { this.selected = selected }
              .pressClick(scaleDown = 0.94f, onClick = onClick)
              .then(
                  if (glass) Modifier.glassSurface(GlassKind.THIN, 21.dp).background(Color(0xFF1F5FD6).copy(alpha = blueA), RoundedCornerShape(21.dp))
                  else Modifier.clip(RoundedCornerShape(21.dp)).background(bg))
              .padding(horizontal = 16.dp, vertical = 10.dp))
}

@Composable
private fun Notice(text: String, t: Tone, onClick: () -> Unit) {
  val c = tonePanelColors(t)
  Text(
      text,
      color = if (glassMode()) toneInk(t) else c.fg,
      fontSize = 14.sp,
      fontWeight = if (outdoor()) FontWeight.Bold else FontWeight.Normal,
      modifier =
          Modifier.padding(horizontal = 12.dp)
              .fillMaxWidth()
              .pressClick(onClick = onClick)
              .then(if (glassMode()) Modifier.glassSurface(GlassKind.LENS, 18.dp) else Modifier.tonePanel(t, RoundedCornerShape(14.dp)))
              .padding(14.dp))
}

@Composable
private fun ProgressCard(
    delivered: Int,
    total: Int,
    finish: String?,
    km: Double,
    pending: Int,
    attention: Int,
    filter: HomeFilter,
    onFilter: (HomeFilter) -> Unit,
) {
  Column(
      Modifier.padding(horizontal = 12.dp)
          .fillMaxWidth()
          .cardSurface(radius = 18.dp, glassRadius = 26.dp, glass = GlassKind.REGULAR)
          .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
          Text("已送 ", fontSize = 15.sp, color = inkSoft())
          AnimatedCount(delivered) { n -> Text("$n", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface) }
          Text(" / $total", fontSize = 18.sp, color = inkSoft())
          Spacer(Modifier.weight(1f))
          if (finish != null) {
            Text("预计 ", fontSize = 14.sp, color = inkSoft())
            Text(finish, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)
            Text(" 送完 · ${com.courier.helper.logic.fixed(km, 1)} 公里", fontSize = 14.sp, color = inkSoft())
          }
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(softFill())) {
          // 进度条平滑增长
          val frac by animateFloatAsState(if (total > 0) delivered.toFloat() / total else 0f, Motion.settle(), label = "progress")
          if (frac > 0.001f) {
            Box(Modifier.fillMaxWidth(frac).height(8.dp).clip(RoundedCornerShape(4.dp)).background(MiuixTheme.colorScheme.primary))
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip("待派 $pending", Tone.INFO, filter == HomeFilter.PENDING) { onFilter(HomeFilter.PENDING) }
          FilterChip("待处理 $attention", Tone.DANGER, filter == HomeFilter.ATTENTION) { onFilter(HomeFilter.ATTENTION) }
          FilterChip("已送 $delivered", Tone.OK, filter == HomeFilter.DELIVERED) { onFilter(HomeFilter.DELIVERED) }
        }
      }
}

@Composable
private fun FilterChip(text: String, t: Tone, selected: Boolean, onClick: () -> Unit) {
  val c = tone(t)
  val o = outdoor()
  val d = isDark()
  // 选中：浅色用实色底白字；深色反过来用亮色底深字；户外（本来就是实色）用黑底白字
  val selBg = when { o -> Color.Black; d -> c.fg; else -> c.fg }
  val selFg = if (d && !o) c.bg else Color.White
  val b by animateColorAsState(if (selected) selBg else c.bg, Motion.standard(), label = "filterBg")
  val f by animateColorAsState(if (selected) selFg else c.fg, Motion.standard(), label = "filterFg")
  Text(
      text,
      color = f,
      fontSize = 13.sp,
      fontWeight = FontWeight.Medium,
      modifier =
          Modifier.touchTarget()
              .semantics { this.selected = selected }
              .pressClick(scaleDown = 0.94f, onClick = onClick)
              .clip(RoundedCornerShape(18.dp))
              .background(b)
              .padding(horizontal = 14.dp, vertical = 9.dp))
}

@Composable
private fun ProblemTag(p: Problem) {
  // 卡片上只放短标签，完整原因在详情页
  val place = p.tag.contains("定位") || p.tag.contains("道路") || p.tag.contains("区") || p.tag.contains("本市") || p.tag.contains("太远")
  ToneChip(p.tag, if (p.severe) Tone.DANGER else Tone.WARN, icon = if (place) Ic.Pin else Ic.Exception)
}

/** 卡片上的标签行：问题 + 备注 */
@Composable
private fun CardTags(problem: Problem?, parcels: List<Parcel>) {
  val hasRemark = parcels.any { it.remark.isNotBlank() }
  if (problem == null && !hasRemark) return
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 2.dp)) {
    problem?.let { ProblemTag(it) }
    if (hasRemark) ToneChip("备注", Tone.INFO, icon = Ic.Note)
  }
}

@Composable
private fun NumberBadge(text: String, bg: Color, fg: Color = Color.White) {
  Box(Modifier.size(36.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
    Text(text, color = fg, fontWeight = FontWeight.Bold, fontSize = 17.sp)
  }
}

/** 城区 · 收件人 · 备注 */
private fun stopSubtitle(ps: List<Parcel>): String {
  val district = Verifier.districtOf(ps.first().address)
  val names = ps.joinToString("、") { it.name.ifBlank { "未填姓名" } }
  // 备注改成卡片上的「备注」标签，详情页再看全文
  return listOfNotNull(district, names).joinToString(" · ")
}

@Composable
private fun StopCard(r: HomeRow.StopRow, onClick: () -> Unit, onNavigate: () -> Unit, selected: Boolean = false) {
  val primary = MiuixTheme.colorScheme.primary
  Row(
      Modifier.padding(horizontal = 12.dp)
          .fillMaxWidth()
          .pressClick(onClick = onClick)
          .then(
              if (glassMode())
                  Modifier.glassSurface(if (r.next) GlassKind.LENS else GlassKind.REGULAR, 22.dp)
                      .then(if (r.next) Modifier.border(1.5.dp, primary.copy(alpha = 0.6f), RoundedCornerShape(22.dp)) else Modifier)
              else
                  Modifier.clip(RoundedCornerShape(18.dp))
                      .then(if (r.next || selected) Modifier.border(2.dp, primary, RoundedCornerShape(18.dp)) else Modifier.outdoorOutline(RoundedCornerShape(18.dp)))
                      .background(MiuixTheme.colorScheme.surfaceContainer)
                      .then(if (selected) Modifier.background(primary.copy(alpha = 0.08f)) else Modifier))
          .padding(start = 12.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        NumberBadge("${r.number}", if (r.next) navyBadge() else StopGreen)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          if (r.next) Text("下一站", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = toneInk(Tone.INFO))
          Text(addressTitle(r.stop.first.address), fontSize = if (r.next) 20.sp else 18.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp, color = MiuixTheme.colorScheme.onSurface)
          Text(stopSubtitle(r.stop.parcels), fontSize = 14.sp, color = inkSoft(), maxLines = 2, overflow = TextOverflow.Ellipsis)
          CardTags(r.problem, r.stop.parcels)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
          if (r.stop.parcels.size > 1) {
            Text(
                "${r.stop.parcels.size} 单",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(TagOrange).padding(horizontal = 8.dp, vertical = 2.dp))
          }
          if (r.next) {
            Box(
                Modifier.size(44.dp).pressClick(scaleDown = 0.9f, onClick = onNavigate).then(if (glassMode()) Modifier.glassSurface(GlassKind.BLUE, 22.dp) else Modifier.clip(CircleShape).background(primary)),
                contentAlignment = Alignment.Center) {
              CIcon(Ic.Navigate, "导航到下一站", size = 20.dp, tint = Color.White)
            }
          }
        }
      }
}

@Composable
private fun ProblemCard(p: Parcel, problem: Problem, selected: Boolean = false, onClick: () -> Unit) {
  Row(
      Modifier.padding(horizontal = 12.dp)
          .fillMaxWidth()
          .pressClick(onClick = onClick)
          .then(if (glassMode()) Modifier.glassSurface(GlassKind.REGULAR, 22.dp) else Modifier.clip(RoundedCornerShape(18.dp)).then(if (selected) Modifier.border(2.dp, MiuixTheme.colorScheme.primary, RoundedCornerShape(18.dp)) else Modifier.outdoorOutline(RoundedCornerShape(18.dp))).background(MiuixTheme.colorScheme.surfaceContainer))
          .padding(start = 12.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        NumberBadge("!", tone(if (problem.severe) Tone.DANGER else Tone.WARN).bg, toneInk(if (problem.severe) Tone.DANGER else Tone.WARN).let { if (outdoor()) Color.White else it })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(addressTitle(p.address), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)
          Text(stopSubtitle(listOf(p)), fontSize = 14.sp, color = inkSoft(), maxLines = 1, overflow = TextOverflow.Ellipsis)
          CardTags(problem, listOf(p))
        }
      }
}

/** 搜索结果、已送达：一行一件 */
@Composable
private fun SimpleParcelRow(p: Parcel, showDate: Boolean, onClick: () -> Unit) {
  Column(
      Modifier.padding(horizontal = 12.dp)
          .fillMaxWidth()
          .pressClick(onClick = onClick)
          .cardSurface(radius = 16.dp, glassRadius = 20.dp, glass = GlassKind.REGULAR)
          .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(addressTitle(p.address), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
          when {
            p.delivered -> Text("已送达 ${hm(p.deliveredAt)}" + (p.signType?.let { " · $it" } ?: ""), fontSize = 13.sp, color = toneInk(Tone.OK))
            p.exception != null -> Text("异常", fontSize = 13.sp, color = toneInk(Tone.DANGER))
            else -> Text("待派送", fontSize = 13.sp, color = toneInk(Tone.WARN))
          }
        }
        Text(
            listOf(if (showDate) Dates.label(p.deliveryDate) else null, "${p.name.ifBlank { "未填姓名" }} ${AddressParser.maskPhone(p.phone)}".trim(), "${Carrier.of(p.waybillNo).label} ${p.waybillNo}")
                .filterNotNull()
                .joinToString(" · "),
            fontSize = 13.sp,
            color = inkSoft(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis)
      }
}

@Composable
private fun MenuItem(text: String, selected: Boolean = false, onClick: () -> Unit) {
  Text(
      text,
      fontSize = 17.sp,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
      color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
      modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 14.dp))
}

/**
 * 底部操作栏：拇指区。三种样式（「我的 → 主题设置」）：
 * - 贴底：通栏，开了模糊时是毛玻璃
 * - 悬浮：四周留空的圆角胶囊，开了模糊时是毛玻璃
 * - 悬浮 + 液态玻璃：miuix 液态玻璃面板（折射、光照、描边），Android 13 以下退回不透明
 */
@Composable
private fun BottomDock(collapsed: Boolean, backdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop?, onUpload: () -> Unit, onScan: () -> Unit, onRoute: () -> Unit) {
  if (glassMode() && backdrop != null) {
    GlassDock(collapsed, backdrop, onUpload, onScan, onRoute)
    return
  }
  val ui = LocalUiSettings.current
  val dark = isDark()
  val floating = ui.floatingBar
  val glass = false
  val blur = !glass && ui.blur && backdrop != null
  // 切换样式时：圆角、外边距、内边距平滑过渡
  val radius by androidx.compose.animation.core.animateDpAsState(if (floating) 30.dp else 0.dp, Motion.settle(), label = "dockRadius")
  val outer by androidx.compose.animation.core.animateDpAsState(if (floating) 16.dp else 0.dp, Motion.settle(), label = "dockOuter")
  val inner by androidx.compose.animation.core.animateDpAsState(if (floating) 8.dp else 12.dp, Motion.settle(), label = "dockInner")
  val shape = RoundedCornerShape(radius)
  val glassShape = remember(radius) { top.yukonga.miuix.kmp.material.GlassShape(radius) }
  val surface = MiuixTheme.colorScheme.surfaceContainer
  val surfaceModifier =
      when {
        glass ->
            Modifier.glassPanel(
                backdrop = backdrop,
                shape = glassShape,
                style = top.yukonga.miuix.kmp.material.GlassDefaults.style(dark),
                material = top.yukonga.miuix.kmp.material.GlassMaterials.puredThinGlass(dark),
                stroke = top.yukonga.miuix.kmp.material.GlassEdgeStrokes.forTheme(dark),
                shadow = top.yukonga.miuix.kmp.material.GlassShadows.Regular,
                shading = true,
                fallback = Modifier.clip(shape).background(surface))
        blur ->
            Modifier.shadow(if (floating) 10.dp else 12.dp, shape)
                .textureBlur(
                    backdrop = backdrop,
                    shape = shape,
                    blurRadius = 25f,
                    colors = top.yukonga.miuix.kmp.blur.BlurDefaults.blurColors(
                        blendColors = listOf(top.yukonga.miuix.kmp.blur.BlendColorEntry(color = surface.copy(alpha = if (floating) 0.6f else 0.8f)))))
        else -> Modifier.shadow(if (floating) 10.dp else 12.dp, shape).clip(shape).background(surface)
      }
  // 贴底时底色铺到系统导航条下面；悬浮时只有胶囊本身有底色
  Box(
      Modifier.fillMaxWidth()
          .then(if (floating) Modifier else surfaceModifier)
          .navigationBarsPadding()
          .padding(horizontal = outer, vertical = outer * 0.75f)) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (floating) surfaceModifier else Modifier)
            .padding(inner),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
          DockIcon(Ic.Camera, "上传面单", onUpload, plain = floating)
          PrimaryButton("扫码登记", onScan, Modifier.weight(1f), icon = Ic.Scan, height = 56.dp, shape = RoundedCornerShape(if (floating) 26.dp else 16.dp))
          DockIcon(Ic.Route, "路径规划", onRoute, plain = floating)
        }
  }
}

/**
 * 液态玻璃底栏（样稿 ⑬）：常规玻璃胶囊 + 蓝色玻璃「扫码登记」；往上滑时收成只有扫码的小胶囊。
 * 动画只改透明度和缩放（graphicsLayer），两块玻璃本身大小不变：
 * 以前逐帧改玻璃的尺寸（animateContentSize），每帧都要重画模糊和折射，手机上很卡。
 */
@Composable
private fun GlassDock(collapsed: Boolean, backdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop, onUpload: () -> Unit, onScan: () -> Unit, onRoute: () -> Unit) {
  val p by androidx.compose.animation.core.animateFloatAsState(
      if (collapsed) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 420f), label = "dock")
  androidx.compose.runtime.CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
      // 完整底栏：收起时淡出、略缩小；完全收起后不再画（不占绘制）
      if (p < 0.999f) {
        Row(
            Modifier.fillMaxWidth()
                .graphicsLayer {
                  alpha = (1f - p * 1.4f).coerceIn(0f, 1f)
                  val sc = 1f - 0.06f * p
                  scaleX = sc
                  scaleY = sc
                }
                .glassSurface(GlassKind.REGULAR, 34.dp)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
              DockIcon(Ic.Camera, "上传面单", { if (!collapsed) onUpload() }, plain = true)
              PrimaryButton("扫码登记", { if (!collapsed) onScan() }, Modifier.weight(1f), icon = Ic.Scan, height = 52.dp)
              // 带字：地图在路径页（首页只是清单）
              Column(
                  Modifier.size(width = 60.dp, height = 52.dp).pressClick(scaleDown = 0.92f) { if (!collapsed) onRoute() }.semantics { contentDescription = "路径规划" },
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center) {
                    CIcon(Ic.Route, null, size = 24.dp, tint = MiuixTheme.colorScheme.onSurface, accent = MiuixTheme.colorScheme.primary)
                    Text("路线", fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurface)
                  }
            }
      }
      // 收起后的小胶囊：从略小淡入
      if (p > 0.001f) {
        Box(
            Modifier.graphicsLayer {
                  alpha = ((p - 0.25f) / 0.75f).coerceIn(0f, 1f)
                  val sc = 0.9f + 0.1f * p
                  scaleX = sc
                  scaleY = sc
                }
                .glassSurface(GlassKind.REGULAR, 34.dp)
                .padding(8.dp)) {
              PrimaryButton("扫码", { if (collapsed) onScan() }, Modifier.width(132.dp), icon = Ic.Scan, height = 52.dp)
            }
      }
    }
  }
}

@Composable
private fun DockIcon(icon: com.courier.helper.ui.icons.CourierIcon, label: String, onClick: () -> Unit, plain: Boolean = false) {
  // 悬浮底栏上不铺灰底（玻璃 / 毛玻璃本身就是底）
  val bg by androidx.compose.animation.animateColorAsState(if (plain) Color.Transparent else softFill(), Motion.standard(), label = "dockIconBg")
  Box(Modifier.size(56.dp).pressClick(scaleDown = 0.92f, onClick = onClick).clip(RoundedCornerShape(16.dp)).background(bg), contentAlignment = Alignment.Center) {
    CIcon(icon, label, size = 24.dp, tint = MiuixTheme.colorScheme.onSurface, accent = MiuixTheme.colorScheme.primary)
  }
}
