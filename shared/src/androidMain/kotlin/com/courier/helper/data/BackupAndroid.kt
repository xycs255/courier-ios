package com.courier.helper.data

import androidx.room.withTransaction
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath

actual suspend fun <R> AppDatabase.inTransaction(block: suspend () -> R): R = withTransaction { block() }

/** 安卓：备份放在 APP 私有目录（filesDir） */
fun Backup(db: AppDatabase, filesDir: File): Backup = Backup(db, filesDir.toOkioPath())

/** 导出全部快件和照片到一个 zip，返回导出的件数 */
suspend fun Backup.exportZip(out: OutputStream, appVersion: String, withPhotos: Boolean = true): Int {
  val all = db.parcels().all()
  ZipOutputStream(out.buffered()).use { zip ->
    zip.putNextEntry(ZipEntry("parcels.json"))
    zip.write(Backup.document(all, appVersion).toString().toByteArray())
    zip.closeEntry()
    if (withPhotos) {
      all.flatMap { listOfNotNull(it.photoPath, it.proofPath) }.map(::File).filter { it.isFile }.distinctBy { it.name }.forEach { f ->
        zip.putNextEntry(ZipEntry("photos/${f.name}"))
        f.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
      }
    }
  }
  return all.size
}

/** 从备份文件恢复（zip，或只有 parcels.json 的文本） */
suspend fun Backup.restoreZip(input: InputStream): RestoreResult {
  val tmp = File(photoDir.parent!!.toFile(), "restore-${System.nanoTime()}").apply { mkdirs() }
  try {
    var json: String? = null
    val photos = mutableMapOf<String, okio.Path>()
    val buffered = input.buffered()
    buffered.mark(4)
    val head = ByteArray(2).also { buffered.read(it) }
    buffered.reset()
    if (head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
      ZipInputStream(buffered).use { zip ->
        while (true) {
          val e = zip.nextEntry ?: break
          val name = e.name.substringAfterLast('/')
          when {
            e.isDirectory || name.isBlank() -> {}
            e.name == "parcels.json" -> json = zip.readBytes().toString(Charsets.UTF_8)
            // 只接受 photos/ 下的普通文件名，防止压缩包里的路径穿越
            e.name.startsWith("photos/") && name.matches(Regex("[\\w.-]+")) ->
                photos[name] = File(tmp, name).also { f -> f.outputStream().use { zip.copyTo(it) } }.path.toPath()
          }
        }
      }
    } else {
      json = buffered.readBytes().toString(Charsets.UTF_8)
    }
    return restore(Backup.parse(json ?: throw IllegalArgumentException("不是本 APP 的备份文件")), photos)
  } finally {
    tmp.deleteRecursively()
  }
}
