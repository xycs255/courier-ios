package com.courier.helper.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSTemporaryDirectory

/** iPhone 上的自动备份：快照、误删找回、坏备份整批回滚（数据是编的） */
class BackupIosTest {
  @Test
  fun snapshotAndRestore() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder<AppDatabase>().setDriver(BundledSQLiteDriver()).build()
    val dir = (NSTemporaryDirectory() + "backup-ios-test").toPath()
    FileSystem.SYSTEM.deleteRecursively(dir, mustExist = false)
    FileSystem.SYSTEM.createDirectories(dir)
    val backup = Backup(db, dir)
    val dao = db.parcels()
    repeat(5) { dao.insert(Parcel(waybillNo = "SF00000000001$it", name = "测试$it", address = "测试路${it}号", deliveryDate = "2026-01-02")) }
    assertEquals(5, backup.snapshot("test"))
    dao.delete(dao.findByWaybill("SF000000000012")!!)
    assertEquals(4, backup.snapshot("test"))
    val prev = backup.snapshots().first { it.file.name == "previous.json" }
    assertEquals(5, prev.count)
    // 从删除前的那份找回
    val r = backup.restoreSnapshot(prev.file)
    assertEquals(1, r.added)
    assertEquals(4, r.skipped)
    assertEquals(5, dao.all().size)

    // 第二条缺派送日期：整批回滚
    val bad = Backup.parse("""{"format":1,"parcels":[{"waybillNo":"SF2","deliveryDate":"2026-11-24","address":"a"},{"waybillNo":"SF3"}]}""")
    assertTrue(runCatching { backup.restore(bad, emptyMap()) }.isFailure)
    assertNull(dao.findByWaybill("SF2"))

    backup.deleteSnapshots()
    assertTrue(backup.snapshots().isEmpty())
    db.close()
  }

  @Test
  fun zipExportAndRestore() = runBlocking {
    val fs = FileSystem.SYSTEM
    fun newDb() = Room.inMemoryDatabaseBuilder<AppDatabase>().setDriver(BundledSQLiteDriver()).build()
    val dirA = (NSTemporaryDirectory() + "backup-zip-a").toPath()
    val dirB = (NSTemporaryDirectory() + "backup-zip-b").toPath()
    listOf(dirA, dirB).forEach { fs.deleteRecursively(it, mustExist = false); fs.createDirectories(it / "photos") }
    val photo = dirA / "photos" / "label.jpg"
    fs.write(photo) { write(ByteArray(5000) { (it % 251).toByte() }) }
    val a = newDb()
    a.parcels().insert(Parcel(waybillNo = "SF000000000021", name = "测试", address = "测试路1号", deliveryDate = "2026-01-02", photoPath = photo.toString()))
    a.parcels().insert(Parcel(waybillNo = "SF000000000022", name = "测试二", address = "测试路2号", deliveryDate = "2026-01-02"))
    val (bytes, n) = Backup(a, dirA).exportZipBytes("test")
    assertEquals(2, n)
    val b = newDb()
    val r = Backup(b, dirB).restoreZipBytes(bytes)
    assertEquals(2, r.added)
    assertEquals(1, r.photos)
    val restored = b.parcels().findByWaybill("SF000000000021")!!.photoPath!!.toPath()
    assertTrue(fs.read(restored) { readByteArray() }.contentEquals(fs.read(photo) { readByteArray() }))
    // 只有 parcels.json 文本的旧备份
    val again = Backup(newDb(), dirB).restoreZipBytes(Backup.document(a.parcels().all(), "test").toString().encodeToByteArray())
    assertEquals(2, again.added)
    a.close()
    b.close()
  }
}
