package com.courier.helper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Column
import com.courier.helper.data.RestoreResult
import com.courier.helper.recognize.CloudProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.courier.helper.data.TravelMode
import com.courier.helper.ui.theme.Red
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.Ic
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
fun SettingsScreen(nav: NavController, page: SettingsPage) {
  val safe = rememberSafeNav(nav)
  val app = services()
  val pf = platform()
  val cb = androidx.compose.ui.platform.LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  val prefs = app.prefs
  var keyStatus by remember { mutableStateOf<KeyStatus>(KeyStatus.Unchecked) }
  var showKeyQr by remember { mutableStateOf(false) }
  var checkingUpdate by remember { mutableStateOf(false) }
  var city by remember { mutableStateOf(prefs.city) }
  var days by remember { mutableStateOf(prefs.retentionDays.toFloat()) }
  var mode by remember { mutableStateOf(prefs.travelMode) }
  var continuous by remember { mutableStateOf(prefs.continuousScan) }
  var autoSave by remember { mutableStateOf(prefs.autoSave) }
  var sound by remember { mutableStateOf(prefs.scanSound) }
  // 云端识别
  var provider by remember { mutableStateOf(prefs.cloudProvider) }
  var pendingProvider by remember { mutableStateOf<CloudProvider?>(null) }
  var baiduAk by remember { mutableStateOf(prefs.baiduApiKey) }
  var baiduSk by remember { mutableStateOf(prefs.baiduSecretKey) }
  var tcId by remember { mutableStateOf(prefs.tencentSecretId) }
  var tcKey by remember { mutableStateOf(prefs.tencentSecretKey) }
  var testing by remember { mutableStateOf(false) }
  var showHowTo by remember { mutableStateOf(false) }
  var usage by remember { mutableStateOf(prefs.cloudUsageThisMonth) }
  // 上次测试连接的结果（提示条一闪而过，这里留着）
  var testResult by remember { mutableStateOf<String?>(null) }
  var confirmClear by remember { mutableStateOf(false) }
  var confirmClearBook by remember { mutableStateOf(false) }
  val bookCount by remember { app.db.addressBook().observeCount() }.collectAsState(initial = 0)
  var showSnapshots by remember { mutableStateOf(false) }
  // 自动备份列表要读文件、解析 JSON：放到后台线程，不卡设置页
  var snapshots by remember { mutableStateOf<List<com.courier.helper.data.SnapshotInfo>>(emptyList()) }
  androidx.compose.runtime.LaunchedEffect(Unit) { snapshots = withContext(Dispatchers.IO) { app.core.backup.snapshots() } }

  // 导出：系统「保存到」界面，不需要存储权限
  val export = platformViews().rememberBackupExport { r ->
    r.onSuccess { pf.toast("已备份 $it 件（含面单照片）") }.onFailure { pf.toast("备份失败：${it.message}") }
  }
  fun restored(r: RestoreResult) {
    app.core.verifyRestored()
    pf.toast("已恢复 ${r.added} 件" + if (r.skipped > 0) "，本机已有的 ${r.skipped} 件跳过" else "")
  }
  val import = platformViews().rememberBackupImport { r -> r.onSuccess(::restored).onFailure { pf.toast("恢复失败：${it.message}") } }
  // 设置改了就生效；离开页面时把 Key 应用到地图 SDK
  androidx.compose.runtime.DisposableEffect(Unit) { onDispose { app.applyAmapKey(prefs.amapKey) } }

  fun copy(label: String, value: String) {
    copyText(cb, pf, label, value)
  }

  ListPage(
      title = page.title,
      onBack = { safe.back() },
      bottomBar = {
      },
  ) {
    when (page) {
      SettingsPage.THEME -> themeSettings(app.backGestureSettings, app.predictiveBackSupported)
      SettingsPage.DELIVERY -> {
        section("出行方式") {
      Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Caption("影响路线、导航和预计送达时间")
        Segmented(
            listOf(
                Triple(TravelMode.WALK, com.courier.helper.ui.icons.Ic.Walk, "步行"),
                Triple(TravelMode.RIDE, com.courier.helper.ui.icons.Ic.Scooter, "电动车"),
                Triple(TravelMode.DRIVE, com.courier.helper.ui.icons.Ic.Car, "驾车")),
            mode,
            onSelect = {
              mode = it
              prefs.travelMode = it
            },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
      }
        }
        section("登记") {

      TextField(city, { city = it; prefs.city = it }, label = "默认城市（提高定位准确度，如：广州）", singleLine = true, modifier = Modifier.fillMaxWidth().padding(12.dp))
          SwitchPreference(
              checked = sound,
              onCheckedChange = {
                sound = it
                prefs.scanSound = it
              },
              title = "扫码提示音",
              summary = "登记成功短促一声，需要核对时低沉一声")
      SwitchPreference(
          checked = continuous,
          onCheckedChange = {
            continuous = it
            prefs.continuousScan = it
          },
          title = "登记后自动继续扫码")
      SwitchPreference(
          checked = autoSave,
          onCheckedChange = {
            autoSave = it
            prefs.autoSave = it
          },
          title = "核对无误自动保存",
          summary = "扫码一次录入时，信息完整且没有警告就直接保存")
            }
      }
      SettingsPage.MAP -> {
        // 样稿 ㊹ ㊺：检测结果 + 填 Key（粘贴 / 扫码 / 保存并检测）+ 申请时要填的值 + 教程和分享
        item(key = "mapStatus") {
          KeyStatusCard(
              keyStatus,
              hasKey = prefs.amapKey.isNotBlank(),
              onRecheck = {
                keyStatus = KeyStatus.Checking
                scope.launch { keyStatus = saveAndCheckKey(app, prefs.amapKey) }
              },
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
        section("你的 Key", padded = true) { KeyEditor(keyStatus, onStatus = { keyStatus = it }) }
        section("申请 Key 时要填的（这台手机的值）", padded = true) { SigningValues() }
        section("帮助") {
          ArrowPreference(title = "怎么申请 Key？", summary = "5 步图文教程，约 5 分钟", onClick = { safe.navigate(com.courier.helper.Routes.KEY_HELP) })
          ArrowPreference(
              title = "分享给同事",
              summary = if (prefs.amapKey.isBlank()) "先填好 Key 才能分享" else "出示二维码，同事扫一下就填好",
              enabled = prefs.amapKey.isNotBlank(),
              onClick = { showKeyQr = true })
        }
      }
      SettingsPage.OCR -> {
        section("手机本地识别") {
          BasicComponent(
              title = "PP-OCRv6 · 在手机上识别面单文字",
              summary = "不联网；条码用 ML Kit 识别。默认就用它，识别不准时可在核对卡片上点照片文字纠正")
          app.scanStats()?.let { s ->
            BasicComponent(title = "上次扫码用时", summary = s)
          }
        }
        section("云端识别（可选）") {

      Caption(
          "默认在手机上识别面单，不联网。开启后先用你自己申请的 Key 在云端识别，没网或额度用完时自动改用手机识别。",
          Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
      // 三个选项直接摆出来，一下就能选
      Segmented(
          listOf(
              Triple(CloudProvider.OFF, Ic.Camera, "只用手机"),
              Triple(CloudProvider.BAIDU, Ic.CloudOcr, "百度"),
              Triple(CloudProvider.TENCENT, Ic.CloudOcr, "腾讯")),
          provider,
          onSelect = { p ->
            // 从「只用手机」改为开启：先说明会上传面单照片
            if (p != CloudProvider.OFF && provider == CloudProvider.OFF) pendingProvider = p
            else {
              provider = p
              prefs.cloudProvider = p
            }
          },
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp))
      if (provider == CloudProvider.BAIDU) {
        TextField(baiduAk, { baiduAk = it.trim(); prefs.baiduApiKey = baiduAk }, label = "API Key", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp))
        TextField(baiduSk, { baiduSk = it.trim(); prefs.baiduSecretKey = baiduSk }, label = "Secret Key", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp))
      }
      if (provider == CloudProvider.TENCENT) {
        TextField(tcId, { tcId = it.trim(); prefs.tencentSecretId = tcId }, label = "SecretId", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp))
        TextField(tcKey, { tcKey = it.trim(); prefs.tencentSecretKey = tcKey }, label = "SecretKey", singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp))
      }
      if (provider != CloudProvider.OFF) {
        ArrowPreference(
            title = if (testing) "正在测试…" else "测试连接",
            summary = (testResult?.let { "$it\n" } ?: "") + "本月已用 $usage 次（免费额度约每月 1000 次，以服务商控制台为准）",
            onClick = {
              if (testing) return@ArrowPreference
              testing = true
              testResult = null
              scope.launch {
                runCatching { app.testCloudOcr() }
                    .onSuccess { r ->
                      if (r == null) {
                        pf.toast("请先填好 Key")
                      } else {
                        usage = prefs.cloudUsageThisMonth
                        testResult = "连接正常（$r）"
                        pf.toast(testResult!!)
                      }
                    }
                    .onFailure {
                      testResult = "连接失败：" + (it.message ?: "未知原因")
                      pf.toast(it.message ?: "连接失败")
                    }
                testing = false
              }
            })
        ArrowPreference(title = "怎么申请 Key", summary = "实名认证后领取免费额度，约 5 分钟", onClick = { showHowTo = true })
      }
            }
      }
      SettingsPage.DATA -> {
        section("备份与恢复") {

      ArrowPreference(
          title = "导出备份文件",
          summary = "全部快件和面单照片打包成一个文件，换手机、重装前先导出",
          onClick = export)
      ArrowPreference(
          title = "从备份文件恢复",
          summary = "按运单号合并，本机已有的件不会重复",
          onClick = import)
      ArrowPreference(
          title = "自动备份",
          summary =
              snapshots.firstOrNull()?.let { "数据变动后自动保存，最近一次 ${monthDayTime(it.savedAt)} · ${it.count} 件" }
                  ?: "数据变动后自动保存一份（不含照片），还没有备份",
          onClick = {
            scope.launch {
              snapshots = withContext(Dispatchers.IO) { app.core.backup.snapshots() }
              if (snapshots.isEmpty()) pf.toast("还没有自动备份") else showSnapshots = true
            }
          })
            }
        section("常送地址库") {
          ArrowPreference(
              title = "已记下 $bookCount 个地址",
              summary = "保存过的地址记在本机，用来纠正面单识别的错字（如 8 认成 B）。半年没用的自动删除，点此清空",
              onClick = { if (bookCount > 0) confirmClearBook = true })
        }
        section("保留与清理") {

      SliderPreference(
          value = days,
          onValueChange = {
            days = it.toInt().toFloat()
            prefs.retentionDays = days.toInt()
          },
          title = "派送日期过后保留天数",
          valueText = "${days.toInt()} 天",
          valueRange = 1f..30f,
          steps = 28)
      BasicComponent(
          title = "所有快件信息和面单照片只保存在本机",
          summary = "超过保留天数的记录在每次打开 APP 时自动删除")
      BasicComponent(
          title = "清空全部记录",
          titleColor = BasicComponentDefaults.titleColor(color = toneInk(Tone.DANGER)),
          onClick = { confirmClear = true })
            }
      }
      SettingsPage.ABOUT -> {
        item(key = "aboutCard") { AboutCard() }
        app.updates?.let { up ->
          section("更新") {
            val newer = AppBadges.newerVersion
            ArrowPreference(
                title = if (checkingUpdate) "正在检查更新…" else "检查更新",
                summary =
                    when {
                      !up.enabled -> "这个安装包没有配置更新地址"
                      newer != null -> "有新版本 $newer，点此更新"
                      else -> "当前版本 ${app.appVersion}"
                    },
                enabled = up.enabled && !checkingUpdate,
                onClick = {
                  checkingUpdate = true
                  scope.launch {
                    runCatching { up.checkNow() }
                        .onSuccess { found -> if (!found) pf.toast("已经是最新版本") }
                        .onFailure { pf.toast("检查更新失败：${it.message ?: "请检查网络"}") }
                    checkingUpdate = false
                  }
                })
          }
        }
        section("新手引导") {
          ArrowPreference(title = "重看新手引导", summary = "扫码登记、排路线、权限、连上高德地图", onClick = { safe.navigate(com.courier.helper.Routes.ONBOARDING) })
        }
        section("隐私说明", padded = true) {
          Text(com.courier.helper.PRIVACY_TEXT, fontSize = 14.sp, lineHeight = 22.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        section("开源组件") {
          app.openSource.forEach { (n, l) -> BasicComponent(title = n, summary = l) }
        }
      }
    }
  }

  KeyQrDialog(show = showKeyQr, key = prefs.amapKey, onDismiss = { showKeyQr = false })

  WindowDialog(
      show = showSnapshots,
      title = "从自动备份恢复",
      summary = "自动备份只有文字和定位，不含照片。按运单号合并，本机已有的件不会重复。",
      onDismissRequest = { showSnapshots = false }) {
        Column {
          snapshots.forEach { sn ->
            ArrowPreference(
                title = "${monthDayTime(sn.savedAt)} · ${sn.count} 件",
                summary =
                    when (sn.file.name) {
                      "previous.json" -> "最近一次删除快件之前"
                      "rescue.json" -> "本机数据变空之前"
                      else -> null
                    },
                onClick = {
                  showSnapshots = false
                  scope.launch {
                    runCatching { withContext(Dispatchers.IO) { app.core.backup.restoreSnapshot(sn.file) } }
                        .onSuccess(::restored)
                        .onFailure { pf.toast("恢复失败：${it.message}") }
                  }
                })
          }
          TextButton(text = "取消", onClick = { showSnapshots = false }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
      }

  // 开启云端识别前的说明
  WindowDialog(
      show = pendingProvider != null,
      title = "开启云端识别？",
      summary =
          "扫码、拍面单、上传面单时，会把面单照片上传到${pendingProvider?.label}，用你自己账号的 Key 识别。\n" +
              "面单上有收件人姓名、电话和地址，请确认网点允许这样做。\n没网或额度用完时自动改用手机识别。",
      onDismissRequest = { pendingProvider = null }) {
        Row {
          TextButton(text = "取消", onClick = { pendingProvider = null }, modifier = Modifier.weight(1f))
          Spacer(Modifier.width(12.dp))
          TextButton(
              text = "开启",
              onClick = {
                pendingProvider?.let {
                  provider = it
                  prefs.cloudProvider = it
                }
                pendingProvider = null
              },
              modifier = Modifier.weight(1f),
              colors = ButtonDefaults.textButtonColorsPrimary())
        }
      }

  // 申请步骤
  WindowDialog(show = showHowTo, title = "申请 ${provider.label} 的 Key", onDismissRequest = { showHowTo = false }) {
    val (steps, url) = howTo(provider)
    Column {
      Text(steps, fontSize = 15.sp, lineHeight = 24.sp)
      Row(Modifier.padding(top = 14.dp)) {
        TextButton(text = "关闭", onClick = { showHowTo = false }, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        TextButton(
            text = "复制网址",
            onClick = {
              copy("网址", url)
              showHowTo = false
            },
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.textButtonColorsPrimary())
      }
    }
  }

  WindowDialog(show = confirmClearBook, title = "清空常送地址库", summary = "只删除记下的常送地址，不影响快件记录。之后识别面单时不再用它纠错，直到重新攒起来。", onDismissRequest = { confirmClearBook = false }) {
    Row {
      TextButton(text = "取消", onClick = { confirmClearBook = false }, modifier = Modifier.weight(1f))
      Spacer(Modifier.width(12.dp))
      TextButton(
          text = "清空",
          onClick = {
            confirmClearBook = false
            scope.launch {
              app.db.addressBook().clear()
              pf.toast("已清空常送地址库")
            }
          },
          modifier = Modifier.weight(1f),
          colors = ButtonDefaults.textButtonColors(textColor = toneInk(Tone.DANGER)))
    }
  }

  WindowDialog(show = confirmClear, title = "清空全部记录", summary = "将删除本机所有登记的快件、面单照片和自动备份，不可恢复。", onDismissRequest = { confirmClear = false }) {
    Row {
      TextButton(text = "取消", onClick = { confirmClear = false }, modifier = Modifier.weight(1f))
      Spacer(Modifier.width(12.dp))
      TextButton(
          text = "清空",
          onClick = {
            confirmClear = false
            scope.launch {
              app.core.deleteAll()
              pf.toast("已清空")
            }
          },
          modifier = Modifier.weight(1f),
          colors = ButtonDefaults.textButtonColors(textColor = toneInk(Tone.DANGER)))
    }
  }
}



/** 各服务商申请 Key 的步骤和控制台网址 */
private fun howTo(p: CloudProvider): Pair<String, String> =
    when (p) {
      CloudProvider.BAIDU ->
          "1. 用浏览器打开下面的网址，注册并登录百度智能云，完成个人实名认证\n" +
              "2. 进入「文字识别」→「概览」，领取「通用文字识别（标准含位置版）」的免费资源\n" +
              "3. 进入「应用列表」→「创建应用」，勾选文字识别\n" +
              "4. 把应用的 API Key 和 Secret Key 填到这里，点「测试连接」" to "https://console.bce.baidu.com/ai/#/ai/ocr/overview/index"
      CloudProvider.TENCENT ->
          "1. 用浏览器打开下面的网址，注册并登录腾讯云，完成实名认证，开通「文字识别」\n" +
              "2. 进入「访问管理」→「API 密钥管理」新建密钥（建议新建一个只授权文字识别的子用户，用它的密钥）\n" +
              "3. 把 SecretId 和 SecretKey 填到这里，点「测试连接」\n" +
              "4. 每月有免费调用额度，超出后按次收费，可在控制台查看用量" to "https://console.cloud.tencent.com/ocr/overview"
      CloudProvider.OFF -> "" to ""
    }



/** 状态卡：绿色已就绪 / 红色缺设置 */
@Composable
private fun StatusCard(ok: Boolean, okTitle: String, badTitle: String, detail: String) {
  val kind = if (ok) Tone.OK else Tone.DANGER
  val fg = tonePanelColors(kind).fg
  Row(
      Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().tonePanel(kind, RoundedCornerShape(18.dp)).padding(16.dp),
      verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(toneInk(kind)), contentAlignment = Alignment.Center) {
          CIcon(if (ok) Ic.Check else Ic.Key, null, size = 24.dp, tint = if (isDark()) tone(kind).bg else Color.White)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
          Text(if (ok) okTitle else badTitle, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = fg)
          Text(detail, fontSize = 13.sp, color = fg)
        }
      }
}

/** 关于页顶部：图标、名称、版本 */
@Composable
private fun AboutCard() {
  Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    androidx.compose.foundation.layout.Box(Modifier.size(80.dp).clip(RoundedCornerShape(24.dp)).background(brand()), contentAlignment = Alignment.Center) {
      CIcon(Ic.Parcel, null, size = 46.dp, tint = Color.White)
    }
    Text("网点派件助手", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
    Text("版本 ${services().appVersion}（${services().appBuild}）", fontSize = 14.sp, color = inkSoft(), modifier = Modifier.padding(top = 2.dp))
    Text("扫码登记 · 面单识别 · 路线规划 · 签收留证", fontSize = 13.sp, color = inkSoft(), modifier = Modifier.padding(top = 6.dp))
  }
}

/** 主题设置：主题模式、模糊、悬浮底栏、液态玻璃、返回手势、界面缩放（改了立即生效） */
private fun androidx.compose.foundation.lazy.LazyListScope.themeSettings(showGestures: Boolean, predictiveOk: Boolean) {
  section("外观") {
    val ui = LocalUiSettings.current
    val update = LocalUpdateUi.current
    val supported = effectsSupported()
    GlassDropdownPreference(
        items = ThemeMode.entries.map { it.label },
        selectedIndex = ui.themeMode.ordinal,
        title = "主题",
        summary = if (ui.outdoor) "户外高对比开着，固定浅色" else "选择应用的主题模式",
        backdrop = LocalPageBackdrop.current,
        onSelectedIndexChange = { i -> update { it.copy(themeMode = ThemeMode.entries[i]) } })
    SwitchPreference(
        checked = ui.outdoor,
        onCheckedChange = { v -> update { it.copy(outdoor = v) } },
        title = "户外高对比",
        summary = "大太阳下用：字放大、文字纯黑、状态标签实色底、按钮加黑边；开着时固定浅色，不用液态玻璃")
    SwitchPreference(
        checked = ui.blur && supported,
        onCheckedChange = { v -> update { it.copy(blur = v) } },
        title = "模糊",
        summary = if (supported) "启用顶栏和底栏的模糊效果" else "需要 Android 13 及以上",
        enabled = supported)
    val glassOn = ui.liquidGlass && supported && !ui.outdoor
    SwitchPreference(
        checked = glassOn,
        onCheckedChange = { v -> update { it.copy(liquidGlass = v) } },
        title = "液态玻璃",
        summary =
            when {
              !supported -> "需要 Android 13 及以上"
              ui.outdoor -> "户外高对比开着时不用"
              else -> "整套液态玻璃界面：地图为底，卡片、面板、按钮都是玻璃"
            },
        enabled = supported && !ui.outdoor)
    SwitchPreference(
        checked = ui.floatingBar || glassOn,
        onCheckedChange = { v -> update { it.copy(floatingBar = v) } },
        title = "悬浮底栏",
        summary = if (glassOn) "液态玻璃界面的底栏总是悬浮" else "首页底栏悬浮在内容上方，四周留空的圆角胶囊",
        enabled = !glassOn)
  }
  section("首页天气") {
    val ui = LocalUiSettings.current
    val update = LocalUpdateUi.current
    SwitchPreference(
        checked = ui.weather,
        onCheckedChange = { v -> update { it.copy(weather = v) } },
        title = "首页显示天气",
        summary = "顶部背景跟着天气变，下雨、高温、大风等会提示；用高德 Key，按定位城市，没定位时用派送城市")
    SwitchPreference(
        checked = ui.weatherMotion && ui.weather,
        onCheckedChange = { v -> update { it.copy(weatherMotion = v) } },
        title = "天气动效",
        summary = "背景里的太阳、云、雨雪动起来；系统移除动画或省电模式时总是静止",
        enabled = ui.weather)
  }
  // 返回手势是安卓的设置（iOS 用系统自己的侧滑返回）
  if (showGestures) section("手势") {
    val ui = LocalUiSettings.current
    val update = LocalUpdateUi.current
    SwitchPreference(
        checked = ui.predictiveBack && predictiveOk,
        onCheckedChange = { v -> update { it.copy(predictiveBack = v) } },
        title = "预测性返回手势",
        summary = if (predictiveOk) "启用对预测性返回手势的支持（切换后页面会重新载入）" else "需要 Android 14 及以上",
        enabled = predictiveOk)
    SwitchPreference(
        checked = ui.swipeBack,
        onCheckedChange = { v -> update { it.copy(swipeBack = v) } },
        title = "横移返回手势",
        summary = "从屏幕左边缘横移返回上一页")
  }
  section("显示") { ScalePreference() }
}

/** 界面缩放：滑块 80%～110%，点右侧数字可直接输入 */
@Composable
private fun ScalePreference() {
  val ui = LocalUiSettings.current
  val update = LocalUpdateUi.current
  // 拖动时只更新数字，松手再应用（避免整个界面边拖边重排）
  var dragging by remember { mutableStateOf<Float?>(null) }
  val shown = dragging ?: ui.uiScale
  var showInput by remember { mutableStateOf(false) }
  ArrowPreference(
      title = "界面缩放",
      summary = "调整全局显示比例",
      endActions = { Text("${(shown * 100).roundToIntSafe()}%", fontSize = 15.sp, color = MiuixTheme.colorScheme.onSurfaceVariantActions) },
      onClick = { showInput = true },
      bottomAction = {
        top.yukonga.miuix.kmp.basic.Slider(
            value = shown,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
              dragging?.let { v -> update { it.copy(uiScale = v) } }
              dragging = null
            },
            valueRange = UiSettings.MIN_SCALE..UiSettings.MAX_SCALE,
            showKeyPoints = true,
            keyPoints = listOf(0.8f, 0.9f, 1.0f, 1.1f),
            magnetThreshold = 0.03f,
            modifier = Modifier.padding(top = 12.dp))
      })
  val backdrop = LocalPageBackdrop.current
  var text by remember(showInput) { mutableStateOf("${(ui.uiScale * 100).roundToIntSafe()}") }
  top.yukonga.miuix.kmp.glass.GlassDialog(
      onDismissRequest = { showInput = false },
      show = showInput,
      backdrop = backdrop,
      title = "界面缩放",
      summary = "输入 80～110 之间的百分比") {
        Column {
          TextField(
              text,
              { v -> text = v.filter { it.isDigit() }.take(3) },
              label = "百分比",
              singleLine = true,
              keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
              trailingIcon = { Text("%", modifier = Modifier.padding(horizontal = 16.dp), color = MiuixTheme.colorScheme.onSurfaceVariantActions) },
              modifier = Modifier.fillMaxWidth())
          Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            top.yukonga.miuix.kmp.glass.GlassDialogButton(onClick = { showInput = false }, modifier = Modifier.weight(1f)) {
              Text("取消", style = MiuixTheme.textStyles.button)
            }
            top.yukonga.miuix.kmp.glass.GlassDialogButton(
                onClick = {
                  text.toIntOrNull()?.let { p -> update { it.copy(uiScale = p / 100f) } }
                  showInput = false
                },
                modifier = Modifier.weight(1f),
                role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary) {
                  Text("确定", style = MiuixTheme.textStyles.button)
                }
          }
        }
      }
}

private fun Float.roundToIntSafe(): Int = if (isFinite()) kotlin.math.round(this).toInt() else 100
