package com.courier.helper.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.logic.AmapKey
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.Ic
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

// ================= 检测 =================

/** Key 检测状态：没检测 / 正在检测 / 可以用 / 有问题 */
sealed interface KeyStatus {
  data object Unchecked : KeyStatus

  data object Checking : KeyStatus

  data object Ok : KeyStatus

  data class Bad(val problem: AmapKey.Problem) : KeyStatus
}

/** 保存 Key 并实际查一次地址，看能不能用 */
suspend fun saveAndCheckKey(app: AppServices, key: String): KeyStatus {
  app.prefs.amapKey = key
  app.applyAmapKey(app.prefs.amapKey)
  if (key.isBlank()) return KeyStatus.Unchecked
  val code = app.checkAmapKey() ?: return KeyStatus.Ok
  return KeyStatus.Bad(AmapKey.explain(code.takeIf { it >= 0 }, app.keyPlatform))
}

fun openAmapConsole(pf: PlatformActions) = pf.openUrl(AmapKey.CONSOLE_URL)

fun copyText(cb: androidx.compose.ui.platform.ClipboardManager, pf: PlatformActions, label: String, value: String) {
  cb.setText(androidx.compose.ui.text.AnnotatedString(value))
  pf.toast("已复制$label")
}

/** 剪贴板里的 Key（微信转发常带着别的字，取出 32 位的那一串） */
fun clipboardKey(cb: androidx.compose.ui.platform.ClipboardManager): String? {
  val text = cb.getText()?.text.orEmpty()
  return AmapKey.findIn(text) ?: text.trim().takeIf { it.isNotBlank() && it.length <= 64 }
}

// ================= 组件 =================

/** 一行可复制的值（SHA1、包名） */
@Composable
fun CopyRow(label: String, value: String, modifier: Modifier = Modifier) {
  val cb = androidx.compose.ui.platform.LocalClipboardManager.current
  val pf = platform()
  Row(
      modifier.fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .background(MiuixTheme.colorScheme.surface)
          .outdoorOutline(RoundedCornerShape(12.dp))
          .border(1.dp, MiuixTheme.colorScheme.dividerLine, RoundedCornerShape(12.dp))
          .clickable { copyText(cb, pf, label, value) }
          .padding(start = 12.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
      verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text(label, fontSize = 12.sp, color = inkSoft())
          Text(value, fontSize = 13.sp, fontFamily = FontFamily.Monospace, lineHeight = 18.sp)
        }
        ToneChip("复制", Tone.INFO, icon = Ic.Copy, modifier = Modifier.padding(start = 8.dp))
      }
}

/** 申请 Key 时要填的项（这台手机的值）：安卓是 SHA1 和包名，iOS 是 Bundle ID */
@Composable
fun SigningValues(modifier: Modifier = Modifier) {
  val ids = services().keyPlatform.ids
  Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    ids.forEach { (label, value) -> CopyRow(if (label == "PackageName") "PackageName（包名）" else label, value) }
  }
}

/** 检测结果卡：可以用 / 有问题（说清楚怎么改） */
@Composable
fun KeyStatusCard(status: KeyStatus, hasKey: Boolean, onRecheck: () -> Unit, modifier: Modifier = Modifier) {
  val pf = platform()
  val (kind, title, detail) =
      when (status) {
        KeyStatus.Ok -> Triple(Tone.OK, "可以用了", "刚检测过：地图、定位核对、路线规划都正常")
        KeyStatus.Checking -> Triple(Tone.INFO, "正在检测…", "查一次地址，看这个 Key 能不能用")
        is KeyStatus.Bad -> Triple(Tone.DANGER, "这个 Key 用不了", status.problem.title)
        KeyStatus.Unchecked ->
            if (hasKey) Triple(Tone.OK, "已填写高德 Key", "点「保存并检测」确认能不能用")
            else Triple(Tone.DANGER, "还没有填写高德 Key", "没有 Key 时地图不显示，也不能定位核对和规划路线")
      }
  val c = tonePanelColors(kind)
  Column(modifier.fillMaxWidth().tonePanel(kind, RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(44.dp).clip(CircleShape).background(toneInk(kind)), contentAlignment = Alignment.Center) {
        if (status == KeyStatus.Checking) top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator(color = Color.White, size = 22.dp)
        else CIcon(if (kind == Tone.DANGER) Ic.Exception else if (kind == Tone.OK) Ic.Check else Ic.Key, null, size = 22.dp, tint = if (isDark()) tone(kind).bg else Color.White)
      }
      Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.fg)
        Text(detail, fontSize = 13.sp, color = c.fg)
      }
    }
    if (status is KeyStatus.Bad) {
      Text(status.problem.fix, fontSize = 14.sp, lineHeight = 21.sp, color = c.fg)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (status.problem.signature) PrimaryButton("打开高德控制台", onClick = { openAmapConsole(pf) }, modifier = Modifier.weight(1f), icon = Ic.Share, height = 44.dp)
        SecondaryButton("重新检测", onClick = onRecheck, modifier = Modifier.weight(1f), height = 44.dp)
      }
    }
  }
}

/**
 * 填 Key：输入框 + 粘贴 + 扫同事的二维码 + 保存并检测（设置页、引导页共用）。
 * [onStatus] 每次检测完回调。
 */
@Composable
fun KeyEditor(status: KeyStatus, onStatus: (KeyStatus) -> Unit, modifier: Modifier = Modifier) {
  val app = services()
  val pf = platform()
  val cb = androidx.compose.ui.platform.LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  var key by remember { mutableStateOf(app.prefs.amapKey) }
  var scanning by remember { mutableStateOf(false) }
  fun check(k: String) {
    key = k.trim()
    onStatus(KeyStatus.Checking)
    scope.launch { onStatus(saveAndCheckKey(app, key)) }
  }
  val askCamera = rememberPermissionRunner(Permission.CAMERA, deniedMsg = "需要相机权限才能扫二维码") { scanning = true }
  Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    LabeledField(
        key,
        { key = it.trim() },
        label = "高德 Key",
        hint = "32 位字母和数字",
        error = (status as? KeyStatus.Bad)?.problem?.title?.takeIf { key.isNotBlank() }?.let { "检测没通过" },
        modifier = Modifier.fillMaxWidth(),
        trailing = {
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.touchTarget().clip(RoundedCornerShape(20.dp)).background(softFill()).clickable {
                  val k = clipboardKey(cb)
                  if (k == null) pf.toast("剪贴板里没有 Key") else check(k)
                }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                  CIcon(Ic.Paste, null, size = 16.dp)
                  Text(" 粘贴", fontSize = 13.sp)
                }
            Box(
                Modifier.touchTarget().size(40.dp).clip(CircleShape).background(softFill()).clickable { askCamera() }.semantics { contentDescription = "扫同事的二维码" },
                contentAlignment = Alignment.Center) { CIcon(Ic.Scan, null, size = 18.dp) }
          }
        })
    PrimaryButton(
        if (status is KeyStatus.Bad) "保存并重新检测" else "保存并检测",
        onClick = { check(key) },
        modifier = Modifier.fillMaxWidth(),
        icon = Ic.Check,
        loading = status == KeyStatus.Checking,
        height = 48.dp)
  }
  if (scanning) {
    platformViews().QrScanDialog(
        onResult = { raw ->
          scanning = false
          val k = AmapKey.fromQr(raw)
          if (k == null) pf.toast("这不是高德 Key 的二维码") else check(k)
        },
        onDismiss = { scanning = false })
  }
}

// ================= 二维码 =================

/** 分享给同事：出示二维码，同事在引导页或「地图与定位」里扫一下就填好 */
@Composable
fun KeyQrDialog(show: Boolean, key: String, onDismiss: () -> Unit) {
  WindowDialog(show = show, title = "分享给同事", summary = "同事打开「我的 → 地图与定位」点扫码图标，扫这个二维码就填好了", onDismissRequest = onDismiss) {
    val bmp = remember(key) { runCatching { qrImage(AmapKey.toQr(key)) }.getOrNull() }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
      if (bmp != null) {
        Image(bmp, contentDescription = "高德 Key 二维码", modifier = Modifier.size(240.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(8.dp))
      }
      Text("只给本网点的同事看，别发到群里", fontSize = 13.sp, color = inkSoft(), modifier = Modifier.padding(top = 10.dp))
      top.yukonga.miuix.kmp.basic.TextButton(text = "关闭", onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
    }
  }
}

// ================= 教程 =================

/** 5 步申请高德 Key（样稿 ㊸）。[onPaste] 最后一步「粘贴 Key 并检测」 */
@Composable
fun KeyTutorial(onPaste: () -> Unit, modifier: Modifier = Modifier, status: KeyStatus = KeyStatus.Unchecked, onRecheck: () -> Unit = {}) {
  val pf = platform()
  val kp = services().keyPlatform
  val android = kp.name.startsWith("Android")
  Column(modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
    Text(
        buildAnnotatedString {
          append("免费，约 5 分钟。手机上能做，在电脑上更方便。")
          withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)) { append("一个网点只要申请一次") }
          append("，同一个安装包大家共用。")
        },
        fontSize = 15.sp,
        lineHeight = 23.sp,
        color = inkSoft())
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      PrimaryButton("打开高德控制台", onClick = { openAmapConsole(pf) }, modifier = Modifier.weight(1f), icon = Ic.Share, height = 44.dp)
      SecondaryButton("发到电脑", onClick = { pf.shareText("高德 Key 申请", AmapKey.computerNote(kp)) }, modifier = Modifier.weight(1f), icon = Ic.Copy, height = 44.dp)
    }
    TutorialStep(1, "登录高德开放平台", "打开 console.amap.com，用手机号登录。第一次会让你注册成开发者，按提示填好（个人开发者就行）。") {
      Sketch {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("登录 / 注册", fontSize = 12.sp, fontWeight = FontWeight.Bold)
          SketchBox("手机号", Modifier.width(180.dp))
          Box(Modifier.width(180.dp).clip(RoundedCornerShape(6.dp)).background(brand()).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
            Text("获取验证码并登录", fontSize = 11.sp, color = Color.White)
          }
        }
      }
    }
    TutorialStep(2, "创建一个应用", "左边点「应用管理 → 我的应用」，右上角「创建新应用」。名称填「网点派件助手」，类型随便选。") {
      Sketch {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          Mark("应用管理")
          Text("→", fontSize = 11.sp)
          Mark("我的应用")
          Text("→", fontSize = 11.sp)
          Mark("创建新应用")
        }
        Text("应用名称：网点派件助手　类型：随便选一个", fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
      }
    }
    TutorialStep(3, "给应用添加 Key", "在刚建的应用上点「添加 Key」，服务平台一定要选 ${kp.name}（不是 Web 服务）。") {
      Sketch {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("网点派件助手", fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
          Mark("添加 Key")
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          Text("服务平台：", fontSize = 11.sp)
          SketchBox("Web 服务")
          ToneChip("● ${kp.name}", Tone.INFO)
        }
      }
    }
    TutorialStep(
        4,
        if (android) "填安全码和包名" else "填 ${kp.ids.first().first}",
        "Key 名称随便填。${kp.idLabels}照下面复制，一个字都不能错；${if (android) "调试版可以不填。" else ""}勾选同意协议后提交。") {
      Column(
          Modifier.padding(top = 10.dp).fillMaxWidth().tonePanel(Tone.INFO, RoundedCornerShape(14.dp)).padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("这台手机上的值（点复制，粘到高德的表单里）", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = tonePanelColors(Tone.INFO).fg)
            SigningValues()
          }
    }
    TutorialStep(5, "复制 Key，回来粘贴", "提交后应用下面会出现一串 Key，复制它，回到这里粘贴。会自动检测能不能用。", last = true) {
      PrimaryButton("粘贴 Key 并检测", onClick = onPaste, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), icon = Ic.Paste, height = 46.dp, loading = status == KeyStatus.Checking)
      if (status != KeyStatus.Unchecked && status != KeyStatus.Checking) KeyStatusCard(status, hasKey = true, onRecheck = onRecheck, modifier = Modifier.padding(top = 10.dp))
    }
    Column(
        Modifier.padding(top = 22.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(softFill()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("常见问题", fontSize = 15.sp, fontWeight = FontWeight.Bold)
          Faq(Ic.Exception, toneInk(Tone.WARN), "提示 Key 和签名不匹配", if (android) "多半是 SHA1 或包名填错、少了冒号，或选成了 Web 服务。回高德控制台改一下就行，不用重新申请。" else "多半是 Bundle ID 填错，或服务平台选成了 Web 服务。回高德控制台改一下就行，不用重新申请。")
          Faq(Ic.User, brand(), "同事怎么用", "在「我的 → 地图与定位」点「分享给同事」，同事扫二维码就填好了。")
          Faq(Ic.Parcel, toneInk(Tone.OK), "每天的额度", "个人开发者的免费额度一般够一个网点日常派件用；件特别多时到高德控制台申请提额。")
        }
  }
}

@Composable
private fun TutorialStep(n: Int, title: String, desc: String, last: Boolean = false, extra: @Composable ColumnScope.() -> Unit) {
  Row(Modifier.padding(top = 22.dp).fillMaxWidth()) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.size(30.dp).clip(CircleShape).background(brand()), contentAlignment = Alignment.Center) {
        Text("$n", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
      }
    }
    Column(Modifier.weight(1f).padding(start = 12.dp)) {
      Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
      Text(desc, fontSize = 14.sp, lineHeight = 22.sp, color = inkSoft(), modifier = Modifier.padding(top = 4.dp))
      extra()
    }
  }
}

/** 高德控制台的简化示意（不是真实截图） */
@Composable
private fun Sketch(content: @Composable ColumnScope.() -> Unit) {
  Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, MiuixTheme.colorScheme.dividerLine, RoundedCornerShape(12.dp)).background(MiuixTheme.colorScheme.surface)) {
    Row(Modifier.fillMaxWidth().background(softFill()).padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
      repeat(3) { Box(Modifier.padding(end = 4.dp).size(7.dp).clip(CircleShape).background(MiuixTheme.colorScheme.dividerLine)) }
      Text("console.amap.com", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = inkSoft(), modifier = Modifier.padding(start = 6.dp))
    }
    Column(Modifier.fillMaxWidth().padding(10.dp), content = content)
  }
}

@Composable
private fun SketchBox(text: String, modifier: Modifier = Modifier) {
  Text(
      text,
      fontSize = 11.sp,
      color = inkSoft(),
      modifier = modifier.clip(RoundedCornerShape(5.dp)).border(1.dp, MiuixTheme.colorScheme.dividerLine, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 3.dp))
}

/** 示意图里要点的地方：琥珀色高亮 */
@Composable
private fun Mark(text: String) {
  val c = tone(Tone.WARN)
  Text(text, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = c.fg, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(c.bg).padding(horizontal = 5.dp, vertical = 1.dp))
}

@Composable
private fun Faq(icon: com.courier.helper.ui.icons.CourierIcon, color: Color, q: String, a: String) {
  Row {
    CIcon(icon, null, size = 17.dp, tint = color, modifier = Modifier.padding(top = 3.dp))
    Text(
        buildAnnotatedString {
          withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(q) }
          append("：$a")
        },
        fontSize = 14.sp,
        lineHeight = 21.sp,
        modifier = Modifier.padding(start = 8.dp))
  }
}



/** 教程页（「我的 → 地图与定位 → 怎么申请 Key？」） */
@Composable
fun KeyTutorialScreen(onBack: () -> Unit) {
  val app = services()
  val pf = platform()
  val cb = androidx.compose.ui.platform.LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  var status by remember { mutableStateOf<KeyStatus>(KeyStatus.Unchecked) }
  fun check(k: String) {
    status = KeyStatus.Checking
    scope.launch { status = saveAndCheckKey(app, k) }
  }
  ListPage(title = "申请高德 Key", onBack = onBack) {
    item(key = "tutorial") {
      KeyTutorial(
          onPaste = { clipboardKey(cb)?.let(::check) ?: pf.toast("剪贴板里没有 Key，先在高德控制台复制") },
          status = status,
          onRecheck = { check(app.prefs.amapKey) },
          modifier = Modifier.padding(bottom = 16.dp))
    }
  }
}
