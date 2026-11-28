package com.courier.helper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.courier.helper.ResultKeys
import com.courier.helper.logic.GeoPoint
import com.courier.helper.ui.theme.Red
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 地图选点：拖动地图让中心红点对准收件位置 */
@Composable
fun MapPickScreen(nav: NavController, lat: Double?, lng: Double?) {
  val safe = rememberSafeNav(nav)
  val app = services()
  val pf = platform()
  val views = platformViews()
  val scope = rememberCoroutineScope()
  var map by remember { mutableStateOf<MapController?>(null) }
  var center by remember { mutableStateOf(if (lat != null && lng != null) GeoPoint(lat, lng) else null) }
  var address by remember { mutableStateOf("") }
  var job by remember { mutableStateOf<Job?>(null) }
  // 地图初次加载时视野在默认位置（北京），只有带了初始坐标、定位成功或用户拖动过之后才算选好了位置
  var confirmed by remember { mutableStateOf(lat != null && lng != null) }
  // 拖动地图时定位针抬起，停下后落下
  var moving by remember { mutableStateOf(false) }

  val enableLocation =
      rememberPermissionRunner(Permission.LOCATION, deniedMsg = "未授予定位权限，请手动拖动地图") {
        map?.showMyLocation()
        if (lat == null) {
          scope.launch {
            runCatching { app.geo.currentLocation() }
                .onSuccess {
                  map?.moveTo(it, 17f)
                  confirmed = true
                }
          }
        }
      }

  LaunchedEffect(map) { if (map != null) enableLocation() }

  PlainPage(title = "地图选点", onBack = { safe.back() }) { pad ->
    Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
      Box(Modifier.weight(1f).fillMaxWidth()) {
        views.Map(Modifier.fillMaxSize(), onRelease = { map = null }) { m ->
          map = m
          m.setControls(zoomButtons = false, rotate = true, myLocationButton = true)
          if (lat != null && lng != null) m.moveTo(GeoPoint(lat, lng), 17f)
          m.onTouch { confirmed = true }
          m.onCameraMove { g, isMoving ->
            moving = isMoving
            if (!isMoving) {
              center = g
              job?.cancel()
              job = scope.launch {
                delay(300)
                address = app.geo.reverseGeocode(g)
              }
            }
          }
        }
        // 中心定位针（针尖对准地图中心）
        MapPin(moving, Modifier.align(Alignment.Center))
      }
      Column(Modifier.background(MiuixTheme.colorScheme.surface).navigationBarsPadding().padding(16.dp)) {
        // 地址变化时淡入
        androidx.compose.animation.AnimatedContent(
            address,
            transitionSpec = { androidx.compose.animation.fadeIn(Motion.standard()).togetherWith(androidx.compose.animation.fadeOut(Motion.standard())) },
            label = "pickAddress") { a ->
              Row(verticalAlignment = Alignment.CenterVertically) {
                com.courier.helper.ui.icons.CIcon(com.courier.helper.ui.icons.Ic.Pin, null, size = 20.dp, tint = MiuixTheme.colorScheme.onSurface, accent = Red)
                Text(
                    a.ifBlank { "拖动地图选择收件位置" },
                    fontSize = 16.sp,
                    color = if (a.isBlank()) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 6.dp))
              }
            }
        PrimaryButton(
            "使用这个位置",
            onClick = {
              val c = center?.takeIf { confirmed } ?: return@PrimaryButton pf.toast("请先拖动地图选择位置")
              // 先写地址再写坐标：接收方收到坐标时读取地址
              safe.backWithResult(ResultKeys.PICKED_ADDRESS to address, ResultKeys.PICKED to doubleArrayOf(c.lat, c.lng))
            },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            icon = com.courier.helper.ui.icons.Ic.Check)
      }
    }
  }
}

/**
 * 地图中心的定位针：针尖对准地图中心。拖动时抬起（下方影子变小），停下时弹性落下。
 */
@Composable
private fun MapPin(lifted: Boolean, modifier: Modifier = Modifier) {
  val lift by androidx.compose.animation.core.animateFloatAsState(
      if (lifted) 1f else 0f,
      if (lifted) Motion.standard() else androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 600f),
      label = "pinLift")
  val outline = com.courier.helper.ui.icons.Ic.Pin.parts[0].path
  androidx.compose.foundation.Canvas(modifier.size(48.dp, 96.dp)) {
    val s = size.width / 24f
    val tipY = size.height / 2
    // 影子：针抬起时变小变淡
    val shadowW = (10f - 4f * lift) * s
    drawOval(
        Color.Black.copy(alpha = 0.25f - 0.12f * lift),
        topLeft = androidx.compose.ui.geometry.Offset(size.width / 2 - shadowW / 2, tipY - 1.5f * s),
        size = androidx.compose.ui.geometry.Size(shadowW, 3f * s))
    // 针：路径里针尖在 (12, 21)，平移到中心上方
    val dy = tipY - 21f * s - lift * 12.dp.toPx()
    translate(0f, dy) {
      scale(s, s, pivot = androidx.compose.ui.geometry.Offset.Zero) {
        drawPath(outline, Red)
        drawPath(outline, Color.White, style = androidx.compose.ui.graphics.drawscope.Stroke(1.4f))
        drawCircle(Color.White, radius = 2.6f, center = androidx.compose.ui.geometry.Offset(12f, 10f))
      }
    }
  }
}
