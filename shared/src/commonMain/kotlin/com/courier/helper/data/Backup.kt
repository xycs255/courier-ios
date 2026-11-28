package com.courier.helper.data

import com.courier.helper.logic.Dates
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okio.FileSystem
import okio.Path

/** 一次恢复的结果 */
data class RestoreResult(val added: Int, val skipped: Int, val photos: Int)

/** 一份自动备份的概况 */
data class SnapshotInfo(val file: Path, val count: Int, val savedAt: Long)

/**
 * 数据备份与恢复（安卓、iOS 共用）。
 *
 * - **备份文件**（.zip）：`parcels.json`（全部快件，逻辑备份，与数据库版本无关）+ `photos/`（面单与留证照片），
 *   可保存到手机任意位置或发给自己，换手机、重装 APP 后恢复。打包、解包在各平台做（安卓见 BackupZip.kt）。
 * - **自动备份**：数据有变动 5 秒后在私有目录写一份快照（只有文字，不含照片），另按天保留最近 3 天。
 *   防止误删、数据库文件损坏（Android 发现数据库损坏时会直接删掉重建）后无法找回。
 * - 恢复时按运单号合并：本机已有的件跳过，不会覆盖、不会重复。
 *
 * 文件格式和以前的版本完全一样，旧备份可以直接恢复。
 */
class Backup(internal val db: AppDatabase, private val filesDir: Path, internal val fs: FileSystem = FileSystem.SYSTEM) {
  companion object {
    const val FORMAT = 1
    private const val KEEP_DAYS = 3
    private val DAY_FILE = Regex("\\d{4}-\\d{2}-\\d{2}\\.json")
    internal val json = Json { ignoreUnknownKeys = true }

    private fun name(path: String) = path.substringAfterLast('/')

    fun toJson(p: Parcel): JsonObject = buildJsonObject {
      put("waybillNo", p.waybillNo)
      put("name", p.name)
      put("phone", p.phone)
      put("address", p.address)
      put("remark", p.remark)
      put("deliveryDate", p.deliveryDate)
      p.lat?.let { put("lat", it) }
      p.lng?.let { put("lng", it) }
      put("geoReliable", p.geoReliable)
      put("delivered", p.delivered)
      p.seq?.let { put("seq", it) }
      put("createdAt", p.createdAt)
      p.deliveredAt?.let { put("deliveredAt", it) }
      p.photoPath?.let { put("photo", name(it)) }
      p.ocrText?.let { put("ocrText", it) }
      put("checkStatus", p.checkStatus)
      put("checkNotes", p.checkNotes)
      p.checkedAt?.let { put("checkedAt", it) }
      p.exception?.let { put("exception", it) }
      p.exceptionAt?.let { put("exceptionAt", it) }
      p.proofPath?.let { put("proof", name(it)) }
      p.signType?.let { put("signType", it) }
      if (p.signNote.isNotBlank()) put("signNote", p.signNote)
    }

    private fun JsonObject.prim(k: String): JsonPrimitive? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }

    private fun JsonObject.str(k: String): String? = prim(k)?.content

    /** 必填项：没有就报错（整批恢复回滚） */
    private fun JsonObject.need(k: String): String = str(k) ?: throw IllegalArgumentException("备份文件缺少 $k")

    private fun JsonObject.bool(k: String): Boolean = prim(k)?.let { it.booleanOrNull ?: (it.content == "true") } ?: false

    /** 照片文件名在 [photos] 里有对应的新路径时才保留 */
    fun fromJson(o: JsonObject, photos: Map<String, String> = emptyMap()): Parcel =
        Parcel(
            waybillNo = o.need("waybillNo"),
            name = o.str("name").orEmpty(),
            phone = o.str("phone").orEmpty(),
            address = o.str("address").orEmpty(),
            remark = o.str("remark").orEmpty(),
            deliveryDate = o.need("deliveryDate"),
            lat = o.prim("lat")?.doubleOrNull,
            lng = o.prim("lng")?.doubleOrNull,
            geoReliable = o.bool("geoReliable"),
            delivered = o.bool("delivered"),
            seq = o.prim("seq")?.intOrNull,
            createdAt = o.prim("createdAt")?.longOrNull ?: nowMillis(),
            deliveredAt = o.prim("deliveredAt")?.longOrNull,
            photoPath = o.str("photo")?.let { photos[it] },
            ocrText = o.str("ocrText"),
            checkStatus = o.prim("checkStatus")?.intOrNull ?: CheckStatus.PENDING,
            checkNotes = o.str("checkNotes").orEmpty(),
            checkedAt = o.prim("checkedAt")?.longOrNull,
            exception = o.str("exception"),
            exceptionAt = o.prim("exceptionAt")?.longOrNull,
            proofPath = o.str("proof")?.let { photos[it] },
            signType = o.str("signType"),
            signNote = o.str("signNote").orEmpty(),
        )

    fun document(parcels: List<Parcel>, appVersion: String): JsonObject = buildJsonObject {
      put("format", FORMAT)
      put("app", appVersion)
      put("savedAt", nowMillis())
      put("parcels", buildJsonArray { parcels.forEach { add(toJson(it)) } })
    }

    /** 解析备份文本；不是 JSON 对象时报「不是本 APP 的备份文件」 */
    fun parse(text: String): JsonObject =
        runCatching { json.parseToJsonElement(text).jsonObject }.getOrElse { throw IllegalArgumentException("不是本 APP 的备份文件") }

    private fun count(doc: JsonObject): Int = (doc["parcels"] as? JsonArray)?.size ?: throw IllegalArgumentException("没有快件列表")
  }

  private val dao = db.parcels()
  internal val photoDir = filesDir / "photos"
  val snapshotDir = filesDir / "backups"
  private val latest get() = snapshotDir / "latest.json"
  /** 件数变少（删除、清理）之前的那份快照，用于找回误删 */
  private val previous get() = snapshotDir / "previous.json"
  /** 数据是在 APP 里正常删空的（删除、撤销、过期清理）：首页不提示「发现备份」 */
  private val emptiedMarker get() = snapshotDir / "emptied"
  /** 数据库莫名变空（文件损坏被系统重建）时留下的那份：之后再扫新件、删件也不会把它轮换掉 */
  private val rescue get() = snapshotDir / "rescue.json"

  private fun isFile(p: Path) = fs.metadataOrNull(p)?.isRegularFile == true

  private fun readText(p: Path) = fs.read(p) { readUtf8() }

  private fun writeText(p: Path, s: String) = fs.write(p) { writeUtf8(s) }

  private fun copy(from: Path, to: Path) {
    fs.delete(to, mustExist = false)
    fs.copy(from, to)
  }

  /**
   * APP 启动时调用：本机一件都没有、不是在 APP 里删空的，而最新快照里有件——
   * 把这份快照另存为 rescue.json，供首页「发现自动备份」恢复。保留 7 天。
   */
  suspend fun preserveForRescue() {
    val rescueAt = fs.metadataOrNull(rescue)?.lastModifiedAtMillis
    if (rescueAt != null && nowMillis() - rescueAt > 7 * 86_400_000L) fs.delete(rescue, mustExist = false)
    if (fs.exists(rescue) || fs.exists(emptiedMarker) || !isFile(latest)) return
    if (dao.all().isNotEmpty()) return
    val n = runCatching { count(parse(readText(latest))) }.getOrDefault(0)
    if (n > 0) copy(latest, rescue)
  }

  // ---------------- 恢复 ----------------

  /**
   * 从备份文本恢复。[photoFiles]：备份里的照片文件名 → 解压出来的临时文件。
   * 整批在一个事务里：中途出错全部回滚，已复制的照片也删掉。
   */
  @OptIn(ExperimentalUuidApi::class)
  suspend fun restore(doc: JsonObject, photoFiles: Map<String, Path>): RestoreResult {
    val format = doc.prim("format")?.intOrNull ?: 0
    if (format !in 1..FORMAT) throw IllegalArgumentException("备份文件版本不支持，请升级 APP")
    val arr = doc["parcels"]?.jsonArray ?: throw IllegalArgumentException("没有快件列表")
    fs.createDirectories(photoDir)
    var added = 0
    var skipped = 0
    var photoCount = 0
    val moved = mutableListOf<Path>()
    try {
      db.inTransaction {
        for (el in arr) {
          val o = el.jsonObject
          if (dao.findByWaybill(o.need("waybillNo")) != null) {
            skipped++
            continue
          }
          // 照片换新文件名放进私有目录
          val map = mutableMapOf<String, String>()
          listOfNotNull(o.str("photo")?.takeIf { it.isNotBlank() }, o.str("proof")?.takeIf { it.isNotBlank() }).forEach { n ->
            val src = photoFiles[n] ?: return@forEach
            val dst = photoDir / "${Uuid.random()}.jpg"
            fs.copy(src, dst)
            moved += dst
            map[n] = dst.toString()
            photoCount++
          }
          // 恢复后需要重新核对（定位、地址规则可能已更新）
          dao.insert(fromJson(o, map).copy(checkStatus = CheckStatus.PENDING))
          added++
        }
      }
    } catch (e: Throwable) {
      // 事务回滚时把已复制的照片也删掉
      moved.forEach { fs.delete(it, mustExist = false) }
      throw e
    }
    return RestoreResult(added, skipped, photoCount)
  }

  // ---------------- 自动备份 ----------------

  /**
   * 写一份快照。数据库里没有快件时不覆盖已有快照：数据库损坏被重建成空库时，旧快照还能用来恢复。
   * 件数比上一份少时（删除了快件），先把上一份留作 previous.json，误删可以找回；
   * [keepPrevious] 为 false 时不保留（过期记录的自动清理，不该再留副本）。
   * 返回写入的件数。
   */
  suspend fun snapshot(appVersion: String, keepPrevious: Boolean = true): Int {
    val all = dao.all()
    if (all.isEmpty()) return 0
    fs.createDirectories(snapshotDir)
    fs.delete(emptiedMarker, mustExist = false)
    val before = if (isFile(latest)) runCatching { count(parse(readText(latest))) }.getOrNull() else null
    if (before != null && all.size < before) {
      if (keepPrevious) copy(latest, previous) else fs.delete(previous, mustExist = false)
    }
    val text = document(all, appVersion).toString()
    // 先写临时文件再改名，写到一半断电也不会留下坏文件
    val tmp = snapshotDir / "latest.json.tmp"
    writeText(tmp, text)
    fs.atomicMove(tmp, latest)
    copy(latest, snapshotDir / "${Dates.day(0)}.json")
    // 只留最近几天
    fs.list(snapshotDir).filter { it.name.matches(DAY_FILE) }.sortedByDescending { it.name }.drop(KEEP_DAYS).forEach { fs.delete(it, mustExist = false) }
    return all.size
  }

  /** 可用的自动备份，新的在前 */
  fun snapshots(): List<SnapshotInfo> {
    val days = fs.listOrNull(snapshotDir).orEmpty().filter { it.name.matches(DAY_FILE) }.sortedByDescending { it.name }
    return (listOf(rescue, latest, previous) + days)
        .filter(::isFile)
        .mapNotNull { f ->
          runCatching {
                val o = parse(readText(f))
                SnapshotInfo(f, count(o), o.prim("savedAt")?.longOrNull ?: fs.metadataOrNull(f)?.lastModifiedAtMillis ?: 0L)
              }
              .getOrNull()
        }
  }

  /** APP 里删除快件之后调用：如果删空了，记下来，避免首页误报「本机没有快件，发现备份」 */
  suspend fun noteDeleted() {
    if (dao.all().isEmpty()) {
      fs.createDirectories(snapshotDir)
      writeText(emptiedMarker, "${nowMillis()}")
    }
  }

  /** 本机没有快件、且不是在 APP 里正常删空的（例如数据库损坏被重建）：返回可用来恢复的备份 */
  fun rescueCandidate(): SnapshotInfo? = if (fs.exists(emptiedMarker)) null else snapshots().firstOrNull { it.count > 0 }

  /** 是不是「数据库重建前」留下的那份 */
  fun isRescue(f: Path) = f.name == "rescue.json"

  /** 从自动备份恢复（快照不含照片，恢复的是文字信息和定位） */
  suspend fun restoreSnapshot(f: Path): RestoreResult =
      restore(parse(readText(f)), emptyMap()).also {
        // 用过了就不再提示
        if (isRescue(f)) fs.delete(rescue, mustExist = false)
      }

  /** 清空全部数据时一并删除自动备份 */
  fun deleteSnapshots() {
    fs.deleteRecursively(snapshotDir, mustExist = false)
  }
}

/** 在一个事务里执行（安卓用 room-ktx 的 withTransaction，iOS 用写连接的事务） */
expect suspend fun <R> AppDatabase.inTransaction(block: suspend () -> R): R
