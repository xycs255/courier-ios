package com.courier.helper.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.courier.helper.logic.AddressParser
import com.courier.helper.logic.ScanAim
import com.courier.helper.ui.CameraControl
import com.courier.helper.ui.CameraFrame
import com.courier.helper.ui.DarkRoundButton
import com.courier.helper.ui.icons.Ic
import com.courier.helper.ui.onMain
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCapturePhoto
import platform.AVFoundation.AVCapturePhotoCaptureDelegateProtocol
import platform.AVFoundation.AVCapturePhotoOutput
import platform.AVFoundation.AVCapturePhotoSettings
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPresetPhoto
import platform.AVFoundation.AVCaptureTorchModeOff
import platform.AVFoundation.AVCaptureTorchModeOn
import platform.AVFoundation.AVCaptureVideoOrientationLandscapeLeft
import platform.AVFoundation.AVCaptureVideoOrientationLandscapeRight
import platform.AVFoundation.AVCaptureVideoOrientationPortrait
import platform.AVFoundation.AVCaptureVideoOrientationPortraitUpsideDown
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeCodabarCode
import platform.AVFoundation.AVMetadataObjectTypeCode128Code
import platform.AVFoundation.AVMetadataObjectTypeCode39Code
import platform.AVFoundation.AVMetadataObjectTypeCode93Code
import platform.AVFoundation.AVMetadataObjectTypeDataMatrixCode
import platform.AVFoundation.AVMetadataObjectTypeEAN13Code
import platform.AVFoundation.AVMetadataObjectTypeEAN8Code
import platform.AVFoundation.AVMetadataObjectTypeITF14Code
import platform.AVFoundation.AVMetadataObjectTypeInterleaved2of5Code
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.AVMetadataObjectTypeUPCECode
import platform.AVFoundation.AVVideoCodecKey
import platform.AVFoundation.AVVideoCodecTypeJPEG
import platform.AVFoundation.fileDataRepresentation
import platform.AVFoundation.hasTorch
import platform.AVFoundation.torchMode
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSDictionary
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.writeToURL
import platform.QuartzCore.CATransaction
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.UIKit.UIInterfaceOrientationLandscapeLeft
import platform.UIKit.UIInterfaceOrientationLandscapeRight
import platform.UIKit.UIInterfaceOrientationPortraitUpsideDown
import platform.UIKit.UIView
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create
import top.yukonga.miuix.kmp.basic.Text

/** 运单面单上常见的条码（和安卓扫码的种类一样） */
private val WAYBILL_TYPES: List<String> =
    listOfNotNull(
        AVMetadataObjectTypeCode128Code,
        AVMetadataObjectTypeCode39Code,
        AVMetadataObjectTypeCode93Code,
        AVMetadataObjectTypeCodabarCode,
        AVMetadataObjectTypeITF14Code,
        AVMetadataObjectTypeInterleaved2of5Code,
        AVMetadataObjectTypeEAN13Code,
        AVMetadataObjectTypeEAN8Code,
        AVMetadataObjectTypeUPCECode,
        AVMetadataObjectTypeQRCode,
        AVMetadataObjectTypeDataMatrixCode,
    )

private val QR_TYPES: Set<String> = setOfNotNull(AVMetadataObjectTypeQRCode, AVMetadataObjectTypeDataMatrixCode)

/** 扫到的一个码：内容、是不是二维码、四个角（预览画面上的坐标，点） */
internal class ScannedCode(val value: String, val isQr: Boolean, val corners: List<ScanAim.Pt>)

/** 从一批码里取运单号：条形码优先；二维码只有内容含运单号才用（和安卓一样） */
internal fun pickWaybill(codes: List<ScannedCode>): ScannedCode? =
    codes.firstOrNull { !it.isQr && AddressParser.waybillFromCode(it.value, isQr = false) != null }
        ?: codes.firstOrNull { it.isQr && AddressParser.waybillFromCode(it.value, isQr = true) != null }

/** 放相机预览的视图：预览层跟着视图大小走，方向跟着屏幕走 */
@OptIn(ExperimentalForeignApi::class)
private class PreviewView(val layerPreview: AVCaptureVideoPreviewLayer) : UIView(frame = CGRectZero.readValue()) {
  init {
    backgroundColor = UIColor.blackColor
    layerPreview.videoGravity = AVLayerVideoGravityResizeAspectFill
    layer.addSublayer(layerPreview)
  }

  override fun layoutSubviews() {
    super.layoutSubviews()
    CATransaction.begin()
    CATransaction.setDisableActions(true)
    layerPreview.frame = bounds
    CATransaction.commit()
    layerPreview.connection?.let { c -> if (c.isVideoOrientationSupported()) c.videoOrientation = currentVideoOrientation() }
  }
}

/** 屏幕方向 → 相机画面方向（iPad 可以横着用） */
internal fun currentVideoOrientation(): Long {
  val o = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>().firstOrNull()?.interfaceOrientation
  return when (o) {
    UIInterfaceOrientationLandscapeLeft -> AVCaptureVideoOrientationLandscapeLeft
    UIInterfaceOrientationLandscapeRight -> AVCaptureVideoOrientationLandscapeRight
    UIInterfaceOrientationPortraitUpsideDown -> AVCaptureVideoOrientationPortraitUpsideDown
    else -> AVCaptureVideoOrientationPortrait
  }
}

/**
 * 一个相机会话：后置相机预览、逐帧识别条码（AVCaptureMetadataOutput，系统自带）、拍照（AVCapturePhotoOutput）。
 * 会话的开关放在后台队列，回调都在主线程。
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class CameraSession(private val types: List<String>, private val withPhoto: Boolean) {
  private val session = AVCaptureSession()
  private val queue = dispatch_queue_create("courier.camera", null)
  private val device: AVCaptureDevice? = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
  private val photoOutput = AVCapturePhotoOutput()
  private val metadataOutput = AVCaptureMetadataOutput()
  val preview = AVCaptureVideoPreviewLayer(session = session)
  val view: UIView = PreviewView(preview)

  /** 识别到条码（主线程）；[width]、[height] 是预览画面大小（点） */
  var onCodes: ((List<ScannedCode>, width: Int, height: Int) -> Unit)? = null
  var canCapture = false
    private set

  private val metaDelegate =
      object : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
        override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
          val cb = onCodes ?: return
          val codes =
              didOutputMetadataObjects.filterIsInstance<AVMetadataMachineReadableCodeObject>().mapNotNull { raw ->
                val value = raw.stringValue ?: return@mapNotNull null
                // 换算到预览层坐标（摆正后的画面）
                val o = preview.transformedMetadataObjectForMetadataObject(raw) as? AVMetadataMachineReadableCodeObject
                val corners =
                    o?.corners.orEmpty().mapNotNull { d ->
                      val dict = d as? NSDictionary ?: return@mapNotNull null
                      val x = (dict.objectForKey("X") as? NSNumber)?.doubleValue ?: return@mapNotNull null
                      val y = (dict.objectForKey("Y") as? NSNumber)?.doubleValue ?: return@mapNotNull null
                      ScanAim.Pt(x, y)
                    }
                ScannedCode(value, raw.type in QR_TYPES, corners)
              }
          val (w, h) = preview.bounds.useContents { size.width.toInt() to size.height.toInt() }
          cb(codes, w, h)
        }
      }

  /** 打开相机；失败返回原因 */
  fun start(onError: (String) -> Unit) {
    val dev = device ?: return onError("这台设备没有相机")
    val input = AVCaptureDeviceInput.deviceInputWithDevice(dev, error = null) ?: return onError("相机被占用或没有权限")
    session.beginConfiguration()
    if (session.canSetSessionPreset(AVCaptureSessionPresetPhoto)) session.sessionPreset = AVCaptureSessionPresetPhoto
    if (!session.canAddInput(input)) {
      session.commitConfiguration()
      return onError("相机被占用")
    }
    session.addInput(input)
    if (types.isNotEmpty() && session.canAddOutput(metadataOutput)) {
      session.addOutput(metadataOutput)
      metadataOutput.setMetadataObjectsDelegate(metaDelegate, queue = dispatch_get_main_queue())
      val available = metadataOutput.availableMetadataObjectTypes.filterIsInstance<String>().toSet()
      metadataOutput.metadataObjectTypes = types.filter { it in available }
    }
    if (withPhoto && session.canAddOutput(photoOutput)) {
      session.addOutput(photoOutput)
      canCapture = true
    }
    session.commitConfiguration()
    dispatch_async(queue) { session.startRunning() }
  }

  fun stop() {
    onCodes = null
    dispatch_async(queue) { session.stopRunning() }
  }

  fun setTorch(on: Boolean) {
    val dev = device ?: return
    if (!dev.hasTorch) return
    if (dev.lockForConfiguration(null)) {
      dev.torchMode = if (on) AVCaptureTorchModeOn else AVCaptureTorchModeOff
      dev.unlockForConfiguration()
    }
  }

  /** 正在拍的照片的回调（要留住引用，拍完才释放） */
  private var photoDelegate: NSObject? = null

  /** 拍一张 JPEG，存到临时文件 */
  fun capture(onSaved: (String) -> Unit, onError: (String) -> Unit) {
    if (!canCapture) return onError("这台设备不支持拍照")
    photoOutput.connectionWithMediaType(AVMediaTypeVideo)?.let { c -> if (c.isVideoOrientationSupported()) c.videoOrientation = currentVideoOrientation() }
    val settings = AVCapturePhotoSettings.photoSettingsWithFormat(mapOf<Any?, Any>(AVVideoCodecKey!! to AVVideoCodecTypeJPEG!!))
    val delegate =
        object : NSObject(), AVCapturePhotoCaptureDelegateProtocol {
          @ObjCSignatureOverride
          override fun captureOutput(output: AVCapturePhotoOutput, didFinishProcessingPhoto: AVCapturePhoto, error: NSError?) {
            val data = didFinishProcessingPhoto.fileDataRepresentation()
            onMain {
              photoDelegate = null
              if (error != null || data == null) {
                onError(error?.localizedDescription ?: "拍照失败")
                return@onMain
              }
              val path = NSTemporaryDirectory() + "capture-${com.courier.helper.data.nowMillis()}.jpg"
              if (data.writeToURL(NSURL.fileURLWithPath(path), atomically = true)) onSaved(path) else onError("保存照片失败")
            }
          }
        }
    photoDelegate = delegate
    photoOutput.capturePhotoWithSettings(settings, delegate)
  }
}

/** iOS 的扫码相机预览（共享扫码页用） */
@Composable
internal fun IosCameraPreview(
    modifier: Modifier,
    scanBarcodes: Boolean,
    paused: Boolean,
    onFrame: (CameraFrame) -> Unit,
    onReady: (CameraControl) -> Unit,
    onError: (String) -> Unit,
) {
  val isPaused by rememberUpdatedState(paused)
  val frame by rememberUpdatedState(onFrame)
  val ready by rememberUpdatedState(onReady)
  val error by rememberUpdatedState(onError)
  val cam = remember { CameraSession(if (scanBarcodes) WAYBILL_TYPES else emptyList(), withPhoto = true) }
  DisposableEffect(cam) {
    cam.onCodes = { codes, w, h ->
      if (!isPaused) {
        val pick = pickWaybill(codes)
        val waybill = pick?.let { AddressParser.waybillFromCode(it.value, isQr = it.isQr) }
        frame(CameraFrame(waybill, pick?.corners?.takeIf { it.size >= 4 }, w, h))
      }
    }
    var failed = false
    cam.start { failed = true; error(it) }
    if (!failed) {
      ready(
          object : CameraControl {
            override val canCapture: Boolean get() = cam.canCapture

            override fun setTorch(on: Boolean) = cam.setTorch(on)

            override fun capture(onSaved: (path: String) -> Unit, onError: (String) -> Unit) = cam.capture(onSaved, onError)
          })
    }
    onDispose { cam.stop() }
  }
  UIKitView(factory = { cam.view }, modifier = modifier)
}

/** iOS 全屏扫二维码（只认二维码，同事分享的高德 Key 用） */
@Composable
internal fun IosQrScanDialog(onResult: (String) -> Unit, onDismiss: () -> Unit) {
  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    val result by rememberUpdatedState(onResult)
    val pf = com.courier.helper.ui.platform()
    val cam = remember { CameraSession(listOfNotNull(AVMetadataObjectTypeQRCode), withPhoto = false) }
    DisposableEffect(cam) {
      var done = false
      cam.onCodes = { codes, _, _ ->
        codes.firstOrNull()?.value?.let { v ->
          if (!done) {
            done = true
            result(v)
          }
        }
      }
      cam.start { pf.toast("打不开相机：$it") }
      onDispose { cam.stop() }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
      UIKitView(factory = { cam.view }, modifier = Modifier.fillMaxSize())
      Box(Modifier.align(Alignment.Center).size(240.dp).border(3.dp, Color.White, RoundedCornerShape(20.dp)))
      Text(
          "对准同事手机上的二维码",
          color = Color.White,
          fontSize = 15.sp,
          modifier = Modifier.align(Alignment.Center).padding(top = 300.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 12.dp, vertical = 8.dp))
      Box(Modifier.statusBarsPadding().padding(12.dp)) { DarkRoundButton(Ic.Back, "返回", onDismiss, size = 44.dp) }
    }
  }
}

