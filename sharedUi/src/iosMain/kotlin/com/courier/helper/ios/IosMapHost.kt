package com.courier.helper.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.UIKitView
import com.courier.helper.logic.AmapKey
import com.courier.helper.ui.MapController
import com.courier.helper.ui.isDark
import com.courier.helper.ui.services
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSBundle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 地图加载状态：LOADING 等待中、LOADED 画出来了、SLOW 超时但说不准（只给一个小按钮）、FAILED 确定没出来（盖住黑块并说明原因） */
private enum class MapLoad { LOADING, LOADED, SLOW, FAILED }

/** 看门狗等多久：地图视图挂上窗口后，这么久还没收到「加载完成」就当作没画出来 */
private const val WATCHDOG_MS = 4_000L

/**
 * iOS 的地图界面：高德 MAMapView 放进 Compose，外加「黑屏 / 加载失败」的兜底（安卓版的地图不走这里）。
 * 以前地图没画出来时只是一块黑的，用户不知道怎么回事；现在：
 * - 地图视图没挂到窗口 / 大小是 0，或高德报告加载失败：盖一层不透明的说明（原因、Bundle ID、Key 检测结果）+「重新加载地图」；
 * - 视图在窗口里却一直没收到「加载完成」：先自动换一张新地图（每个页面只一次），还不行就在地图上给一个小的「重新加载」，
 *   同时查一次 Key，Key 和这个安装包（Bundle ID）对不上时直接说出来。
 * 「重新加载」= 换一个新的 MAMapView（页面上的标记、线由调用方在 onReady 里重新加）。
 */
@Composable
internal fun IosMapHost(amap: AmapBridge, modifier: Modifier, onRelease: () -> Unit, onReady: (MapController) -> Unit) {
  var generation by remember { mutableIntStateOf(0) }
  // 自动重新加载的次数：每个页面只自动重来一次，之后交给用户手动点，避免反复闪
  val autoLeft = remember { intArrayOf(1) }
  // key：换 generation 时整块重建（旧地图先 onRelease + destroy，再建新的）
  key(generation) { MapBody(amap, modifier, onRelease, onReady, autoLeft) { generation++ } }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
private fun MapBody(amap: AmapBridge, modifier: Modifier, onRelease: () -> Unit, onReady: (MapController) -> Unit, autoLeft: IntArray, onReload: () -> Unit) {
  val map = remember { amap.createMap() }
  val release by rememberUpdatedState(onRelease)
  val reload by rememberUpdatedState(onReload)
  val app = services()
  val dark = isDark()
  var load by remember { mutableStateOf(MapLoad.LOADING) }
  var reason by remember { mutableStateOf<String?>(null) }
  // 这张地图会不会报告状态（真机的高德地图会，模拟器的替代地图不会）
  var reports by remember { mutableStateOf(false) }
  // 引擎初始化完成（但底图还没出来）：此时再等不到「底图加载完成」，多半是画面黑了，直接给手动重新加载
  var inited by remember { mutableStateOf(false) }
  LaunchedEffect(dark) { map.setNight(dark) }
  DisposableEffect(map) {
    reports =
        map.setStatusListener(
            object : AmapMapStatusListener {
              override fun onStatus(state: Int, message: String?) {
                when (state) {
                  AmapMapStatusListener.INIT -> inited = true
                  // 后来又加载好了（比如网络恢复）：撤掉说明
                  AmapMapStatusListener.LOADED -> {
                    load = MapLoad.LOADED
                    reason = null
                  }
                  AmapMapStatusListener.FAILED -> {
                    if (load != MapLoad.LOADED) {
                      load = MapLoad.FAILED
                      reason = message
                    }
                  }
                }
              }
            })
    onReady(IosMapController(map))
    onDispose {
      map.setStatusListener(null)
      release()
      map.destroy()
    }
  }
  // 看门狗：等「加载完成」；超时后看地图视图的状态决定怎么办
  LaunchedEffect(map) {
    var waited = 0L
    while (load == MapLoad.LOADING && waited < WATCHDOG_MS) {
      delay(250)
      waited += 250
    }
    if (load != MapLoad.LOADING) return@LaunchedEffect
    val v = map.view
    val empty = v.bounds.useContents { size.width < 1.0 || size.height < 1.0 }
    when {
      // 视图没挂到窗口或大小为 0：排版没给它空间，这是确定的故障
      v.window == null || empty -> {
        load = MapLoad.FAILED
        reason = "地图视图没有显示出来"
      }
      // 没有状态信号（模拟器）：说不准，不打扰
      !reports -> {}
      // 引擎已初始化、底图却没出来：多半是黑屏。地图本身没坏（可能只是慢），不自动重建，直接给小按钮让用户点
      inited -> load = MapLoad.SLOW
      // 视图在窗口里、大小正常，但引擎都没起来：自动换一张新地图（只一次）
      autoLeft[0] > 0 -> {
        autoLeft[0]--
        reload()
      }
      else -> load = MapLoad.SLOW
    }
  }
  // 说不准的时候顺便查一次 Key：Key 和 Bundle ID 对不上时地图是不会有底图的，直接把原因说出来
  LaunchedEffect(load) {
    if (load != MapLoad.SLOW) return@LaunchedEffect
    if (app.prefs.amapKey.isBlank()) {
      reason = "还没填高德 Key"
      load = MapLoad.FAILED
      return@LaunchedEffect
    }
    val code = withTimeoutOrNull(8_000) { app.checkAmapKey() }
    // checkAmapKey 返回 null = 正常；超时也返回 null，两种都保持小按钮
    if (code != null && code in KEY_PROBLEM_CODES) load = MapLoad.FAILED
  }
  Box(modifier) {
    UIKitView(factory = { map.view }, modifier = Modifier.fillMaxSize())
    when (load) {
      MapLoad.FAILED -> MapFailed(reason, onReload)
      MapLoad.SLOW -> ReloadChip("地图空白？点这里重新加载", onReload, Modifier.align(Alignment.TopCenter).padding(top = statusTop() + 64.dp))
      else -> {}
    }
  }
}

/** 说明 Key 本身有问题的高德错误码（见 [AmapKey.explain]） */
private val KEY_PROBLEM_CODES = setOf(1001, 1002, 1008, 1012, 1013, 1903)

@Composable
private fun statusTop() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

/** 地图没出来：盖住黑块，说清原因（Key 检测结果、Bundle ID）并给「重新加载」 */
@Composable
private fun MapFailed(reason: String?, onReload: () -> Unit) {
  val app = services()
  val bundle = NSBundle.mainBundle.bundleIdentifier.orEmpty()
  val hasKey = app.prefs.amapKey.isNotBlank()
  // 用 Key 实际查一次：高德返回的错误码能分出「Key 和 Bundle ID 对不上」「没联网」等
  var keyLine by remember { mutableStateOf(if (hasKey) "正在检测 Key…" else "还没填高德 Key：到「我的 → 设置 → 高德 Key」填写") }
  var fix by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(hasKey) {
    if (!hasKey) return@LaunchedEffect
    val result = withTimeoutOrNull(8_000) { runCatching { app.checkAmapKey() } }
    if (result == null) {
      keyLine = "Key 检测超时，可能没联网"
      fix = "5G 下打不开的话，到系统「设置 → 蜂窝网络」里给派件助手打开开关。"
      return@LaunchedEffect
    }
    val code = result.getOrNull()
    if (result.isFailure) {
      keyLine = "Key 检测失败"
    } else if (code == null) {
      keyLine = "Key 检测正常：服务可用，问题多半在网络或显示上"
      fix = "5G 下打不开的话，到系统「设置 → 蜂窝网络」里给派件助手打开开关；也可以点下面重新加载。"
    } else {
      val p = AmapKey.explain(code.takeIf { it >= 0 }, app.keyPlatform)
      keyLine = p.title
      fix = p.fix
    }
  }
  Box(
      Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background).pointerInput(Unit) { detectTapGestures {} },
      contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.padding(start = 32.dp, end = 32.dp, top = statusTop() + 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("地图没有加载出来", fontSize = 17.sp, color = MiuixTheme.colorScheme.onSurface)
              Text(keyLine, fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, textAlign = TextAlign.Center)
              fix?.let { Text(it, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, textAlign = TextAlign.Center) }
              Text("Bundle ID：$bundle", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, textAlign = TextAlign.Center)
              if (!reason.isNullOrBlank()) Text("原因：$reason", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, textAlign = TextAlign.Center)
              ReloadChip("重新加载地图", onReload, Modifier.padding(top = 6.dp))
            }
      }
}

@Composable
private fun ReloadChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Box(
      modifier.clip(RoundedCornerShape(20.dp)).background(MiuixTheme.colorScheme.primary).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
      contentAlignment = Alignment.Center) {
        Text(text, fontSize = 14.sp, color = MiuixTheme.colorScheme.onPrimary)
      }
}
