package com.courier.helper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.courier.helper.Routes
import com.courier.helper.data.Outlet
import com.courier.helper.data.OutletBook
import com.courier.helper.data.OutletFields as F
import com.courier.helper.data.OutletStore
import com.courier.helper.data.filled
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.Ic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

// ================= 网点查询 =================
// 数据来自网点汇总表（xlsx），在「导入」里选文件；只存本机，导入新表会替换旧数据。

/** 网点表的读取状态：[loading] 还在读；读完 [book] 为 null 表示还没导入 */
private class BookState(val loading: Boolean, val book: OutletBook?)

/** 读网点表（导入、清空后自动重读） */
@Composable
private fun rememberOutletBook(): BookState {
  val store = services().core.outlets
  val version by store.version.collectAsState()
  var state by remember { mutableStateOf(BookState(true, null)) }
  LaunchedEffect(version) {
    val book = withContext(Dispatchers.Default) { runCatching { store.book() }.getOrNull() }
    state = BookState(false, book)
  }
  return state
}

/** 浏览维度：(字段, 标题, 单位) */
private val Dimensions = listOf(Triple(F.ZNAME, "按片区", "个片区"), Triple(F.PNAME, "按归属营业店", "个营业店"), Triple(F.TYPE, "按网点类型", "种类型"), Triple(F.ZONE, "按战区", "个战区"))

private fun dimensionTitle(field: String) = Dimensions.firstOrNull { it.first == field }?.second ?: field

/** 负责人：(显示名, 姓名列, 工号列) */
private val People =
    listOf(
        Triple("运营主管", "运营主管识别名称（虚拟）", "运营主管代码（虚拟）"),
        Triple("运营负责人", "运营姓名", "运营工号"),
        Triple("店经理", "店经理", "店经理工号"),
        Triple("片长", "片长", "片长工号"),
        Triple("仓管组长", "仓管组长姓名", "仓管组长工号"),
    )

/** 详情页已经按分组显示的字段（其他有内容的字段放到「其他信息」） */
private val Shown =
    setOf(F.CODE, F.NAME, F.TYPE, F.ABBR, F.BELONG, F.PCODE, F.PNAME, F.ZCODE, F.ZNAME, F.ZONE, "片长命名", F.NOTE, "运营主管简称（虚拟）") + People.flatMap { listOf(it.second, it.third) }

/** 在地图里搜的名字 */
private fun navName(rec: Map<String, String>, code: String) = "顺丰速运" + (rec[F.NAME]?.takeIf { it.filled() } ?: rec[F.ABBR]?.takeIf { it.filled() } ?: code)

/** 导航参数里的中文和符号编码（取参数时导航库会解码） */
internal fun urlEncode(s: String): String {
  val sb = StringBuilder()
  for (b in s.encodeToByteArray()) {
    val c = b.toInt() and 0xff
    val ch = c.toChar()
    if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '_' || ch == '.' || ch == '~') sb.append(ch)
    else sb.append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
  }
  return sb.toString()
}

/** 打开网点详情并记入「最近查询」 */
internal fun openOutlet(safe: SafeNav, app: AppServices, code: String) {
  app.prefs.outletRecent = listOf(code) + app.prefs.outletRecent
  safe.navigate(Routes.outlet(code))
}

/**
 * 首页搜索里顺带搜网点：(前 [limit] 个, 一共几个)。没导入网点表或搜索词为空时是空的。
 * 输入停 150ms 再搜，在后台线程算（中文输入法打字时不卡）。
 */
@Composable
internal fun rememberOutletSearch(query: String, limit: Int = 5): Pair<List<Outlet>, Int> {
  val book = rememberOutletBook().book
  var found by remember { mutableStateOf<Pair<List<Outlet>, Int>>(emptyList<Outlet>() to 0) }
  LaunchedEffect(query, book) {
    if (query.isBlank() || book == null) {
      found = emptyList<Outlet>() to 0
      return@LaunchedEffect
    }
    delay(150)
    found = withContext(Dispatchers.Default) { book.search(query).let { it.take(limit) to it.size } }
  }
  return found
}

// ---------- 首页：搜索 + 最近 + 按维度浏览 + 导入 ----------

@Composable
fun OutletHomeScreen(nav: NavController, initialQuery: String = "") {
  val safe = rememberSafeNav(nav)
  val app = services()
  val pf = platform()
  val scope = rememberCoroutineScope()
  val store = app.core.outlets
  val state = rememberOutletBook()
  val book = state.book
  var query by rememberSaveable { mutableStateOf(initialQuery) }
  var results by remember { mutableStateOf<List<Outlet>>(emptyList()) }
  // 输入停一下再搜（中文输入法打字时不卡）
  LaunchedEffect(query, book) {
    if (query.isBlank()) {
      results = emptyList()
      return@LaunchedEffect
    }
    delay(150)
    results = withContext(Dispatchers.Default) { book?.search(query) ?: emptyList() }
  }
  var recent by remember { mutableStateOf(app.prefs.outletRecent) }
  // 从详情页回来时刷新最近查询
  val lifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  LaunchedEffect(lifecycle) { recent = app.prefs.outletRecent }

  var importing by remember { mutableStateOf(false) }
  var summary by remember { mutableStateOf<OutletStore.Summary?>(null) }
  var confirmClear by remember { mutableStateOf(false) }
  val pick =
      platformViews().rememberSpreadsheetPicker { r ->
        r.onFailure { pf.toast("读不出这个文件：${it.message ?: "未知错误"}") }
        r.onSuccess { (name, bytes) ->
          scope.launch {
            importing = true
            runCatching { withContext(Dispatchers.Default) { store.import(bytes, name) } }
                .onSuccess {
                  summary = it
                  query = ""
                }
                .onFailure { pf.toast("导入失败：${it.message ?: "表格格式不对"}") }
            importing = false
          }
        }
      }

  ListPage(
      title = "网点查询",
      onBack = { safe.back() },
      actions = {
        if (book != null) IconButton(onClick = { if (!importing) pick() }, modifier = Modifier.padding(end = 12.dp)) { CIcon(Ic.Backup, "导入表格", size = 24.dp, tint = MiuixTheme.colorScheme.onBackground, accent = brand()) }
      }) {
        when {
          state.loading -> item(key = "loading") { Hint("正在读取网点数据…") }
          book == null -> emptyBook(importing) { pick() }
          else -> {
            item(key = "search") {
              TextField(
                  value = query,
                  onValueChange = { query = it },
                  label = "网点代码 / 名称 / 片区 / 人名 / 工号",
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                  leadingIcon = { CIcon(Ic.Search, null, size = 20.dp, tint = inkSoft(), modifier = Modifier.padding(start = 14.dp, end = 6.dp)) },
                  trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { CIcon(Ic.Close, "清除", size = 20.dp, tint = inkSoft()) } })
            }
            if (query.isNotBlank()) searchResults(query, results) { openOutlet(safe, app, it) } else overview(book, recent, safe, app, onClearRecent = { app.prefs.outletRecent = emptyList(); recent = emptyList() }, onImport = { pick() }, onClear = { confirmClear = true })
          }
        }
      }

  WindowDialog(show = importing, title = "正在导入", summary = "读取表格、写入本机数据库，表大的话要几秒钟", onDismissRequest = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) { Spinner(brand(), size = 28.dp) }
  }
  summary?.let { s ->
    WindowDialog(show = true, title = "导入完成", summary = "共 ${s.outlets} 个网点", onDismissRequest = { summary = null }) {
      Column {
        Text(
            buildString {
              append("导入的工作表：\n")
              s.sheets.forEach { append("· ").append(it).append('\n') }
              if (s.skipped.isNotEmpty()) append("\n没有「网点代码」列、没导入：").append(s.skipped.joinToString("、"))
            }.trim(),
            fontSize = 15.sp,
            lineHeight = 23.sp,
            color = summaryColor())
        TextButton(text = "好的", onClick = { summary = null }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp), colors = ButtonDefaults.textButtonColorsPrimary())
      }
    }
  }
  WindowDialog(show = confirmClear, title = "清空网点数据？", summary = "删除本机上导入的网点表，可以随时重新导入", onDismissRequest = { confirmClear = false }) {
    Row {
      TextButton(text = "取消", onClick = { confirmClear = false }, modifier = Modifier.weight(1f))
      Spacer(Modifier.width(12.dp))
      TextButton(
          text = "清空",
          onClick = {
            confirmClear = false
            scope.launch {
              store.clear()
              app.prefs.outletRecent = emptyList()
              recent = emptyList()
              pf.toast("已清空网点数据")
            }
          },
          modifier = Modifier.weight(1f),
          colors = ButtonDefaults.textButtonColorsPrimary())
    }
  }
}

/** 还没导入：说明 + 导入按钮 */
private fun androidx.compose.foundation.lazy.LazyListScope.emptyBook(importing: Boolean, onImport: () -> Unit) {
  section("还没有网点数据", key = "empty", padded = true) {
    Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text(
          "导入网点汇总表（Excel .xlsx）后，就能按网点代码、名称、片区、店经理 / 片长姓名或工号查网点，看归属营业店、片区、战区和负责人。",
          fontSize = 15.sp,
          lineHeight = 23.sp)
      Text(
          "· 表头有「网点代码」的工作表都会导入（包括隐藏的工作表）\n· 有新表时再导入一次，会替换旧数据\n· 数据只存在这台手机上，不上传",
          fontSize = 13.sp,
          lineHeight = 20.sp,
          color = inkSoft())
      PrimaryButton("选择 xlsx 文件导入", onClick = onImport, icon = Ic.Backup, loading = importing, modifier = Modifier.fillMaxWidth())
    }
  }
}

private fun androidx.compose.foundation.lazy.LazyListScope.searchResults(query: String, results: List<Outlet>, onOpen: (String) -> Unit) {
  if (results.isEmpty()) {
    item(key = "none") {
      Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("没有找到「${query.trim()}」", fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Text("可以试试网点代码、网点名称、简称、\n片区、店经理 / 片长姓名或工号", fontSize = 13.sp, lineHeight = 20.sp, color = inkSoft(), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
      }
    }
    return
  }
  val shown = results.take(MAX_RESULTS)
  section("搜索结果 · ${results.size} 个网点", key = "results") {
    shown.forEachIndexed { i, o ->
      if (i > 0) ThinDivider()
      OutletItem(o, query) { onOpen(o.code) }
    }
  }
  if (results.size > MAX_RESULTS) item(key = "more") { Hint("只显示前 $MAX_RESULTS 个，多输几个字可以缩小范围") }
}

private const val MAX_RESULTS = 100

private fun androidx.compose.foundation.lazy.LazyListScope.overview(
    book: OutletBook,
    recent: List<String>,
    safe: SafeNav,
    app: AppServices,
    onClearRecent: () -> Unit,
    onImport: () -> Unit,
    onClear: () -> Unit,
) {
  val rc = recent.mapNotNull { book[it] }
  if (rc.isNotEmpty()) {
    item(key = "recentTitle") {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        top.yukonga.miuix.kmp.basic.SmallTitle(text = "最近查询", modifier = Modifier.weight(1f))
        TextButton(text = "清除", onClick = onClearRecent, modifier = Modifier.padding(end = 12.dp))
      }
    }
    section(null, key = "recent") {
      rc.forEachIndexed { i, o ->
        if (i > 0) ThinDivider()
        OutletItem(o, "") { openOutlet(safe, app, o.code) }
      }
    }
  }
  val dims = Dimensions.map { (f, t, unit) -> Triple(f, t, book.groupBy(f).size to unit) }.filter { it.third.first > 0 }
  if (dims.isNotEmpty()) {
    section("按维度浏览", key = "dims") {
      dims.forEachIndexed { i, (f, t, n) ->
        if (i > 0) ThinDivider()
        LinkRow(t, "${n.first} ${n.second}") { safe.navigate(Routes.outletGroups(f)) }
      }
    }
  }
  section("数据概览", key = "stats") {
    ValueRow("网点总数", "${book.outlets.size}", mono = true)
    book.sheets.forEach { s ->
      ThinDivider()
      ValueRow(s.label, "${s.rows}", sub = "${s.fields.size} 个字段", mono = true)
    }
  }
  section("数据来源", key = "source") {
    ValueRow("文件", book.source.ifBlank { "—" })
    ThinDivider()
    ValueRow("导入时间", if (book.importedAt > 0) monthDayTime(book.importedAt) else "—")
    ThinDivider()
    LinkRow("导入新的汇总表", "替换现在的数据", onClick = onImport)
    ThinDivider()
    LinkRow("清空网点数据", null, color = toneInk(Tone.DANGER), onClick = onClear)
  }
  item(key = "footer") { Hint("表中不含街道地址，导航按网点名称在地图里搜索\n内部资料 · 请勿外传") }
}

// ---------- 详情 ----------

@Composable
fun OutletDetailScreen(nav: NavController, code: String) {
  val safe = rememberSafeNav(nav)
  val app = services()
  val pf = platform()
  val cb = androidx.compose.ui.platform.LocalClipboardManager.current
  val state = rememberOutletBook()
  val book = state.book
  val o = book?.get(code)
  var sheet by rememberSaveable(code) { mutableStateOf(-1) }
  var navKey by remember { mutableStateOf<String?>(null) }
  val copy = { label: String, value: String -> copyText(cb, pf, " $label", value) }

  // 标题用网点名称（代码已经在抬头里大字显示）
  ListPage(title = o?.name?.ifBlank { null } ?: code, onBack = { safe.back() }) {
    if (state.loading) {
      item(key = "loading") { Hint("正在读取…") }
      return@ListPage
    }
    if (book == null || o == null) {
      item(key = "missing") { Hint("没有这个网点代码（可能导入了新表）") }
      return@ListPage
    }
    val si = if (sheet in o.sheets) sheet else o.sheets.first()
    val r = o.bySheet.getValue(si)
    fun has(f: String) = r[f].filled()
    val nkey = navName(r, code)

    // 抬头：代码、名称、标签、切换工作表
    item(key = "hero") {
      Column(
          Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
              .fillMaxWidth()
              .cardSurface(radius = 20.dp, glassRadius = 26.dp, glass = GlassKind.REGULAR)
              .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(code, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
              SmallAction("复制", Ic.Copy) { copy("网点代码", code) }
              Spacer(Modifier.width(8.dp))
              SmallAction("导航", Ic.Navigate, primary = true) { navKey = nkey }
            }
            Text(o.name.ifBlank { r[F.NAME].orEmpty() }.ifBlank { "—" }, fontSize = 19.sp, fontWeight = FontWeight.Medium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              listOf(r[F.TYPE], r[F.ABBR]).filter { it.filled() }.forEach { Pill(it!!, brand()) }
              Pill("出现在 ${o.sheets.size} 个表", inkSoft())
            }
            if (o.sheets.size > 1) {
              Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                o.sheets.forEach { x -> SheetChip(book.sheets[x].label, x == si) { sheet = x } }
              }
            }
          }
    }

    val basic = listOf(F.TYPE to "类型", F.ABBR to "简称", F.BELONG to "归属属性").filter { has(it.first) }
    if (basic.isNotEmpty()) {
      section("基本信息", key = "basic") {
        basic.forEachIndexed { i, (f, l) ->
          if (i > 0) ThinDivider()
          ValueRow(l, r.getValue(f)) { copy(l, r.getValue(f)) }
        }
      }
    }

    section("归属 / 位置", key = "chain") {
      LinkRow("地图导航", "搜索「$nkey」") { navKey = nkey }
      if (has(F.PNAME)) {
        ThinDivider()
        val pcode = r[F.PCODE].orEmpty()
        if (pcode == code) ValueRow("归属营业店", "本店（${r[F.PNAME]}）")
        else if (book[pcode] != null) LinkRow("归属营业店", r.getValue(F.PNAME) + "  " + pcode, valueStyle = true) { openOutlet(safe, app, pcode) }
        else ValueRow("归属营业店", r.getValue(F.PNAME) + if (has(F.PCODE)) "  $pcode" else "") { copy("归属营业店", r.getValue(F.PNAME)) }
      }
      if (has(F.ZNAME)) {
        ThinDivider()
        LinkRow("所属片区", r.getValue(F.ZNAME) + if (has(F.ZCODE)) "  ${r[F.ZCODE]}" else "", valueStyle = true) { safe.navigate(Routes.outletList(F.ZNAME, r.getValue(F.ZNAME))) }
      }
      if (has(F.ZONE)) {
        ThinDivider()
        LinkRow("战区", r.getValue(F.ZONE), valueStyle = true) { safe.navigate(Routes.outletList(F.ZONE, r.getValue(F.ZONE))) }
      }
      if (has("片长命名")) {
        ThinDivider()
        ValueRow("片区命名", r.getValue("片长命名")) { copy("片区命名", r.getValue("片长命名")) }
      }
    }

    val people = People.filter { has(it.second) }
    if (people.isNotEmpty()) {
      section("负责人", key = "people") {
        people.forEachIndexed { i, (l, nf, idf) ->
          if (i > 0) ThinDivider()
          val v = r.getValue(nf) + if (has(idf)) "  ·  ${r[idf]}" else ""
          ValueRow(l, v) { copy(l, v) }
        }
      }
    }

    // 战区支持、备注和表里其他有内容的字段（新表多出来的列也能看到）
    val zone = r.keys.filter { it.startsWith(F.ZONE) && it != F.ZONE && has(it) }
    val others = r.keys.filter { it !in Shown && it !in zone && has(it) }
    if (zone.isNotEmpty()) {
      section("战区支持", key = "zone") {
        zone.forEachIndexed { i, f ->
          if (i > 0) ThinDivider()
          ValueRow(f.removePrefix(F.ZONE), r.getValue(f)) { copy(f, r.getValue(f)) }
        }
      }
    }
    if (has(F.NOTE) || others.isNotEmpty()) {
      section("其他", key = "other") {
        (listOfNotNull(F.NOTE.takeIf { has(it) }) + others).forEachIndexed { i, f ->
          if (i > 0) ThinDivider()
          ValueRow(f, r.getValue(f)) { copy(f, r.getValue(f)) }
        }
      }
    }

    val kids = book.siblings(o, si)
    if (kids.isNotEmpty()) {
      section("同营业店下其他网点 · ${kids.size} 个", key = "siblings") {
        kids.take(8).forEachIndexed { i, k ->
          if (i > 0) ThinDivider()
          OutletItem(k, "") { openOutlet(safe, app, k.code) }
        }
        if (kids.size > 8) {
          ThinDivider()
          LinkRow("查看全部 ${kids.size} 个", null, color = brand()) { safe.navigate(Routes.outletList(F.PCODE, r.getValue(F.PCODE))) }
        }
      }
    }
    item(key = "footer") { Hint("数据版本：${book.sheets[si].label}\n内部资料 · 请勿外传") }
  }

  navKey?.let { key -> NavChooser(key, onDismiss = { navKey = null }) }
}

/** 选地图：高德 / 百度 / 复制名称（表里没有地址，按名称搜） */
@Composable
private fun NavChooser(key: String, onDismiss: () -> Unit) {
  val pf = platform()
  val cb = androidx.compose.ui.platform.LocalClipboardManager.current
  val app = services()
  // 先用高德按名称查网点的位置（派送城市内，没设城市就全国），选一个直接调起导航 App 规划路线
  var loading by remember(key) { mutableStateOf(true) }
  var places by remember(key) { mutableStateOf<List<com.courier.helper.logic.PlaceMatch.Place>>(emptyList()) }
  var error by remember(key) { mutableStateOf<String?>(null) }
  LaunchedEffect(key) {
    loading = true
    val city = app.prefs.city
    val r = runCatching {
      withContext(Dispatchers.Default) {
        // 「顺丰速运青松营业部」搜不到时，去掉品牌名再搜一次
        app.geo.searchPlaces(key, city).ifEmpty { app.geo.searchPlaces(key.removePrefix("顺丰速运"), city) }
      }
    }
    places = r.getOrDefault(emptyList()).take(4)
    error = r.exceptionOrNull()?.let { if (app.prefs.amapKey.isBlank()) "没填高德 Key，不能先查网点位置" else "没查到位置：${it.message ?: "网络不好"}" }
    loading = false
  }
  WindowDialog(show = true, title = "导航到网点", summary = key, onDismissRequest = onDismiss) {
    Column {
      when {
        loading ->
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
              Spinner(brand(), size = 20.dp)
              Text("正在查找网点位置…", fontSize = 14.sp, color = inkSoft(), modifier = Modifier.padding(start = 10.dp))
            }
        places.isNotEmpty() -> {
          Text("选一个，直接打开导航 App 规划路线", fontSize = 13.sp, color = inkSoft(), modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
          places.forEach { pl ->
            LinkRow(pl.name, listOf(pl.district, pl.address).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }) {
              onDismiss()
              pf.navigateTo(pl.point, pl.name, app.prefs.travelMode)
            }
          }
        }
        else -> Text(error ?: "高德没查到这个网点的位置", fontSize = 13.sp, color = inkSoft(), modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
      }
      ThinDivider()
      LinkRow("在地图 App 里搜索", "直接打开高德地图（没装用百度）搜「$key」") {
        onDismiss()
        pf.searchInMap(key)
      }
      LinkRow("复制名称", "粘贴到任意地图或微信") {
        onDismiss()
        copyText(cb, pf, "网点名称", key)
      }
      TextButton(text = "取消", onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
    }
  }
}

// ---------- 按维度浏览 ----------

@Composable
fun OutletGroupsScreen(nav: NavController, field: String) {
  val safe = rememberSafeNav(nav)
  val state = rememberOutletBook()
  val items = remember(state.book, field) { state.book?.groupBy(field).orEmpty() }
  // 一次只放 PAGE 行（营业店有上千个），往下点「再显示」
  var limit by rememberSaveable(field) { mutableStateOf(PAGE) }
  ListPage(title = dimensionTitle(field), onBack = { safe.back() }) {
    if (state.loading) item(key = "loading") { Hint("正在读取…") }
    else if (items.isEmpty()) item(key = "none") { Hint("没有数据") }
    else {
      section("${items.size} 项", key = "groups") {
        items.take(limit).forEachIndexed { i, (k, n) ->
          if (i > 0) ThinDivider()
          LinkRow(k, null, trailing = "$n") { safe.navigate(Routes.outletList(field, k)) }
        }
      }
      if (items.size > limit) item(key = "more") { ShowMore(items.size - limit) { limit += PAGE } }
    }
  }
}

@Composable
fun OutletListScreen(nav: NavController, field: String, value: String) {
  val safe = rememberSafeNav(nav)
  val app = services()
  val state = rememberOutletBook()
  val list = remember(state.book, field, value) { state.book?.listBy(field, value).orEmpty() }
  var limit by rememberSaveable(field, value) { mutableStateOf(PAGE) }
  ListPage(title = value, onBack = { safe.back() }) {
    if (state.loading) item(key = "loading") { Hint("正在读取…") }
    else if (list.isEmpty()) item(key = "none") { Hint("没有数据") }
    else {
      section("${list.size} 个网点", key = "list") {
        list.take(limit).forEachIndexed { i, o ->
          if (i > 0) ThinDivider()
          OutletItem(o, "") { openOutlet(safe, app, o.code) }
        }
      }
      if (list.size > limit) item(key = "more") { ShowMore(list.size - limit) { limit += PAGE } }
    }
  }
}

// ---------- 组件 ----------

/** 长列表每次多显示的行数 */
private const val PAGE = 100

@Composable
private fun ShowMore(left: Int, onClick: () -> Unit) {
  SecondaryButton("再显示 ${minOf(left, PAGE)} 个（还有 $left 个）", onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), height = 48.dp)
}

/** 列表里的一个网点：代码块 + 名称，下面一行类型 · 归属 · 片区 */
@Composable
internal fun OutletItem(o: Outlet, query: String, onClick: () -> Unit) {
  val m = o.main
  val sub = listOf(m[F.TYPE], m[F.PNAME]?.takeIf { it.filled() && it != o.name }?.let { "归属 $it" }, m[F.ZNAME]).filter { it.filled() }.joinToString(" · ")
  val hl = brand()
  // 高亮在组合时算：按文字和搜索词缓存（列表滚动、重组时不重算）
  val codeText = remember(o.code, query, hl) { highlight(o.code, query, hl) }
  val nameText = remember(o.name, query, hl) { highlight(o.name.ifBlank { "—" }, query, hl) }
  val subText = remember(sub, query, hl) { highlight(sub, query, hl) }
  Column(
      Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
              codeText,
              fontSize = 13.sp,
              fontFamily = FontFamily.Monospace,
              fontWeight = FontWeight.Bold,
              color = brand(),
              modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(brand().copy(alpha = 0.1f)).padding(horizontal = 7.dp, vertical = 2.dp))
          Text(nameText, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp).weight(1f))
          CIcon(Ic.Chevron, null, size = 16.dp, tint = inkSoft())
        }
        if (sub.isNotEmpty()) Text(subText, fontSize = 13.sp, color = inkSoft(), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
}

private val Whitespace = Regex("\\s+")

/** 搜索词标出来（不分大小写） */
private fun highlight(text: String, query: String, color: Color): AnnotatedString {
  val terms = query.trim().split(Whitespace).filter { it.isNotEmpty() }
  if (terms.isEmpty()) return AnnotatedString(text)
  val lower = text.lowercase()
  val marks = BooleanArray(text.length)
  for (t in terms) {
    val lt = t.lowercase()
    var i = lower.indexOf(lt)
    while (i >= 0 && lt.isNotEmpty()) {
      for (k in i until minOf(text.length, i + lt.length)) marks[k] = true
      i = lower.indexOf(lt, i + lt.length)
    }
  }
  return buildAnnotatedString {
    var i = 0
    while (i < text.length) {
      val on = marks[i]
      var j = i
      while (j < text.length && marks[j] == on) j++
      if (on) withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) { append(text.substring(i, j)) } else append(text.substring(i, j))
      i = j
    }
  }
}

/** 抬头里的小按钮（复制、导航） */
@Composable
private fun SmallAction(text: String, icon: com.courier.helper.ui.icons.CourierIcon, primary: Boolean = false, onClick: () -> Unit) {
  val bg = if (primary) brand() else softFill()
  val fg = if (primary) Color.White else ink()
  Row(
      Modifier.touchTarget().clip(RoundedCornerShape(50)).background(bg).pressClick(scaleDown = 0.94f, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically) {
        CIcon(icon, null, size = 16.dp, tint = fg, accent = fg)
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = fg, modifier = Modifier.padding(start = 4.dp))
      }
}

/** 切换工作表 */
@Composable
private fun SheetChip(text: String, selected: Boolean, onClick: () -> Unit) {
  Text(
      text,
      fontSize = 14.sp,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
      color = if (selected) Color.White else ink(),
      modifier = Modifier.touchTarget().clip(RoundedCornerShape(50)).background(if (selected) brand() else softFill()).clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp))
}
