package com.courier.helper.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.ConstructedBy
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "parcels", indices = [Index(value = ["waybillNo"], unique = true), Index("deliveryDate")])
data class Parcel(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val waybillNo: String,
    val name: String = "",
    val phone: String = "",
    val address: String,
    val remark: String = "",
    /** 派送日期 yyyy-MM-dd */
    val deliveryDate: String,
    /** 高德坐标（GCJ-02），为空表示未定位 */
    val lat: Double? = null,
    val lng: Double? = null,
    /** 定位是否可靠（门牌号/兴趣点级别或地图手动选点） */
    val geoReliable: Boolean = false,
    val delivered: Boolean = false,
    /** 规划后的派送顺序，从 1 开始 */
    val seq: Int? = null,
    val createdAt: Long = nowMillis(),
    val deliveredAt: Long? = null,
    // ---- v2 ----
    /** 面单照片（应用私有目录内的文件路径），随记录一起清理 */
    val photoPath: String? = null,
    /** 面单 OCR 原文（按行，\n 分隔），用于后台二次核对 */
    val ocrText: String? = null,
    /** 后台核对结果，见 [CheckStatus] */
    val checkStatus: Int = CheckStatus.PENDING,
    /** 核对问题，每行一条："级别|说明" */
    val checkNotes: String = "",
    val checkedAt: Long? = null,
    // ---- v3 ----
    /** 异常原因（联系不上、拒收等），为空表示正常 */
    val exception: String? = null,
    val exceptionAt: Long? = null,
    // ---- v4 ----
    /** 送达留证照片（放门卫、快递柜等） */
    val proofPath: String? = null,
    // ---- v5 ----
    /** 签收方式（本人签收、门卫代收等），送达时选择；未送达为空 */
    val signType: String? = null,
    /** 签收补充说明（代收人、放置位置） */
    val signNote: String = "",
) {
  val located: Boolean
    get() = lat != null && lng != null

  /** 需要处理：未送达，且有异常 / 未定位 / 核对有问题 */
  val needsAttention: Boolean
    get() = !delivered && (exception != null || !located || checkStatus >= CheckStatus.WARN)

  /** 还需要派送：未送达且没有异常 */
  val pending: Boolean
    get() = !delivered && exception == null
}

/** 常用异常原因 */
val EXCEPTION_REASONS = listOf("联系不上收件人", "收件人拒收", "地址错误 / 找不到", "收件人不在，约定再派", "包裹破损", "其他")

/** 某天的快件数（首页日期切换上显示） */
data class DateCount(val deliveryDate: String, val n: Int)

@Dao
interface ParcelDao {
  @Query("SELECT deliveryDate, COUNT(*) AS n FROM parcels WHERE deliveryDate IN (:dates) GROUP BY deliveryDate")
  fun observeCounts(dates: List<String>): Flow<List<DateCount>>

  @Query("SELECT * FROM parcels WHERE deliveryDate = :date ORDER BY delivered ASC, CASE WHEN seq IS NULL THEN 1 ELSE 0 END, seq ASC, createdAt ASC")
  fun observeByDate(date: String): Flow<List<Parcel>>

  @Query("SELECT * FROM parcels WHERE id = :id") fun observe(id: Long): Flow<Parcel?>

  @Query("SELECT * FROM parcels WHERE deliveryDate = :date AND delivered = 0 AND exception IS NULL ORDER BY CASE WHEN seq IS NULL THEN 1 ELSE 0 END, seq ASC, createdAt ASC")
  suspend fun pendingByDate(date: String): List<Parcel>

  @Query("SELECT * FROM parcels WHERE deliveryDate = :date") suspend fun byDate(date: String): List<Parcel>

  @Query("SELECT * FROM parcels WHERE checkStatus = 0 AND deliveryDate >= :from") suspend fun unchecked(from: String): List<Parcel>

  @Query("SELECT * FROM parcels WHERE id = :id") suspend fun get(id: Long): Parcel?

  /** 还没定位的件（没信号时先保存的） */
  @Query("SELECT * FROM parcels WHERE lat IS NULL AND delivered = 0 AND deliveryDate >= :from") suspend fun unlocated(from: String): List<Parcel>

  /** 补定位：只在仍未定位、地址也没被改过时写入，返回是否写入 */
  @Query("UPDATE parcels SET lat = :lat, lng = :lng, geoReliable = :reliable, seq = NULL WHERE id = :id AND lat IS NULL AND address = :address")
  suspend fun setLocationIfUnchanged(id: Long, lat: Double, lng: Double, reliable: Boolean, address: String): Int

  /** 全部快件（备份用），按派送日期、登记时间排序 */
  @Query("SELECT * FROM parcels ORDER BY deliveryDate, createdAt") suspend fun all(): List<Parcel>

  @Query("SELECT COUNT(*) FROM parcels") fun observeTotal(): Flow<Int>

  @Query("SELECT * FROM parcels WHERE waybillNo = :no LIMIT 1") suspend fun findByWaybill(no: String): Parcel?

  @Insert suspend fun insert(p: Parcel): Long

  @Update suspend fun update(p: Parcel)

  @Delete suspend fun delete(p: Parcel)

  @Query("UPDATE parcels SET delivered = :delivered, deliveredAt = :at WHERE id = :id")
  suspend fun setDelivered(id: Long, delivered: Boolean, at: Long?)

  @Query("UPDATE parcels SET seq = :seq WHERE id = :id") suspend fun setSeq(id: Long, seq: Int)

  @Query("UPDATE parcels SET exception = :reason, exceptionAt = :at, seq = NULL WHERE id = :id")
  suspend fun setException(id: Long, reason: String?, at: Long?)

  /** 送达时同时清除异常 */
  @Query("UPDATE parcels SET delivered = 1, deliveredAt = :at, exception = NULL, exceptionAt = NULL WHERE id = :id")
  suspend fun markDelivered(id: Long, at: Long)

  /** 签收送达：记录签收方式和留证照片，同时清除异常 */
  @Query(
      "UPDATE parcels SET delivered = 1, deliveredAt = :at, exception = NULL, exceptionAt = NULL, signType = :type, signNote = :note, proofPath = :proof WHERE id = :id")
  suspend fun markSigned(id: Long, at: Long, type: String, note: String, proof: String?)

  /** 撤销送达：签收方式一起清除（留证照片保留） */
  @Query("UPDATE parcels SET delivered = 0, deliveredAt = NULL, signType = NULL, signNote = '' WHERE id = :id")
  suspend fun undoDelivered(id: Long)

  /** 改约：换派送日期，清除异常和顺序，备注里记录改约 */
  @Query("UPDATE parcels SET deliveryDate = :date, exception = NULL, exceptionAt = NULL, seq = NULL, delivered = 0, deliveredAt = NULL, remark = :remark WHERE id = :id")
  suspend fun reschedule(id: Long, date: String, remark: String)

  /** 搜索（运单号 / 姓名 / 电话 / 地址），最近的在前 */
  @Query("SELECT * FROM parcels WHERE waybillNo LIKE :q OR name LIKE :q OR phone LIKE :q OR address LIKE :q ORDER BY deliveryDate DESC, createdAt DESC LIMIT 200")
  fun search(q: String): Flow<List<Parcel>>

  @Query("UPDATE parcels SET checkStatus = :status, checkNotes = :notes, checkedAt = :at WHERE id = :id")
  suspend fun setCheck(id: Long, status: Int, notes: String, at: Long)

  @Query("SELECT photoPath FROM parcels WHERE deliveryDate < :before AND photoPath IS NOT NULL UNION ALL SELECT proofPath FROM parcels WHERE deliveryDate < :before AND proofPath IS NOT NULL")
  suspend fun photosBefore(before: String): List<String>

  @Query("UPDATE parcels SET proofPath = :path WHERE id = :id") suspend fun setProof(id: Long, path: String?)

  /** 所有被记录引用的照片（用于清理没人引用的残留照片） */
  @Query("SELECT photoPath FROM parcels WHERE photoPath IS NOT NULL UNION ALL SELECT proofPath FROM parcels WHERE proofPath IS NOT NULL")
  suspend fun allPhotoPaths(): List<String>

  /** 清理派送日期早于 [before] 的记录，避免收件人信息长期留存 */
  @Query("DELETE FROM parcels WHERE deliveryDate < :before") suspend fun deleteBefore(before: String): Int
}

/**
 * 常送地址库：快递员保存过的地址（只存本机）。用来纠正面单识别的错字，
 * 180 天没用过的自动删除，可在「我的 → 数据与备份」清空。
 */
@Entity(tableName = "address_book", indices = [Index(value = ["key"], unique = true)])
data class AddressEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 比较用的统一写法（AddressBook.normalize） */
    val key: String,
    /** 原样地址 */
    val address: String,
    val lat: Double? = null,
    val lng: Double? = null,
    val uses: Int = 1,
    val lastUsed: Long = nowMillis(),
)

@Dao
interface AddressBookDao {
  @Query("SELECT * FROM address_book ORDER BY uses DESC, lastUsed DESC") suspend fun all(): List<AddressEntry>

  @Query("SELECT * FROM address_book WHERE key = :key") suspend fun byKey(key: String): AddressEntry?

  @Insert suspend fun insert(e: AddressEntry): Long

  @Update suspend fun update(e: AddressEntry)

  @Query("SELECT COUNT(*) FROM address_book") fun observeCount(): Flow<Int>

  @Query("DELETE FROM address_book") suspend fun clear()

  /** 很久没用的删掉；超过上限时删最久没用的 */
  @Query("DELETE FROM address_book WHERE lastUsed < :before") suspend fun deleteUnusedBefore(before: Long): Int

  @Query("DELETE FROM address_book WHERE id NOT IN (SELECT id FROM address_book ORDER BY lastUsed DESC LIMIT :keep)")
  suspend fun keepRecent(keep: Int)
}

@Database(entities = [Parcel::class, AddressEntry::class, OutletSheet::class, OutletRow::class], version = 7, exportSchema = true)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
  abstract fun parcels(): ParcelDao

  abstract fun addressBook(): AddressBookDao

  abstract fun outlets(): OutletDao

  companion object {
    /**
     * 各版本之间的升级语句（安卓、iOS 共用）：(从, 到, 语句)。
     * 新加一列 / 一张表时在这里加一条，同时 version + 1。
     */
    val MIGRATIONS: List<Triple<Int, Int, List<String>>> =
        listOf(
            // v1 → v2：面单照片、OCR 原文、后台核对结果
            Triple(
                1,
                2,
                listOf(
                    "ALTER TABLE parcels ADD COLUMN photoPath TEXT",
                    "ALTER TABLE parcels ADD COLUMN ocrText TEXT",
                    "ALTER TABLE parcels ADD COLUMN checkStatus INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE parcels ADD COLUMN checkNotes TEXT NOT NULL DEFAULT ''",
                    "ALTER TABLE parcels ADD COLUMN checkedAt INTEGER")),
            // v2 → v3：异常件
            Triple(2, 3, listOf("ALTER TABLE parcels ADD COLUMN exception TEXT", "ALTER TABLE parcels ADD COLUMN exceptionAt INTEGER")),
            // v3 → v4：送达留证照片
            Triple(3, 4, listOf("ALTER TABLE parcels ADD COLUMN proofPath TEXT")),
            // v4 → v5：签收方式
            Triple(4, 5, listOf("ALTER TABLE parcels ADD COLUMN signType TEXT", "ALTER TABLE parcels ADD COLUMN signNote TEXT NOT NULL DEFAULT ''")),
            // v5 → v6：常送地址库
            Triple(
                5,
                6,
                listOf(
                    "CREATE TABLE IF NOT EXISTS `address_book` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT NOT NULL, " +
                        "`address` TEXT NOT NULL, `lat` REAL, `lng` REAL, `uses` INTEGER NOT NULL, `lastUsed` INTEGER NOT NULL)",
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_address_book_key` ON `address_book` (`key`)")),
            // v6 → v7：网点查询（从网点汇总表导入）
            Triple(
                6,
                7,
                listOf(
                    "CREATE TABLE IF NOT EXISTS `outlet_sheets` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `label` TEXT NOT NULL, `fields` TEXT NOT NULL, " +
                        "`rowCount` INTEGER NOT NULL, `source` TEXT NOT NULL, `importedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE TABLE IF NOT EXISTS `outlet_rows` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sheet` INTEGER NOT NULL, `code` TEXT NOT NULL, `cells` TEXT NOT NULL)",
                    "CREATE INDEX IF NOT EXISTS `index_outlet_rows_code` ON `outlet_rows` (`code`)")),
        )
  }
}

/** Room 按平台生成的构造器（安卓、iOS 各一份） */
@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
  override fun initialize(): AppDatabase
}
