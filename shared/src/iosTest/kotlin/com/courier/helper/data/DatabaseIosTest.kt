package com.courier.helper.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory

/** iPhone 上的数据库：增删查、中文搜索、从 v1 升级（数据都是编的） */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
class DatabaseIosTest {
  private fun memDb() = Room.inMemoryDatabaseBuilder<AppDatabase>().setDriver(BundledSQLiteDriver()).build()

  @Test
  fun crudAndSearch() = runBlocking {
    val db = memDb()
    val dao = db.parcels()
    val id = dao.insert(Parcel(waybillNo = "SF0000000000001", name = "测试一", phone = "13800000000", address = "测试市测试区测试路1号", deliveryDate = "2026-01-02", seq = 2))
    dao.insert(Parcel(waybillNo = "SF0000000000002", name = "测试二", address = "测试市测试区测试路2号", deliveryDate = "2026-01-02", seq = 1))
    dao.insert(Parcel(waybillNo = "SF0000000000003", name = "测试三", address = "别的路3号", deliveryDate = "2026-01-03"))
    assertEquals(listOf("测试二", "测试一"), dao.observeByDate("2026-01-02").first().map { it.name })
    assertEquals(2, dao.search("%测试路%").first().size)
    dao.markDelivered(id, 5_000)
    assertEquals(true, dao.get(id)!!.delivered)
    assertEquals(listOf("测试二"), dao.pendingByDate("2026-01-02").map { it.name })
    assertEquals(listOf(2), dao.observeCounts(listOf("2026-01-02")).first().map { it.n })
    db.close()
  }

  @Test
  fun upgradeFromV1() = runBlocking {
    val path = NSTemporaryDirectory() + "migration-ios-test.db"
    NSFileManager.defaultManager.removeItemAtPath(path, null)
    BundledSQLiteDriver().open(path).apply {
      execSQL(
          "CREATE TABLE IF NOT EXISTS `parcels` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `waybillNo` TEXT NOT NULL, `name` TEXT NOT NULL, `phone` TEXT NOT NULL, `address` TEXT NOT NULL, `remark` TEXT NOT NULL, `deliveryDate` TEXT NOT NULL, `lat` REAL, `lng` REAL, `geoReliable` INTEGER NOT NULL, `delivered` INTEGER NOT NULL, `seq` INTEGER, `createdAt` INTEGER NOT NULL, `deliveredAt` INTEGER)")
      execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_parcels_waybillNo` ON `parcels` (`waybillNo`)")
      execSQL("CREATE INDEX IF NOT EXISTS `index_parcels_deliveryDate` ON `parcels` (`deliveryDate`)")
      execSQL(
          "INSERT INTO parcels (waybillNo,name,phone,address,remark,deliveryDate,lat,lng,geoReliable,delivered,seq,createdAt) " +
              "VALUES ('SF0000000000009','测试人','1*0000','测试市测试区测试路9号','', '2026-01-02', 23.1, 113.2, 1, 0, 2, 1000)")
      execSQL("PRAGMA user_version = 1")
      close()
    }
    val db = Room.databaseBuilder<AppDatabase>(name = path).setDriver(BundledSQLiteDriver()).addMigrations(*iosMigrations()).build()
    val p = db.parcels().findByWaybill("SF0000000000009")!!
    assertEquals("测试人", p.name)
    assertEquals(2, p.seq)
    assertEquals(CheckStatus.PENDING, p.checkStatus)
    assertNull(p.proofPath)
    assertEquals(0, db.addressBook().all().size)
    db.close()
  }
}
