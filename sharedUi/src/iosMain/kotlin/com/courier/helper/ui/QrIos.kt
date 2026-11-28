package com.courier.helper.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import org.jetbrains.skia.Image
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreImage.CIContext
import platform.CoreImage.CIFilter
import platform.CoreImage.createCGImage
import platform.CoreImage.filterWithName
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dataUsingEncoding
import platform.Foundation.setValue
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.posix.memcpy

/** iOS：用系统的 CoreImage 生成二维码，转成 PNG 再交给 Skia */
@OptIn(ExperimentalForeignApi::class)
actual fun qrImage(text: String, size: Int): ImageBitmap? {
  @Suppress("CAST_NEVER_SUCCEEDS")
  val data = (text as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return null
  val filter = CIFilter.filterWithName("CIQRCodeGenerator") ?: return null
  filter.setValue(data, forKey = "inputMessage")
  filter.setValue("M", forKey = "inputCorrectionLevel")
  val raw = filter.outputImage ?: return null
  val scale = size / raw.extent.useContents { this.size.width }
  val scaled = raw.imageByApplyingTransform(CGAffineTransformMakeScale(scale, scale))
  val cg = CIContext.contextWithOptions(null).createCGImage(scaled, fromRect = scaled.extent) ?: return null
  val png = UIImagePNGRepresentation(UIImage.imageWithCGImage(cg)) ?: return null
  val bytes = ByteArray(png.length.toInt())
  bytes.usePinned { memcpy(it.addressOf(0), png.bytes, png.length) }
  return Image.makeFromEncoded(bytes).toComposeImageBitmap()
}
