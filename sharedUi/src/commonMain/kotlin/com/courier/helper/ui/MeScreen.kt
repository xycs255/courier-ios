package com.courier.helper.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigation.NavController
import com.courier.helper.PRIVACY_TEXT
import com.courier.helper.Routes
import com.courier.helper.data.TravelMode
import com.courier.helper.logic.Dates
import com.courier.helper.recognize.CloudProvider
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.CourierIcon
import com.courier.helper.ui.icons.Ic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

// 各入口的主题色（图标色块）
private val TileGreen = Color(0xFF1A7F52)
private val TileBlue = Color(0xFF2F6FEB)
private val TilePurple = Color(0xFF6F4BD8)
private val TileTeal = Color(0xFF0F7C86)
private val TileAmber = Color(0xFF9A5B00)
private val TileGray = Color(0xFF5B6270)
private val TilePink = Color(0xFFC2408A)

/** 头像：填了称呼显示首字，否则显示人形图标 */
@Composable
fun Avatar(name: String, size: Dp, modifier: Modifier = Modifier) {
  Box(
      modifier.size(size).then(if (glassMode()) Modifier.glassSurface(GlassKind.BLUE, size / 2) else Modifier.clip(CircleShape).background(brand())),
      contentAlignment = Alignment.Center) {
    val first = name.trim().firstOrNull()
    if (first != null) Text(first.toString(), color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold)
    else CIcon(Ic.User, null, size = size * 0.5f, tint = Color.White)
  }
}

@Composable
fun MeScreen(nav: NavController) {
  val safe = rememberSafeNav(nav)
  val app = services()
  val prefs = app.prefs
  // 从子页回来时刷新摘要（Key 是否填写、云端用量等）
  val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  val resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
  val canDonate = remember { app.canDonate }
  var name by remember { mutableStateOf(prefs.courierName) }
  var station by remember { mutableStateOf(prefs.stationName) }
  var showEdit by remember { mutableStateOf(false) }
  var showPrivacy by remember { mutableStateOf(false) }

  val today = remember { Dates.day(0) }
  val tomorrow = remember { Dates.day(1) }
  val dao = app.db.parcels()
  val todayList by remember { dao.observeByDate(today) }.collectAsState(initial = emptyList())
  val tomorrowList by remember { dao.observeByDate(tomorrow) }.collectAsState(initial = emptyList())
  val delivered = todayList.count { it.delivered }
  val pending = todayList.count { it.pending }

  // 最近一次自动备份（读文件，放后台）
  var lastBackup by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(resumed) {
    if (resumed) {
      lastBackup =
          withContext(Dispatchers.IO) {
            app.core.backup.snapshots().firstOrNull()?.let { "${monthDayTime(it.savedAt)} · ${it.count} 件" }
          }
    }
  }
  // 摘要随 resumed 重新读取
  val keyOk = remember(resumed) { prefs.amapKey.isNotBlank() }
  val modeLabel = remember(resumed) { prefs.travelMode.let { if (it == TravelMode.RIDE) "电动车" else it.label } }
  val city = remember(resumed) { prefs.city }
  val provider = remember(resumed) { prefs.cloudProvider }
  val usage = remember(resumed) { prefs.cloudUsageThisMonth }
  val days = remember(resumed) { prefs.retentionDays }
  val outletCount by remember { app.db.outlets().observeCount() }.collectAsState(initial = 0)

  ListPage(title = "我的", onBack = { safe.back() }) {
    // ---------- 个人卡片 ----------
    item(key = "profile") {
      Column(
          Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
              .fillMaxWidth()
              .cardSurface(radius = 20.dp, glassRadius = 26.dp, glass = GlassKind.REGULAR)) {
            Row(
                Modifier.fillMaxWidth()
                    .pressClick(scaleDown = 0.98f) { showEdit = true }
                    .semantics { contentDescription = "编辑我的信息" }
                    .padding(start = 16.dp, end = 12.dp, top = 18.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                  Avatar(name, 60.dp)
                  Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(name.ifBlank { "点此填写称呼" }, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = if (name.isBlank()) inkSoft() else ink())
                    Text(station.ifBlank { "网点派件助手 · 数据只存本机" }, fontSize = 14.sp, color = inkSoft(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                  Box(Modifier.size(40.dp).clip(CircleShape).background(softFill()), contentAlignment = Alignment.Center) {
                    CIcon(Ic.Edit, null, size = 20.dp, tint = ink(), accent = brand())
                  }
                }
            // 今天的数字：点进首页
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 14.dp).height(64.dp),
                verticalAlignment = Alignment.CenterVertically) {
                  Stat(delivered, "今天已送", StopGreen, Modifier.weight(1f))
                  StatDivider()
                  Stat(pending, "今天待派", brand(), Modifier.weight(1f))
                  StatDivider()
                  Stat(tomorrowList.size, "明天已登记", ink(), Modifier.weight(1f))
                }
          }
    }

    group("外观", "appearance") {
      val ui = LocalUiSettings.current
      SettingRow(
          Ic.Theme,
          TilePink,
          "主题设置",
          listOf(if (ui.outdoor) "户外高对比" else ui.themeMode.label, if (ui.liquidGlass && !ui.outdoor && effectsSupported()) "液态玻璃" else if (ui.floatingBar) "悬浮底栏" else null, if (ui.uiScale != 1f) "缩放 ${(ui.uiScale * 100).toInt()}%" else null)
              .filterNotNull()
              .joinToString(" · "),
          onClick = { safe.navigate(Routes.settings(SettingsPage.THEME)) })
    }

    group("派送", "delivery") {
      SettingRow(
          Ic.Scooter,
          TileGreen,
          "派送设置",
          listOf(modeLabel, city.ifBlank { null }, if (prefs.continuousScan) "连续扫码" else null).filterNotNull().joinToString(" · "),
          onClick = { safe.navigate(Routes.settings(SettingsPage.DELIVERY)) })
      RowDivider()
      SettingRow(
          Ic.Key,
          TileBlue,
          "地图与定位",
          if (keyOk) "高德 Key 已填写" else "未填写高德 Key，地图和路线用不了",
          summaryColor = if (keyOk) null else toneInk(Tone.DANGER),
          alert = !keyOk,
          onClick = { safe.navigate(Routes.settings(SettingsPage.MAP)) })
    }

    group("工具", "tools") {
      SettingRow(
          Ic.Search,
          TileBlue,
          "网点查询",
          outletCount.let { if (it > 0) "$it 个网点 · 代码、归属、片区、负责人" else "导入网点汇总表（xlsx）后按代码、名称、人名查网点" },
          onClick = { safe.navigate(Routes.outlets()) })
    }

    group("面单", "ocr") {
      SettingRow(
          Ic.Scan,
          TilePurple,
          "面单识别",
          if (provider == CloudProvider.OFF) "手机本地识别（PP-OCRv6），不联网" else "${provider.label} · 本月 $usage 次，没网时用手机识别",
          onClick = { safe.navigate(Routes.settings(SettingsPage.OCR)) })
    }

    group("数据", "data") {
      SettingRow(
          Ic.Backup,
          TileTeal,
          "数据与备份",
          "派送后保留 $days 天 · " + (lastBackup?.let { "最近备份 $it" } ?: "还没有自动备份"),
          onClick = { safe.navigate(Routes.settings(SettingsPage.DATA)) })
    }

    // 捐赠：安装包里放了收款码才显示
    if (canDonate) {
      group("支持", "donate") {
        SettingRow(Ic.Heart, TilePink, "支持开发者", "觉得好用，请开发者喝杯咖啡", onClick = { safe.navigate(Routes.DONATE) })
      }
    }

    group("关于", "about") {
      SettingRow(Ic.Guard, TileAmber, "隐私说明", "收件人信息只存本机，不上传服务器", onClick = { showPrivacy = true })
      RowDivider()
      val newer = AppBadges.newerVersion
      SettingRow(
          Ic.Info,
          TileGray,
          "关于派件助手",
          if (newer != null) "有新版本 $newer，点此更新" else "版本 ${app.appVersion} · 检查更新 · 开源组件",
          onClick = { safe.navigate(Routes.settings(SettingsPage.ABOUT)) },
          summaryColor = if (newer != null) toneInk(Tone.DANGER) else null)
    }

    item(key = "footer") {
      Text(
          "网点派件助手 ${app.appVersion}\n供快递网点内部使用",
          fontSize = 12.sp,
          color = inkSoft(),
          lineHeight = 18.sp,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center,
          modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp))
    }
  }

  // 编辑称呼和网点
  var editName by remember(showEdit) { mutableStateOf(name) }
  var editStation by remember(showEdit) { mutableStateOf(station) }
  WindowDialog(show = showEdit, title = "我的信息", summary = "只保存在本机，显示在「我的」页", onDismissRequest = { showEdit = false }) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      TextField(editName, { editName = it }, label = "称呼（如：张师傅）", singleLine = true, modifier = Modifier.fillMaxWidth())
      TextField(editStation, { editStation = it }, label = "网点（如：天河北网点）", singleLine = true, modifier = Modifier.fillMaxWidth())
      Row(Modifier.padding(top = 6.dp)) {
        TextButton(text = "取消", onClick = { showEdit = false }, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        TextButton(
            text = "保存",
            onClick = {
              prefs.courierName = editName
              prefs.stationName = editStation
              name = prefs.courierName
              station = prefs.stationName
              showEdit = false
            },
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.textButtonColorsPrimary())
      }
    }
  }

  WindowDialog(show = showPrivacy, title = "隐私说明", onDismissRequest = { showPrivacy = false }) {
    Column {
      Text(PRIVACY_TEXT, fontSize = 15.sp, lineHeight = 23.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()))
      TextButton(text = "知道了", onClick = { showPrivacy = false }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp), colors = ButtonDefaults.textButtonColorsPrimary())
    }
  }
}

/** 一个统计数字：数字上下滚动更新 */
@Composable
private fun Stat(value: Int, label: String, color: Color, modifier: Modifier) {
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    AnimatedCount(value) { n -> Text("$n", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = color) }
    Text(label, fontSize = 13.sp, color = inkSoft())
  }
}

@Composable
private fun StatDivider() {
  Box(Modifier.width(1.dp).height(32.dp).background(MiuixTheme.colorScheme.dividerLine))
}

/** 分组：小标题 + 圆角卡片（里面放 [SettingRow]） */
fun androidx.compose.foundation.lazy.LazyListScope.group(title: String, key: String, content: @Composable () -> Unit) {
  item(key = key) {
    Column {
      top.yukonga.miuix.kmp.basic.SmallTitle(text = title)
      Column(
          Modifier.padding(horizontal = 12.dp)
              .padding(bottom = 6.dp)
              .fillMaxWidth()
              .cardSurface(radius = 18.dp, glassRadius = 22.dp, glass = GlassKind.REGULAR)) {
            content()
          }
    }
  }
}

/** 行间分隔线：从文字开始处画起 */
@Composable
fun RowDivider() {
  Box(Modifier.padding(start = 70.dp).fillMaxWidth().height(0.5.dp).background(MiuixTheme.colorScheme.dividerLine))
}

/**
 * 设置入口行：彩色图标块 + 标题 + 摘要 + 箭头。按下时整行变浅灰。
 * @param alert 右侧显示红点（如未填 Key）
 */
@Composable
fun SettingRow(
    icon: CourierIcon,
    color: Color,
    title: String,
    summary: String?,
    onClick: () -> Unit,
    summaryColor: Color? = null,
    alert: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val bg by animateColorAsState(if (pressed) softFill() else Color.Transparent, Motion.standard(), label = "rowBg")
  val dark = isDark()
  Row(
      Modifier.fillMaxWidth()
          .heightIn(min = 68.dp)
          .background(bg)
          .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
          .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = if (dark) 0.24f else 0.12f)), contentAlignment = Alignment.Center) {
          CIcon(icon, null, size = 22.dp, tint = if (dark) Color(0xFFE8EAED) else color, accent = if (dark) Color(0xFFE8EAED) else color)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
          if (!summary.isNullOrBlank()) Text(summary, fontSize = 13.sp, color = summaryColor ?: inkSoft(), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (alert) Box(Modifier.padding(end = 6.dp).size(8.dp).clip(CircleShape).background(Color(0xFFE5484D)))
        if (trailing != null) trailing() else CIcon(Ic.Chevron, null, size = 18.dp, tint = inkSoft())
      }
}
