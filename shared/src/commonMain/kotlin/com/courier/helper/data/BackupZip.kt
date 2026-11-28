package com.courier.helper.data

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import okio.Buffer
import okio.Path.Companion.toPath

/**
 * 备份文件的打包、解包（共用的 [Zip]，iOS 用；安卓仍用 java.util.zip，格式一样）。
 * 导出：返回 zip 内容和导出的件数。
 */
suspend fun Backup.exportZipBytes(appVersion: String, withPhotos: Boolean = true): Pair<ByteArray, Int> {
  val all = db.parcels().all()
  val out = Buffer()
  Zip.Writer(out).use { zip ->
    zip.add("parcels.json", Backup.document(all, appVersion).toString().encodeToByteArray())
    if (withPhotos) {
      all.flatMap { listOfNotNull(it.photoPath, it.proofPath) }
          .map { it.toPath() }
          .filter { fs.metadataOrNull(it)?.isRegularFile == true }
          .distinctBy { it.name }
          .forEach { p -> zip.add("photos/${p.name}", fs.read(p) { readByteArray() }) }
    }
  }
  return out.readByteArray() to all.size
}

/** 从备份文件恢复（zip，或只有 parcels.json 的文本） */
@OptIn(ExperimentalUuidApi::class)
suspend fun Backup.restoreZipBytes(bytes: ByteArray): RestoreResult {
  if (!Zip.isZip(bytes)) return restore(Backup.parse(bytes.decodeToString()), emptyMap())
  val tmp = photoDir.parent!! / "restore-${Uuid.random()}"
  fs.createDirectories(tmp)
  try {
    var json: String? = null
    val photos = mutableMapOf<String, okio.Path>()
    val safe = Regex("[\\w.-]+")
    // 只接受 parcels.json 和 photos/ 下的普通文件名，防止压缩包里的路径穿越
    for (e in Zip.read(bytes) { it == "parcels.json" || (it.startsWith("photos/") && it.substringAfter("photos/").matches(safe)) }) {
      if (e.name == "parcels.json") json = e.data.decodeToString()
      else {
        val name = e.name.substringAfter("photos/")
        val f = tmp / name
        fs.write(f) { write(e.data) }
        photos[name] = f
      }
    }
    return restore(Backup.parse(json ?: throw IllegalArgumentException("不是本 APP 的备份文件")), photos)
  } finally {
    fs.deleteRecursively(tmp, mustExist = false)
  }
}
