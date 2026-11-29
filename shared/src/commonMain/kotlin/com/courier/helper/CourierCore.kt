package com.courier.helper

import com.courier.helper.amap.GeocodeResult
import com.courier.helper.amap.Regeo
import com.courier.helper.data.AddressEntry
import com.courier.helper.data.AppDatabase
import com.courier.helper.data.Backup
import com.courier.helper.data.CheckStatus
import com.courier.helper.data.Parcel
import com.courier.helper.data.Prefs
import com.courier.helper.data.nowMillis
import com.courier.helper.logic.AddressBook
import com.courier.helper.logic.Dates
import com.courier.helper.logic.GeoPoint
import com.courier.helper.logic.Verifier
import com.courier.helper.logic.VerifyInput
import com.courier.helper.util.hardTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/**
 * 派件助手的业务逻辑（安卓、iOS 共用）：后台二次核对、删除、常送地址库、启动时的清理和自动备份。
 * 和平台有关的（高德定位、逆地理）由各平台传进来。
 */
class CourierCore(
    val db: AppDatabase,
    val prefs: Prefs,
    val backup: Backup,
    /** 面单 / 留证照片目录 */
    private val photoDir: Path,
    /** APP 级别的协程：离开页面也会做完 */
    val scope: CoroutineScope,
    private val appVersion: String,
    /** 地址 → 坐标（地理编码 + 楼宇名核对） */
    private val geocoder: suspend (address: String, city: String) -> GeocodeResult,
    /** 坐标 → 城市、区县 */
    private val regeo: suspend (GeoPoint) -> Regeo,
    private val fs: FileSystem = FileSystem.SYSTEM,
) {
  /** 网点查询的数据（从网点汇总表导入） */
  val outlets = com.courier.helper.data.OutletStore(db)

  // ---------- 启动 ----------

  /**
   * APP 启动时做一次：清理过期记录和照片、残留照片、半年没用的常送地址；
   * 数据库若被重建成空库先把快照另存；补做没完成的核对和定位。[extraCleanup] 给平台清理自己的缓存。
   */
  suspend fun startup(extraCleanup: suspend (cutoffMs: Long) -> Unit = {}) {
    // 自动清理过期记录和面单照片，避免收件人信息长期留存在手机上
    val before = Dates.day(-prefs.retentionDays)
    db.parcels().photosBefore(before).forEach { delete(it) }
    if (db.parcels().deleteBefore(before) > 0) {
      // 全部过期删空了：快照里也只剩过期记录，一并删除
      if (db.parcels().all().isEmpty()) backup.deleteSnapshots() else runCatching { backup.snapshot(appVersion, keepPrevious = false) }
      backup.noteDeleted()
    }
    sweepOrphanPhotos(extraCleanup)
    // 常送地址库：半年没用的删掉，最多留 3000 条
    runCatching {
      db.addressBook().deleteUnusedBefore(nowMillis() - 180L * 24 * 3600_000)
      db.addressBook().keepRecent(3000)
    }
    runCatching { backup.preserveForRescue() }
    // 补做上次没完成的核对，以及之前没定位成功的件（去重，每件只做一次）
    (db.parcels().unchecked(Dates.day(-1)) + db.parcels().unlocated(Dates.day(0))).distinctBy { it.id }.forEach { verifyNow(it.id) }
  }

  /** 自动备份：数据有变动 5 秒后写一份快照（一直运行） */
  @OptIn(FlowPreview::class)
  suspend fun autoSnapshot(onError: (Throwable) -> Unit = {}) {
    db.invalidationTracker.createFlow("parcels").debounce(5_000).collect { runCatching { backup.snapshot(appVersion) }.onFailure(onError) }
  }

  /**
   * 清理残留照片：识别中途退出、进程被回收等情况下，照片可能已保存但没写进任何记录。
   * 只删超过 1 小时、且没有被任何快件引用的文件（正在登记中的照片不会被误删）。
   */
  suspend fun sweepOrphanPhotos(extraCleanup: suspend (cutoffMs: Long) -> Unit = {}) {
    val cutoff = nowMillis() - 3_600_000
    val used = db.parcels().allPhotoPaths().toSet()
    fs.listOrNull(photoDir).orEmpty()
        .filter { (fs.metadataOrNull(it)?.lastModifiedAtMillis ?: Long.MAX_VALUE) < cutoff && it.toString() !in used }
        .forEach { fs.delete(it, mustExist = false) }
    extraCleanup(cutoff)
  }

  private fun delete(path: String) {
    runCatching { fs.delete(path.toPath(), mustExist = false) }
  }

  // ---------- 后台二次核对 ----------

  private val verifyLock = Mutex()

  /** 保存或修改后调用：在后台核对，不阻塞登记 */
  fun verifyLater(id: Long) {
    scope.launch { verifyNow(id) }
  }

  /** 恢复备份后：补做核对 */
  fun verifyRestored() {
    scope.launch { db.parcels().unchecked("0000-00-00").forEach { verifyNow(it.id) } }
  }

  /**
   * 核对一件。联网的部分（补定位、逆地理）在锁外进行，并有真正的超时；
   * 只有「读取 → 核对 → 写回」在锁内，信号差时用户手动的重新核对不用排在长队后面。
   */
  suspend fun verifyNow(id: Long) {
    val dao = db.parcels()
    val p0 = dao.get(id) ?: return
    val online = prefs.privacyAgreed && prefs.amapKey.isNotBlank()
    // 没信号时先保存的件：联网后补定位。只在地址没变、仍未定位时写回（期间被手动改过就不覆盖）
    if (!p0.located && p0.address.isNotBlank() && online) {
      runCatching { hardTimeout(15_000) { geocoder(p0.address, prefs.city) } }.getOrNull()?.let { g ->
        dao.setLocationIfUnchanged(p0.id, g.point.lat, g.point.lng, g.reliable, p0.address)
      }
    }
    val p1 = dao.get(id) ?: return
    val point = if (p1.located) GeoPoint(p1.lat!!, p1.lng!!) else null
    val rg = if (point != null && online) runCatching { hardTimeout(15_000) { regeo(point) } }.getOrNull() else null
    verifyLock.withLock {
      val p = dao.get(id) ?: return
      // 联网期间位置或地址被改过：这次结果作废（改动处会再触发一次核对）
      if (p.lat != p1.lat || p.lng != p1.lng || p.address != p1.address) return
      val sameDay = dao.byDate(p.deliveryDate).filter { it.id != p.id }
      val issues =
          Verifier.verify(
              VerifyInput(
                  waybillNo = p.waybillNo,
                  name = p.name,
                  phone = p.phone,
                  address = p.address,
                  point = point,
                  geoReliable = p.geoReliable,
                  ocrLines = p.ocrText?.lines()?.filter { it.isNotBlank() },
                  regeoCity = rg?.city,
                  regeoDistrict = rg?.district,
                  cityHint = prefs.city,
                  otherPoints = sameDay.filter { it.located }.map { GeoPoint(it.lat!!, it.lng!!) },
                  sameRecipient =
                      sameDay.filter { p.name.isNotBlank() && it.name == p.name && sameAddress(it.address, p.address) }.map { it.waybillNo },
              ))
      dao.setCheck(p.id, Verifier.status(issues), Verifier.encode(issues), nowMillis())
    }
  }

  private fun sameAddress(a: String, b: String) = a.replace(Regex("\\s"), "") == b.replace(Regex("\\s"), "")

  /** 标记为需要重新核对并执行 */
  suspend fun recheck(id: Long) {
    db.parcels().setCheck(id, CheckStatus.PENDING, "", nowMillis())
    verifyNow(id)
  }

  /** 在 APP 级别的协程里重新核对：离开页面也会做完，不会卡在「核对中」 */
  fun recheckLater(id: Long, done: suspend () -> Unit = {}) {
    scope.launch {
      recheck(id)
      done()
    }
  }

  // ---------- 删除 ----------

  /** 删除快件和它的面单照片 */
  suspend fun deleteParcel(p: Parcel) {
    db.parcels().delete(p)
    backup.noteDeleted()
    p.photoPath?.let(::delete)
    p.proofPath?.let(::delete)
  }

  /** 清空全部：快件、照片、常送地址、自动备份 */
  suspend fun deleteAll() {
    fs.listOrNull(photoDir).orEmpty().forEach { fs.delete(it, mustExist = false) }
    db.parcels().deleteBefore("9999-12-31")
    db.addressBook().clear()
    backup.deleteSnapshots()
  }

  // ---------- 常送地址库 ----------

  /** 保存快件时记下地址（已有就加使用次数、更新位置） */
  suspend fun rememberAddress(address: String, lat: Double?, lng: Double?, reliable: Boolean) {
    val key = AddressBook.normalize(address)
    if (key.length < 6) return
    runCatching {
      val dao = db.addressBook()
      val old = dao.byKey(key)
      val now = nowMillis()
      if (old == null) dao.insert(AddressEntry(key = key, address = address.trim(), lat = if (reliable) lat else null, lng = if (reliable) lng else null, lastUsed = now))
      else dao.update(old.copy(address = address.trim(), uses = old.uses + 1, lastUsed = now, lat = if (reliable) lat else old.lat, lng = if (reliable) lng else old.lng))
    }
  }

  /** 在常送地址库里找和识别结果最像的地址 */
  suspend fun matchAddress(address: String): AddressBook.Match? =
      runCatching { AddressBook.match(address, db.addressBook().all().map { AddressBook.Entry(it.address, it.uses) }) }.getOrNull()
}
