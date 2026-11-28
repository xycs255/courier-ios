package com.courier.helper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/** 读本机照片文件，按 [targetWidth] 缩小（省内存）；读不出来返回 null */
expect fun decodeImageFile(path: String, targetWidth: Int): ImageBitmap?

/** 在后台读面单 / 留证照片，读好之前返回 null */
@Composable
fun rememberPhoto(path: String?, targetWidth: Int): ImageBitmap? {
  var bmp by remember(path) { mutableStateOf<ImageBitmap?>(null) }
  LaunchedEffect(path) {
    if (path == null) return@LaunchedEffect
    bmp = withContext(Dispatchers.IO) { runCatching { decodeImageFile(path, targetWidth) }.getOrNull() }
  }
  return bmp
}

/** 删除一张本机照片（不存在也不报错） */
fun deletePhotoFile(path: String) {
  runCatching { okio.FileSystem.SYSTEM.delete(with(okio.Path) { path.toPath() }, mustExist = false) }
}

/** 数据库唯一约束冲突（运单号已登记）：安卓 SQLiteConstraintException，iOS 自带 SQLite 的「UNIQUE constraint failed」 */
fun Throwable.isUniqueViolation(): Boolean =
    this::class.simpleName.orEmpty().contains("Constraint") || message.orEmpty().contains("UNIQUE constraint", ignoreCase = true)
