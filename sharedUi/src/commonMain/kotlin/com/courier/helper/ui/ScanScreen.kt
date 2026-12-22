package com.courier.helper.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.courier.helper.ResultKeys
import com.courier.helper.Routes
import com.courier.helper.data.nowMillis
import com.courier.helper.logic.AddressParser
import com.courier.helper.logic.ScanAim
import com.courier.helper.recognize.RecognizeStats
import com.courier.helper.recognize.ScanResult
import com.courier.helper.recognize.toScanResult
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.DrawInIcon
import com.courier.helper.ui.icons.Ic
import kotlin.time.TimeSource
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop

/** 横屏且不是手机竖屏宽度（平板横屏、折叠屏展开横放）：扫码页把控件放到右侧一列 */
@Composable
private fun wideLandscape(): Boolean {
  val size = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
  return size.width > size.height && widthClass() != WidthClass.COMPACT
}

@Composable
fun ScanScreen(nav: NavController, mode: ScanMode, date: String = "", tag: String = "") {
  val safe = rememberSafeNav(nav)
  val app = services()
  val pf = platform()
  val scope = rememberCoroutineScope()
  var camera by remember { mutableStateOf<CameraControl?>(null) }
  var torch by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  var hint by remember { mutableStateOf("") }
  var done by remember { mutableStateOf(false) }
  // 连续两帧识别到同一个码才接受，避免误读
  var lastCode by remember { mutableStateOf("") }
  // 对准检查：面单摆正、大小合适、在框中间、拿稳了才自动拍
  val aim = remember { ScanAim() }
  var aimBad by remember { mutableStateOf(false) }
  // 连续扫码登记：核对通过的件在本页直接保存，扫码页不关闭
  val session = mode == ScanMode.BARCODE && date.isNotBlank()
  // 本页已处理过的运单号：面单还在镜头里时不重复处理
  val processed = remember { mutableSetOf<String>() }
  var sound by remember { mutableStateOf(app.prefs.scanSound) }
  // 同一个云端错误只提示一次（例如额度用完后每件都会失败）
  var lastCloudError by remember { mutableStateOf<String?>(null) }
  // 刚登记成功：取景框变绿
  var flash by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(flash) {
    if (flash != null) {
      kotlinx.coroutines.delay(1_500)
      flash = null
    }
  }

  fun finish(result: ScanResult) {
    if (done) return
    done = true
    result.mode = mode.name
    // 打开相机时带的用途（如「拍照即送达」），原样带回给上一页
    if (tag.isNotBlank()) result.tag = tag
    safe.backWithResult(ResultKeys.SCAN to result.toJson())
  }

  /** 连续扫码：核对通过直接保存，有问题回登记页核对 */
  fun handle(result: ScanResult) {
    result.cloudError?.let { e ->
      if (e != lastCloudError) pf.toast("$e，已改用本机识别")
      lastCloudError = e
      result.cloudError = null
    }
    scope.launch {
      hint = "正在核对…"
      val r =
          try {
            quickRegister(app, result, date)
          } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            // 用户按了返回：不再提示
            throw e
          } catch (e: Exception) {
            QuickResult.Review(result, "出错了：${e.message}")
          }
      when (r) {
        is QuickResult.Saved -> {
          processed += r.parcel.waybillNo
          ScanSession.saved(r.parcel, reviewed = false)
          if (sound) pf.beep(ok = true)
          flash = r.parcel.name
          hint = ""
          busy = false
        }
        is QuickResult.Duplicate -> {
          processed += r.waybillNo
          if (sound) pf.beep(ok = false)
          pf.toast("运单 ${r.waybillNo} 已登记过（派送日 ${r.date}）")
          hint = ""
          busy = false
        }
        is QuickResult.Review -> {
          // 关了「核对无误自动保存」时每件都要核对，是正常流程，不用报错音
          if (sound) pf.beep(ok = !app.prefs.autoSave)
          pf.toast(if (r.reason.endsWith("保存")) r.reason else "${r.reason}，请核对")
          r.result.review = r.reason
          finish(r.result)
        }
      }
    }
  }

  /** 拍下当前画面并识别（条码 + 收件信息），拍照失败时仍返回已识别的条码 */
  fun captureAndRecognize(barcode: String?) {
    // 用户已按返回（页面在退出动画中）时，迟到的识别回调不再拍照
    if (busy || done || !safe.isCurrent) return
    val cam = camera ?: return
    busy = true
    hint = when {
      mode == ScanMode.PROOF -> "正在保存照片…"
      barcode != null -> "已识别运单号，正在读取收件信息…"
      else -> "正在识别面单…"
    }
    val shotAt = TimeSource.Monotonic.markNow()
    cam.capture(
        onSaved = { file ->
          RecognizeStats.captureMs = shotAt.elapsedNow().inWholeMilliseconds
          RecognizeStats.geocodeMs = 0
          RecognizeStats.at = nowMillis()
          scope.launch {
            if (mode == ScanMode.PROOF) {
              val path = runCatching { app.recognizer.savePhoto(file) }.getOrNull()
              if (path == null) {
                pf.toast("保存照片失败，请重拍")
                busy = false
                hint = ""
              } else finish(ScanResult(photo = path))
              return@launch
            }
            // 预览里已扫出运单号：照片里不用再扫条码
            val scan = runCatching { app.recognizer.recognizeCapture(file, knownBarcode = barcode) }.getOrNull()
            if (scan == null && barcode == null) {
              pf.toast("识别失败，请重拍")
              busy = false
              hint = ""
              return@launch
            }
            if (session) handle(scan.toScanResult(barcode)) else finish(scan.toScanResult(barcode))
          }
        },
        onError = { msg ->
          if (barcode != null) {
            if (session) handle(null.toScanResult(barcode)) else finish(null.toScanResult(barcode))
          } else {
            pf.toast("拍照失败：$msg")
            busy = false
            hint = ""
          }
        })
  }

  /** 预览里的一帧扫码结果 */
  fun onFrame(f: CameraFrame) {
    val v = f.waybill
    if (v == null) {
      // 画面里没有条码了：清掉对准提示
      aim.reset()
      if (aimBad || hint.startsWith("拿稳")) hint = ""
      aimBad = false
    }
    if (v == null || busy || done) return
    if (AddressParser.normalizeWaybill(v) in processed) {
      if (flash == null) hint = "这件已扫过，请换下一件"
    } else if (camera?.canCapture == true) {
      // 要拍照识别文字：面单摆正、大小合适、在框中间并拿稳了才拍（样例：歪着拍容易认错）
      val corners = f.corners
      val verdict = if (corners == null || corners.size < 4) ScanAim.Verdict.Go else aim.judge(v, corners, f.width, f.height, nowMillis())
      when (verdict) {
        is ScanAim.Verdict.Adjust -> {
          aimBad = true
          if (flash == null) hint = verdict.problem.hint
        }
        is ScanAim.Verdict.Hold -> {
          aimBad = false
          if (flash == null) hint = "拿稳…"
        }
        ScanAim.Verdict.Go -> {
          aimBad = false
          if (hint.startsWith("拿稳")) hint = ""
          pf.vibrate()
          captureAndRecognize(v)
        }
      }
    } else if (v == lastCode) {
      // 只扫条码（不拍照）：连续两帧读到同一个就用
      pf.vibrate()
      if (session) {
        busy = true
        handle(null.toScanResult(v))
      } else finish(null.toScanResult(v))
    } else {
      lastCode = v
    }
  }

  // 液态玻璃：记录相机画面，控件透出相机画面
  val glass = glassMode()
  val camBackdrop = top.yukonga.miuix.kmp.blur.rememberLayerBackdrop()
  Box(Modifier.fillMaxSize().background(Color.Black)) {
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassBackdrop provides if (glass) camBackdrop else null) {
    platformViews().CameraPreview(
        modifier = Modifier.fillMaxSize().then(if (glass && !glassLiteMode()) Modifier.layerBackdrop(camBackdrop) else Modifier),
        scanBarcodes = mode == ScanMode.BARCODE,
        paused = done || busy,
        forGlass = glass,
        onFrame = ::onFrame,
        onReady = { camera = it },
        onError = { msg ->
          // 相机被占用、设备不支持等情况：提示并返回，而不是闪退
          if (!done) {
            done = true
            pf.toast("无法打开相机：$msg，可手动输入或上传面单图片")
            safe.back()
          }
        })

    // 取景框：一次录入需要拍下整张面单，框更大；留证拍照不需要框。识别成功时平滑变绿
    val frameColor by androidx.compose.animation.animateColorAsState(
        when {
          flash != null -> Color(0xFF3DDC84)
          // 没对准：取景框变琥珀色，配合文字提示怎么调
          aimBad -> Color(0xFFF5B83D)
          else -> Color.White.copy(alpha = 0.85f)
        },
        Motion.standard(),
        label = "frame")
    val frameWidth by androidx.compose.animation.core.animateDpAsState(if (flash != null) 4.dp else 2.dp, Motion.standard(), label = "frameW")
    val frameScale by androidx.compose.animation.core.animateFloatAsState(
        if (flash != null) 1.02f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 400f), label = "frameS")
    val scanLand = wideLandscape()
    if (mode != ScanMode.PROOF) Box(
        Modifier.align(Alignment.Center)
            // 横屏连续扫码：右侧有控制列，取景框跟着往左让一点，也不要拉得太宽
            .then(if (session && scanLand) Modifier.padding(end = 150.dp) else Modifier)
            .widthIn(max = 640.dp)
            .fillMaxWidth(0.88f)
            .height(if (mode == ScanMode.BARCODE) 340.dp else 380.dp)
            .graphicsLayer {
              scaleX = frameScale
              scaleY = frameScale
            }
            .border(frameWidth, frameColor, RoundedCornerShape(16.dp)))

    if (session) {
      SessionOverlay(
          busy = busy,
          hint = hint,
          flash = flash,
          torch = torch,
          sound = sound,
          onBack = {
            done = true
            safe.backTo(Routes.LIST)
          },
          onManual = {
            done = true
            safe.back()
          },
          onTorch = {
            torch = !torch
            camera?.setTorch(torch)
          },
          onSound = {
            sound = !sound
            app.prefs.scanSound = sound
          },
          onUndo = {
            scope.launch {
              ScanSession.undo(app)?.let { p ->
                processed -= p.waybillNo
                pf.toast("已撤销 ${p.waybillNo}")
              }
            }
          },
          onShutter = { captureAndRecognize(null) },
          onDone = {
            done = true
            safe.backTo(Routes.LIST)
          })
      return@CompositionLocalProvider
    }
    Row(Modifier.statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
      DarkRoundButton(Ic.Back, "返回", onClick = {
        done = true
        safe.back()
      }, size = 44.dp)
      Spacer(Modifier.weight(1f))
      DarkRoundButton(if (torch) Ic.FlashOn else Ic.FlashOff, "手电筒", onClick = {
        torch = !torch
        camera?.setTorch(torch)
      }, on = torch, size = 44.dp)
    }

    Column(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
              hint.ifEmpty {
                when (mode) {
                  ScanMode.BARCODE -> "将整张面单放入框内，对准条码即可一次录入"
                  ScanMode.OCR -> "将面单「收件人」区域放入框内，点击拍照"
                  ScanMode.PROOF -> "拍下包裹放置的位置（门卫、快递柜等）"
                }
              },
              color = Color.White,
              fontSize = 15.sp,
              modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 8.dp))
          Spacer(Modifier.height(20.dp))
          if (busy) {
            InfiniteProgressIndicator(color = Color.White, size = 48.dp)
          } else if (mode != ScanMode.BARCODE) {
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(Color.White).clickable { captureAndRecognize(null) },
                contentAlignment = Alignment.Center) {
                  CIcon(Ic.Camera, "拍照", size = 34.dp, tint = Ink, accent = Color(0xFF2F6FEB))
                }
          }
        }
  }
  }
}

/** 连续扫码页的界面：顶部计数 / 提示音，底部最近登记的一件（可撤销）和操作 */
@Composable
fun androidx.compose.foundation.layout.BoxScope.SessionOverlay(
    busy: Boolean,
    hint: String,
    flash: String?,
    torch: Boolean,
    sound: Boolean,
    onBack: () -> Unit,
    onManual: () -> Unit,
    onTorch: () -> Unit,
    onSound: () -> Unit,
    onUndo: () -> Unit,
    onShutter: () -> Unit,
    onDone: () -> Unit,
) {
  val wideLand = wideLandscape()
  Row(
      Modifier.fillMaxWidth().padding(end = if (wideLand) SCAN_RAIL else 0.dp).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DarkRoundButton(Ic.Back, "返回", onBack, size = 44.dp)
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.then(if (glassMode()) Modifier.glassSurface(GlassKind.REGULAR, 22.dp, dark = true) else Modifier.clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.5f)))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
          CIcon(Ic.Parcel, null, size = 20.dp, tint = Color.White, modifier = Modifier.padding(end = 6.dp))
          Text("本次已扫 ", color = Color.White, fontSize = 16.sp)
          AnimatedCount(ScanSession.count) { n -> Text("$n", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
          Text(" 件", color = Color.White, fontSize = 16.sp)
        }
        Spacer(Modifier.weight(1f))
        DarkRoundButton(if (torch) Ic.FlashOn else Ic.FlashOff, "手电筒", onTorch, on = torch, size = 44.dp)
        DarkRoundButton(if (sound) Ic.SoundOn else Ic.SoundOff, if (sound) "提示音已开启" else "提示音已关闭", onSound, size = 44.dp)
      }

  // 识别状态
  val status = flash?.let { "已登记 ${it.ifBlank { "" }}".trim() } ?: hint.ifEmpty { "将整张面单放入框内，对准条码自动登记" }
  val pillBg by androidx.compose.animation.animateColorAsState(
      if (flash != null) Color(0xFF1F8A4C) else Color.Black.copy(alpha = 0.55f), Motion.standard(), label = "pill")
  val pillGlass = glassMode()
  val greenA by androidx.compose.animation.core.animateFloatAsState(if (flash != null) 0.85f else 0f, Motion.standard(), label = "pillGreen")
  val pillScale by androidx.compose.animation.core.animateFloatAsState(
      if (flash != null) 1.06f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 500f), label = "pillS")
  Row(
      Modifier.align(Alignment.Center)
          .padding(top = 420.dp, end = if (wideLand) SCAN_RAIL else 0.dp)
          .graphicsLayer {
            scaleX = pillScale
            scaleY = pillScale
          }
          .clip(RoundedCornerShape(18.dp))
          // 玻璃：种类固定、成功时叠一层渐显的绿色（以前切换玻璃种类是跳变）；
          // 尺寸不做逐帧动画（玻璃每帧改尺寸要重画模糊，叠在相机画面上会卡），文字淡入淡出
          .then(
              if (pillGlass) Modifier.glassSurface(GlassKind.REGULAR, 18.dp, dark = true).background(Color(0xFF1F8A4C).copy(alpha = greenA), RoundedCornerShape(18.dp))
              else Modifier.background(pillBg).animateContentSize(Motion.standard()))
          .padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically) {
        if (flash != null) DrawInIcon(Ic.Check, null, size = 18.dp, tint = Color.White, strokeWidth = 2.6f, key = flash, durationMillis = 260)
        if (busy) InfiniteProgressIndicator(color = Color.White, size = 16.dp)
        androidx.compose.animation.Crossfade((if (busy || flash != null) " " else "") + status, animationSpec = androidx.compose.animation.core.tween(160), label = "pillText") { t ->
          Text(t, color = Color.White, fontSize = 15.sp)
        }
      }

  // 液态玻璃（样稿 ⑰）：底部是一块悬浮的深色玻璃面板，文字白色
  val glass = glassMode()
  val fg = if (glass) Color.White else Color(0xFF16181D)
  val sub = if (glass) Color.White.copy(alpha = 0.72f) else Color(0xFF5B6270)
  // 平板横屏（样稿 ㉜）：相机画面铺满，手动输入 / 快门 / 完成放到右侧一列，最近一件浮在画面下方
  val landscape = wideLand
  val lastCard = @Composable {
        // 刚登记的一件：新的一件从下方滑入，撤销后收起
        androidx.compose.animation.AnimatedContent(
            ScanSession.last,
            transitionSpec = {
              (androidx.compose.animation.slideInVertically(Motion.standard()) { it / 2 } + androidx.compose.animation.fadeIn(Motion.standard()))
                  .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)))
                  .using(androidx.compose.animation.SizeTransform(clip = false))
            },
            contentKey = { it?.id },
            label = "lastSaved") { last ->
        last?.let { p ->
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).then(if (glass) Modifier.glassSurface(GlassKind.GREEN, 20.dp, dark = true) else Modifier.clip(CircleShape).background(ToneTokens.light.getValue(Tone.OK).bg)), contentAlignment = Alignment.Center) {
              DrawInIcon(Ic.Check, null, size = 22.dp, tint = if (glass) Color.White else ToneTokens.light.getValue(Tone.OK).fg, strokeWidth = 2.6f, key = p.id)
            }
            Column(Modifier.weight(1f)) {
              Text(
                  "刚登记 · 第 ${ScanSession.count} 件 · ${if (ScanSession.lastReviewed) "已人工核对" else "核对通过"}",
                  fontSize = 13.sp,
                  color = sub)
              Text(
                  "${p.name.ifBlank { "未填姓名" }} · ${addressTitle(p.address)}",
                  fontSize = 16.sp,
                  fontWeight = FontWeight.Bold,
                  color = fg,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis)
            }
            Row(
                Modifier.touchTarget()
                    .pressClick(scaleDown = 0.94f, onClick = onUndo)
                    .then(if (glass) Modifier.glassSurface(GlassKind.THIN, 22.dp, dark = true) else Modifier.clip(RoundedCornerShape(22.dp)).background(Color(0xFFEEF0F4)))
                    .padding(start = 12.dp, end = 16.dp, top = 13.dp, bottom = 13.dp),
                verticalAlignment = Alignment.CenterVertically) {
                  CIcon(Ic.Undo, null, size = 18.dp, tint = fg)
                  Text("撤销", fontSize = 15.sp, color = fg, modifier = Modifier.padding(start = 4.dp))
                }
          }
        }
        }
  }
  val manualBtn = @Composable {
          ActionColumn("手动输入", onManual) {
            Box(Modifier.size(52.dp).then(if (glass) Modifier.glassSurface(GlassKind.THIN, 26.dp, dark = true) else Modifier.clip(CircleShape).background(Color(0xFFEEF0F4))), contentAlignment = Alignment.Center) {
              CIcon(Ic.Keyboard, null, size = 24.dp, tint = fg, accent = if (glass) Color(0xFF9EC1FF) else Color(0xFF2F6FEB))
            }
          }
  }
  val shutterBtn = @Composable {
          Box(
              Modifier.size(76.dp).clip(CircleShape).border(if (glass) 3.dp else 4.dp, if (glass) Color.White.copy(alpha = 0.85f) else Color(0xFF2F6FEB), CircleShape).clickable(enabled = !busy, onClick = onShutter),
              contentAlignment = Alignment.Center) {
                Box(Modifier.size(58.dp).then(if (glass) Modifier.glassSurface(GlassKind.BLUE, 29.dp, dark = true) else Modifier.clip(CircleShape).background(Color(0xFF2F6FEB))), contentAlignment = Alignment.Center) {
                  CIcon(Ic.Camera, "拍面单识别", size = 28.dp, tint = Color.White)
                }
              }
  }
  val doneBtn = @Composable {
          ActionColumn(if (ScanSession.count > 0) "查看 ${ScanSession.count} 件" else "回首页", onDone) {
            Box(Modifier.size(52.dp).then(if (glass) Modifier.glassSurface(GlassKind.LENS, 26.dp, dark = false) else Modifier.clip(CircleShape).background(Color(0xFF16181D))), contentAlignment = Alignment.Center) {
              Text("完成", color = if (glass) Color(0xFF16181D) else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
          }
  }
  val panel =
      if (glass) Modifier.glassSurface(GlassKind.REGULAR, 26.dp, dark = true)
      else Modifier.clip(RoundedCornerShape(22.dp)).background(Color.White)
  if (landscape) {
    Box(
        Modifier.align(Alignment.BottomCenter)
            .padding(end = SCAN_RAIL)
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .then(panel)
            .padding(horizontal = 14.dp, vertical = 10.dp)) { lastCard() }
    Column(
        Modifier.align(Alignment.CenterEnd)
            .fillMaxHeight()
            .width(SCAN_RAIL)
            .then(
                if (glass) Modifier.glassSurface(GlassKind.REGULAR, 0.dp, dark = true)
                else Modifier.clip(RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)).background(Color.White))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(vertical = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally) {
          manualBtn()
          shutterBtn()
          doneBtn()
        }
    return
  }
  Column(
      Modifier.align(Alignment.BottomCenter)
          .fillMaxWidth()
          .then(
              if (glass) Modifier.navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 14.dp).glassSurface(GlassKind.REGULAR, 30.dp, dark = true)
              else Modifier.clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Color.White).navigationBarsPadding())
          .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)) {
        lastCard()
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          manualBtn()
          Spacer(Modifier.weight(1f))
          shutterBtn()
          Spacer(Modifier.weight(1f))
          doneBtn()
        }
      }
}

/** 横屏扫码右侧控制列的宽度 */
private val SCAN_RAIL = 150.dp

@Composable
private fun ActionColumn(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
  Column(
      Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp)) {
        icon()
        Text(label, fontSize = 13.sp, color = if (glassMode()) Color.White.copy(alpha = 0.85f) else Color(0xFF3A404C))
      }
}
