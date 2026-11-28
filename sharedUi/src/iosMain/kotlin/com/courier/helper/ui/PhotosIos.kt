package com.courier.helper.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.skia.Image

actual fun decodeImageFile(path: String, targetWidth: Int): ImageBitmap? {
  val bytes = FileSystem.SYSTEM.read(path.toPath()) { readByteArray() }
  return Image.makeFromEncoded(bytes).toComposeImageBitmap()
}
