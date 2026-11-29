package com.courier.helper.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import com.courier.helper.data.RestoreResult
import com.courier.helper.data.exportZipBytes
import com.courier.helper.data.nowMillis
import com.courier.helper.data.restoreZipBytes
import com.courier.helper.ui.CameraControl
import com.courier.helper.ui.CameraFrame
import com.courier.helper.ui.MapController
import com.courier.helper.ui.Permission
import com.courier.helper.ui.PermissionState
import com.courier.helper.ui.PlatformViews
import com.courier.helper.ui.isDark
import com.courier.helper.ui.onMain
import com.courier.helper.ui.present
import com.courier.helper.ui.services
import com.courier.helper.ui.toByteArray
import com.courier.helper.ui.toNSData
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeData
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.UniformTypeIdentifiers.UTTypeSpreadsheet
import platform.UniformTypeIdentifiers.UTTypeZIP
import platform.darwin.NSObject

/** 权限现在有没有 */
private fun granted(kind: Permission): Boolean =
    when (kind) {
      Permission.CAMERA -> AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized
      Permission.LOCATION -> CLLocationManager().authorizationStatus.let { it == kCLAuthorizationStatusAuthorizedWhenInUse || it == kCLAuthorizationStatusAuthorizedAlways }
    }

/** 定位权限弹窗的结果（系统只通过代理告诉我们） */
private class LocationAsk(val onChange: () -> Unit) : NSObject(), CLLocationManagerDelegateProtocol {
  val manager = CLLocationManager().also { it.delegate = this }

  override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) = onChange()
}

/** 文件选择 / 导出的回调（要一直留着引用，系统只弱引用代理） */
private class DocDelegate(val onPicked: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
  override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) = onPicked(didPickDocumentsAtURLs.firstOrNull() as? NSURL)

  override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onPicked(null)
}

/** 相册选图的回调 */
@OptIn(ExperimentalForeignApi::class)
private class PickDelegate(val onResult: (String?) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
  override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
    picker.dismissViewControllerAnimated(true, completion = null)
    val item = (didFinishPicking.firstOrNull() as? PHPickerResult)?.itemProvider ?: return onResult(null)
    // 系统给的临时文件在回调结束后就删掉：先复制一份
    item.loadFileRepresentationForTypeIdentifier(UTTypeImage.identifier) { url, _ ->
      val dst = NSTemporaryDirectory() + "picked-${nowMillis()}"
      val ok = url != null && NSFileManager.defaultManager.copyItemAtURL(url, toURL = NSURL.fileURLWithPath(dst), error = null)
      onMain { onResult(if (ok) dst else null) }
    }
  }
}

/** iOS 的平台界面：相机（AVFoundation）、相册（PHPicker）、文件（UIDocumentPicker）、地图（高德，经 [AmapBridge]） */
@OptIn(ExperimentalForeignApi::class)
class IosPlatformViews(private val amap: AmapBridge) : PlatformViews {
  @Composable override fun QrScanDialog(onResult: (String) -> Unit, onDismiss: () -> Unit) = IosQrScanDialog(onResult, onDismiss)

  @Composable
  override fun rememberPermission(kind: Permission, onResult: (Boolean) -> Unit): PermissionState {
    var has by remember { mutableStateOf(granted(kind)) }
    val result by rememberUpdatedState(onResult)
    // 从系统设置回来时重新读取
    DisposableEffect(kind) {
      val obs = NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { _ -> has = granted(kind) }
      onDispose { NSNotificationCenter.defaultCenter.removeObserver(obs) }
    }
    var asking by remember { mutableStateOf(false) }
    val location = remember {
      if (kind != Permission.LOCATION) null
      else
          LocationAsk {
            has = granted(kind)
            val decided = CLLocationManager().authorizationStatus != kCLAuthorizationStatusNotDetermined
            if (asking && decided) {
              asking = false
              result(has)
            }
          }
    }
    return PermissionState(has) {
      when (kind) {
        Permission.CAMERA ->
            if (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusNotDetermined)
                AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { ok -> onMain { has = ok; result(ok) } }
            // 以前拒绝过：系统不再弹窗，只能去设置里开
            else result(granted(kind))
        Permission.LOCATION ->
            if (CLLocationManager().authorizationStatus == kCLAuthorizationStatusNotDetermined) {
              asking = true
              location?.manager?.requestWhenInUseAuthorization()
            } else result(granted(kind))
      }
    }
  }

  @Composable
  override fun rememberBackupExport(onResult: (Result<Int>) -> Unit): () -> Unit {
    val app = services()
    val scope = rememberCoroutineScope()
    val result by rememberUpdatedState(onResult)
    val holder = remember { arrayOfNulls<DocDelegate>(1) }
    return {
      scope.launch {
        val r = runCatching { withContext(Dispatchers.Default) { app.core.backup.exportZipBytes(app.appVersion) } }
        val (bytes, count) = r.getOrElse { return@launch result(Result.failure(it)) }
        val t = kotlin.time.Instant.fromEpochMilliseconds(nowMillis()).toLocalDateTime(TimeZone.currentSystemDefault())
        fun two(n: Int) = n.toString().padStart(2, '0')
        val name = "派件助手备份-${t.year}${two(t.month.ordinal + 1)}${two(t.day)}-${two(t.hour)}${two(t.minute)}.zip"
        val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + name)
        if (!bytes.toNSData().writeToURL(url, atomically = true)) return@launch result(Result.failure(IllegalStateException("写备份文件失败")))
        // 系统「存储到文件」：可以存到 iCloud 云盘、本机或其他 APP
        val d = DocDelegate { picked -> if (picked != null) result(Result.success(count)) }
        holder[0] = d
        val picker = UIDocumentPickerViewController(forExportingURLs = listOf(url), asCopy = true)
        picker.delegate = d
        present(picker)
      }
    }
  }

  @Composable
  override fun rememberBackupImport(onResult: (Result<RestoreResult>) -> Unit): () -> Unit {
    val app = services()
    val scope = rememberCoroutineScope()
    val result by rememberUpdatedState(onResult)
    val holder = remember { arrayOfNulls<DocDelegate>(1) }
    return {
      val d = DocDelegate { url ->
        if (url != null)
            scope.launch {
              result(
                  runCatching {
                    withContext(Dispatchers.Default) {
                      val data = NSData.dataWithContentsOfURL(url) ?: throw IllegalArgumentException("读不出这个文件")
                      app.core.backup.restoreZipBytes(data.toByteArray())
                    }
                  })
            }
      }
      holder[0] = d
      val types = listOfNotNull(UTTypeZIP, UTTypeJSON, UTTypeData)
      val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
      picker.delegate = d
      present(picker)
    }
  }

  @Composable
  override fun Map(modifier: Modifier, onRelease: () -> Unit, onReady: (MapController) -> Unit) {
    val map = remember { amap.createMap() }
    val release by rememberUpdatedState(onRelease)
    val dark = isDark()
    LaunchedEffect(dark) { map.setNight(dark) }
    DisposableEffect(map) {
      onReady(IosMapController(map))
      onDispose {
        release()
        map.destroy()
      }
    }
    UIKitView(factory = { map.view }, modifier = modifier)
  }

  @Composable
  override fun CameraPreview(
      modifier: Modifier,
      scanBarcodes: Boolean,
      paused: Boolean,
      forGlass: Boolean,
      onFrame: (CameraFrame) -> Unit,
      onReady: (CameraControl) -> Unit,
      onError: (String) -> Unit,
  ) = IosCameraPreview(modifier, scanBarcodes, paused, onFrame, onReady, onError)

  @Composable
  override fun rememberSpreadsheetPicker(onResult: (Result<Pair<String, ByteArray>>) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val result by rememberUpdatedState(onResult)
    val holder = remember { arrayOfNulls<DocDelegate>(1) }
    return {
      val d = DocDelegate { url ->
        if (url != null)
            scope.launch {
              result(
                  runCatching {
                    withContext(Dispatchers.Default) {
                      val data = NSData.dataWithContentsOfURL(url) ?: throw IllegalArgumentException("读不出这个文件")
                      (url.lastPathComponent ?: "表格.xlsx") to data.toByteArray()
                    }
                  })
            }
      }
      holder[0] = d
      val types = listOfNotNull(UTType.typeWithFilenameExtension("xlsx"), UTTypeSpreadsheet, UTTypeZIP, UTTypeData)
      val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
      picker.delegate = d
      present(picker)
    }
  }

  @Composable
  override fun rememberImagePicker(onResult: (String?) -> Unit): () -> Unit {
    val result by rememberUpdatedState(onResult)
    val holder = remember { arrayOfNulls<PickDelegate>(1) }
    return {
      val config = PHPickerConfiguration().apply {
        filter = PHPickerFilter.imagesFilter
        selectionLimit = 1
      }
      val d = PickDelegate { result(it) }
      holder[0] = d
      val picker = PHPickerViewController(configuration = config)
      picker.delegate = d
      present(picker)
    }
  }
}
