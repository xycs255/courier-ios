package com.courier.helper.ios

import com.courier.helper.logic.AddressParser
import com.courier.helper.recognize.BarcodeCrop
import com.courier.helper.recognize.ppocr.ReadingOrder
import com.courier.helper.recognize.RecognizeStats
import com.courier.helper.recognize.WaybillCheck
import com.courier.helper.recognize.WaybillScan
import com.courier.helper.recognize.ppocr.LabelPipeline
import com.courier.helper.recognize.ppocr.OcrEngine
import com.courier.helper.recognize.ppocr.OcrLine
import com.courier.helper.recognize.ppocr.PpImage
import com.courier.helper.ui.LabelRecognizer
import com.courier.helper.ui.toByteArray
import kotlin.math.atan2
import kotlin.time.TimeSource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGPoint
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.Vision.VNBarcodeObservation
import platform.Vision.VNBarcodeSymbologyDataMatrix
import platform.Vision.VNBarcodeSymbologyQR
import platform.Vision.VNDetectBarcodesRequest
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNRecognizeTextRequest
import platform.Vision.VNRecognizedText
import platform.Vision.VNRecognizedTextObservation
import platform.Vision.VNRequestTextRecognitionLevelAccurate

/**
 * iOS 的面单识别：系统自带的 Apple Vision（中文文字识别 + 条码），
 * 接上共享的「收件人区域放大再认」和阅读顺序，结果格式和安卓一样。
 * 照片扶正、长边缩到 2000 后存进 [photoDir]（随快件记录一起自动清理，不进系统相册）。
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosRecognizer(private val photoDir: Path, private val fs: FileSystem = FileSystem.SYSTEM) : LabelRecognizer {
  private val maxSide = 2000.0

  /** Vision 不用预加载模型 */
  override fun warmUp() {}

  override suspend fun recognizeCapture(path: String, knownBarcode: String?): WaybillScan =
      try {
        recognizeFile(path, knownBarcode)
      } finally {
        fs.delete(path.toPath(), mustExist = false)
      }

  /** 相册图片：选图时已复制成临时文件 */
  override suspend fun recognizePicked(image: String): WaybillScan = recognizeCapture(image, null)

  override suspend fun savePhoto(path: String): String =
      try {
        withContext(Dispatchers.Default) {
          val img = loadUpright(path) ?: throw IllegalStateException("读不出照片")
          save(img)
        }
      } finally {
        fs.delete(path.toPath(), mustExist = false)
      }

  private suspend fun recognizeFile(path: String, knownBarcode: String?): WaybillScan =
      withContext(Dispatchers.Default) {
        val t0 = TimeSource.Monotonic.markNow()
        val upright = loadUpright(path) ?: throw IllegalStateException("读不出照片")
        RecognizeStats.decodeMs = t0.elapsedNow().inWholeMilliseconds
        val photo = save(upright)
        try {
          val cg = upright.CGImage ?: throw IllegalStateException("读不出照片")
          val w = CGImageGetWidth(cg).toInt()
          val h = CGImageGetHeight(cg).toInt()
          val tOcr = TimeSource.Monotonic.markNow()
          val engine = VisionEngine()
          val lines = LabelPipeline.recognize(engine, pixels(cg, w, h))
          RecognizeStats.ocrMs = tOcr.elapsedNow().inWholeMilliseconds
          RecognizeStats.ocrSource = "本机"
          val ordered = ReadingOrder.order(lines)
          val boxes = ordered.map { l -> FloatArray(8) { i -> if (i % 2 == 0) l.box[i] / w else l.box[i] / h } }
          // 整张图没扫出条形码：按「运单号」那行的位置，只看它上方的区域再扫一次（和安卓一样）
          val code = knownBarcode ?: pickCode(barcodes(cg, null)) ?: barcodeNearWaybillLine(cg, w, h, ordered)
          RecognizeStats.recognizeMs = t0.elapsedNow().inWholeMilliseconds
          WaybillScan(code, ordered.map { it.text }, photo, boxes, "本机", null, waybillWeak = WaybillCheck.weak(ordered))
        } catch (e: Throwable) {
          fs.delete(photo.toPath(), mustExist = false)
          throw e
        }
      }

  private fun barcodeNearWaybillLine(cg: CGImageRef, w: Int, h: Int, lines: List<OcrLine>): String? {
    val line = lines.firstOrNull { it.text.contains("运单") } ?: lines.firstOrNull { AddressParser.findWaybill(it.text) != null } ?: return null
    for (r in BarcodeCrop.regions(line.box, w, h)) {
      // Vision 的区域：0~1，原点在左下角
      val roi = CGRectMake(r[0].toDouble() / w, 1 - r[3].toDouble() / h, (r[2] - r[0]).toDouble() / w, (r[3] - r[1]).toDouble() / h)
      pickCode(barcodes(cg, roi))?.let { return it }
    }
    return null
  }

  /** 条形码优先；二维码只有内容含运单号才用（和安卓一样） */
  private fun pickCode(codes: List<Pair<String, Boolean>>): String? =
      codes.firstNotNullOfOrNull { (v, qr) -> if (qr) null else AddressParser.waybillFromCode(v, isQr = false) }
          ?: codes.firstNotNullOfOrNull { (v, qr) -> if (qr) AddressParser.waybillFromCode(v, isQr = true) else null }

  /** 图上的条码：(内容, 是不是二维码) */
  private fun barcodes(cg: CGImageRef, roi: CValue<platform.CoreGraphics.CGRect>?): List<Pair<String, Boolean>> {
    val req = VNDetectBarcodesRequest()
    if (roi != null) req.regionOfInterest = roi
    val ok = VNImageRequestHandler(cGImage = cg, options = emptyMap<Any?, Any>()).performRequests(listOf(req), error = null)
    if (!ok) return emptyList()
    return req.results.orEmpty().filterIsInstance<VNBarcodeObservation>().mapNotNull { o ->
      val v = o.payloadStringValue ?: return@mapNotNull null
      v to (o.symbology == VNBarcodeSymbologyQR || o.symbology == VNBarcodeSymbologyDataMatrix)
    }
  }

  /** 读照片并扶正（照片自带的方向信息），长边缩到 2000 */
  private fun loadUpright(path: String): UIImage? {
    val img = UIImage.imageWithContentsOfFile(path) ?: return null
    val (w0, h0) = img.size.useContents { width * img.scale to height * img.scale }
    if (w0 <= 0 || h0 <= 0) return null
    val k = minOf(1.0, maxSide / maxOf(w0, h0))
    val w = kotlin.math.floor(w0 * k)
    val h = kotlin.math.floor(h0 * k)
    val format = UIGraphicsImageRendererFormat.preferredFormat().apply {
      scale = 1.0
      opaque = true
    }
    return UIGraphicsImageRenderer(size = CGSizeMake(w, h), format = format).imageWithActions { img.drawInRect(CGRectMake(0.0, 0.0, w, h)) }
  }

  @OptIn(ExperimentalUuidApi::class)
  private fun save(img: UIImage): String {
    fs.createDirectories(photoDir)
    val data = UIImageJPEGRepresentation(img, 0.85) ?: throw IllegalStateException("保存照片失败")
    val f = photoDir / "${Uuid.random()}.jpg"
    fs.write(f) { write(data.toByteArray()) }
    return f.toString()
  }
}

/** CGImage → 像素（ARGB 整数），给共享的放大再认裁图用 */
@OptIn(ExperimentalForeignApi::class)
private fun pixels(cg: CGImageRef, w: Int, h: Int): PpImage {
  val px = IntArray(w * h)
  px.usePinned { pin ->
    val cs = CGColorSpaceCreateDeviceRGB()
    // BGRA 小端 = 内存里按整数读出来就是 0xAARRGGBB
    val ctx = CGBitmapContextCreate(pin.addressOf(0), w.toULong(), h.toULong(), 8u, (w * 4).toULong(), cs, CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little)
    CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), cg)
    CGContextRelease(ctx)
    CGColorSpaceRelease(cs)
  }
  return PpImage(w, h, px)
}

/** 像素 → CGImage（Vision 要用） */
@OptIn(ExperimentalForeignApi::class)
private fun cgImage(img: PpImage): CGImageRef? =
    img.argb.usePinned { pin ->
      val cs = CGColorSpaceCreateDeviceRGB()
      val ctx = CGBitmapContextCreate(pin.addressOf(0), img.width.toULong(), img.height.toULong(), 8u, (img.width * 4).toULong(), cs, CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little)
      val out = CGBitmapContextCreateImage(ctx)
      CGContextRelease(ctx)
      CGColorSpaceRelease(cs)
      out
    }

/** 用 Apple Vision 认中文（简体 + 英文数字），不做语言纠错（地址、人名、运单号不是正常句子） */
@OptIn(ExperimentalForeignApi::class)
private class VisionEngine : OcrEngine {
  override fun recognize(img: PpImage): List<OcrLine> {
    val cg = cgImage(img) ?: return emptyList()
    try {
      val req = VNRecognizeTextRequest()
      req.recognitionLevel = VNRequestTextRecognitionLevelAccurate
      req.recognitionLanguages = listOf("zh-Hans", "en-US")
      req.usesLanguageCorrection = false
      if (!VNImageRequestHandler(cGImage = cg, options = emptyMap<Any?, Any>()).performRequests(listOf(req), error = null)) return emptyList()
      val w = img.width.toFloat()
      val h = img.height.toFloat()
      return req.results.orEmpty().filterIsInstance<VNRecognizedTextObservation>().mapNotNull { o ->
        val top = o.topCandidates(1u).firstOrNull() as? VNRecognizedText ?: return@mapNotNull null
        val text = top.string.trim()
        if (text.isEmpty()) return@mapNotNull null
        // Vision 坐标 0~1、原点在左下角 → 图片像素、原点在左上角
        fun p(c: CValue<CGPoint>): Pair<Float, Float> = c.useContents { (x * w).toFloat() to ((1 - y) * h).toFloat() }
        val tl = p(o.topLeft)
        val tr = p(o.topRight)
        val br = p(o.bottomRight)
        val bl = p(o.bottomLeft)
        val box = floatArrayOf(tl.first, tl.second, tr.first, tr.second, br.first, br.second, bl.first, bl.second)
        val angle = (atan2((tr.second - tl.second).toDouble(), (tr.first - tl.first).toDouble()) * 180 / kotlin.math.PI).toFloat()
        OcrLine(text, top.confidence, box, angle)
      }
    } finally {
      CGImageRelease(cg)
    }
  }

  /** Vision 按原图识别，不缩小 */
  override fun detScale(width: Int, height: Int): Float = 1f
}
