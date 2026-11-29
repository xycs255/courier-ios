package com.courier.helper.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// ---------- 网点查询：从网点汇总表（xlsx）导入，只存本机 ----------

/** 单元格之间的分隔符（单元格里不会有） */
private const val SEP = '\u001F'

/** 导入的一个工作表。[id] 是显示顺序，0 是主表（字段最多、月份最新） */
@Entity(tableName = "outlet_sheets")
data class OutletSheet(
    @PrimaryKey val id: Int,
    /** 原工作表名 */
    val name: String,
    /** 显示用的短名（「广佛汇总5月」→「广佛 5月」） */
    val label: String,
    /** 表头（[SEP] 分隔） */
    val fields: String,
    /** 有网点代码的行数 */
    val rowCount: Int,
    /** 导入的文件名 */
    val source: String,
    val importedAt: Long,
)

/** 工作表里的一行（一个网点）。[cells] 和所在表的 [OutletSheet.fields] 一一对应 */
@Entity(tableName = "outlet_rows", indices = [Index("code")])
data class OutletRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sheet: Int,
    val code: String,
    val cells: String,
)

@Dao
interface OutletDao {
  @Query("SELECT * FROM outlet_sheets ORDER BY id") suspend fun sheets(): List<OutletSheet>

  @Query("SELECT * FROM outlet_rows ORDER BY id") suspend fun rows(): List<OutletRow>

  @Query("SELECT COUNT(DISTINCT code) FROM outlet_rows") fun observeCount(): Flow<Int>

  @Insert suspend fun insertSheets(list: List<OutletSheet>)

  @Insert suspend fun insertRows(list: List<OutletRow>)

  @Query("DELETE FROM outlet_sheets") suspend fun clearSheets()

  @Query("DELETE FROM outlet_rows") suspend fun clearRows()
}

/** 汇总表里常用的列名 */
object OutletFields {
  const val CODE = "网点代码"
  const val NAME = "系统名称"
  const val TYPE = "类型"
  const val PCODE = "归属营业店代码"
  const val PNAME = "归属网点名称"
  const val ABBR = "简称"
  const val ZCODE = "片区代码"
  const val ZNAME = "片区名称"
  const val ZONE = "战区"
  const val BELONG = "归属"
  const val NOTE = "备注"
}

/** 有内容（表里的「-」也算空） */
fun String?.filled(): Boolean = this != null && this.isNotBlank() && this.trim() != "-"

/** 把 xlsx 的工作表变成网点数据：表头里有「网点代码」的工作表都导入（包括隐藏的） */
object OutletImport {
  class Result(val sheets: List<OutletSheet>, val rows: List<OutletRow>, val skipped: List<String>)

  fun parse(sheets: List<Xlsx.Sheet>, source: String, now: Long): Result {
    class Parsed(val index: Int, val sheet: Xlsx.Sheet, val fields: List<String>, val rows: List<Pair<String, List<String>>>)

    val parsed = mutableListOf<Parsed>()
    val skipped = mutableListOf<String>()
    sheets.forEachIndexed { index, sheet ->
      // 表头：前 10 行里有「网点代码」的那一行
      val headerAt = sheet.rows.take(10).indexOfFirst { row -> row.any { norm(it) == OutletFields.CODE } }
      if (headerAt < 0) {
        skipped += sheet.name.trim()
        return@forEachIndexed
      }
      val header = headerFields(sheet.rows[headerAt])
      val codeAt = header.indexOf(OutletFields.CODE)
      val keep = header.indices.filter { header[it] != null }
      val seen = HashSet<String>()
      val rows = mutableListOf<Pair<String, List<String>>>()
      for (r in headerAt + 1 until sheet.rows.size) {
        val row = sheet.rows[r]
        val code = cell(row, codeAt)
        // 空行、重复的表头、同一个表里重复的代码（留第一行）
        if (code.isEmpty() || code == OutletFields.CODE || !seen.add(code)) continue
        rows += code to keep.map { cell(row, it) }
      }
      if (rows.isEmpty()) skipped += sheet.name.trim() else parsed += Parsed(index, sheet, keep.map { header[it]!! }, rows)
    }
    // 字段多的在前，同样多的月份新的在前，再按工作簿里的顺序
    val ordered = parsed.sortedWith(compareByDescending<Parsed> { it.fields.size }.thenByDescending { month(it.sheet.name) }.thenBy { it.index })
    val outSheets = ordered.mapIndexed { i, p ->
      OutletSheet(i, p.sheet.name.trim(), label(p.sheet.name).ifEmpty { "工作表 ${p.index + 1}" }, p.fields.joinToString(SEP.toString()), p.rows.size, source, now)
    }
    val outRows = ordered.flatMapIndexed { i, p -> p.rows.map { (code, cells) -> OutletRow(sheet = i, code = code, cells = cells.joinToString(SEP.toString())) } }
    return Result(outSheets, outRows, skipped)
  }

  private fun cell(row: List<String>, i: Int): String =
      row.getOrNull(i)?.replace('\n', ' ')?.replace('\r', ' ')?.replace(SEP, ' ')?.trim().orEmpty()

  /** 表头去掉空白（换行、全角空格） */
  internal fun norm(s: String): String = s.filterNot { it.isWhitespace() || it == '　' }

  /**
   * 整理表头：空的和「-」不要（null）；单独的「工号」按旁边的姓名列改名（「工号」+「店经理」→「店经理工号」）；
   * 重名的加编号。
   */
  internal fun headerFields(row: List<String>): List<String?> {
    val raw = row.map { norm(it).takeUnless { h -> h.isEmpty() || h.all { c -> c == '-' } } }
    val used = HashSet<String>()
    return raw.mapIndexed { i, h ->
      if (h == null) return@mapIndexed null
      var name: String = h
      if (h == "工号") {
        val next = raw.getOrNull(i + 1)
        val prev = raw.getOrNull(i - 1)
        name =
            when {
              next != null && !next.contains("工号") && !next.contains("代码") -> next + "工号"
              prev != null && !prev.contains("工号") -> prev + "工号"
              else -> h
            }
      }
      var unique = name
      var n = 2
      while (!used.add(unique)) unique = "$name($n)".also { n++ }
      unique
    }
  }

  /** 「广佛汇总5月」→「广佛 5月」 */
  internal fun label(name: String): String =
      name.trim().replace("汇总", "").replace(Regex("(?<=[^\\d\\s])(?=\\d)"), " ").replace(Regex("\\s+"), " ").trim()

  /** 表名里的月份（没有为 0） */
  private fun month(name: String): Int = Regex("(\\d{1,2})月").findAll(name).lastOrNull()?.groupValues?.get(1)?.toIntOrNull() ?: 0
}

/** 一个工作表的结构 */
class BookSheet(val id: Int, val name: String, val label: String, val fields: List<String>, val rows: Int)

/** 一个网点：同一个代码在几个表里出现时，每个表一份记录 */
class Outlet(val code: String, val bySheet: Map<Int, Map<String, String>>) {
  /** 出现在哪些表（按表的顺序） */
  val sheets: List<Int> = bySheet.keys.sorted()

  /** 主记录：排在最前的表里的那一份 */
  val main: Map<String, String> get() = bySheet.getValue(sheets.first())

  val name: String get() = main[OutletFields.NAME].orEmpty()

  val type: String get() = main[OutletFields.TYPE].orEmpty()

  /** 搜索用：所有表里所有值连起来（小写） */
  internal val hay: String = bySheet.values.flatMap { it.values }.toSet().joinToString(" ").lowercase()
}

/** 内存里的网点表：搜索、按字段分组 */
class OutletBook(val sheets: List<BookSheet>, val outlets: List<Outlet>, val source: String, val importedAt: Long) {
  private val byCode = outlets.associateBy { it.code }
  private val groups = HashMap<String, List<Pair<String, Int>>>()

  operator fun get(code: String): Outlet? = byCode[code]

  /** 在某个表里有记录的网点数 */
  fun count(sheet: Int): Int = sheets.getOrNull(sheet)?.rows ?: 0

  /**
   * 搜索：空格分开的每个词都要出现在网点的某个值里（代码、名称、片区、人名、工号……都行）。
   * 排序：代码完全相同 > 代码开头 > 代码包含 > 名称相同 > 名称开头 > 名称包含 > 简称 > 归属网点 > 其他。
   */
  fun search(query: String): List<Outlet> {
    val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (terms.isEmpty()) return emptyList()
    val q0 = terms.first()
    val out = ArrayList<Pair<Int, Outlet>>()
    for (o in outlets) {
      if (terms.any { !o.hay.contains(it) }) continue
      val c = o.code.lowercase()
      val n = o.name.lowercase()
      var s =
          when {
            c == q0 -> 1000
            c.startsWith(q0) -> 700 - minOf(c.length, 60)
            c.contains(q0) -> 500
            n == q0 -> 450
            n.startsWith(q0) -> 400
            n.contains(q0) -> 300
            o.main[OutletFields.ABBR].orEmpty().lowercase().contains(q0) -> 250
            o.main[OutletFields.PNAME].orEmpty().lowercase().contains(q0) -> 120
            else -> 10
          }
      if (o.sheets.first() == 0) s += 5
      out += s to o
    }
    return out.sortedWith(compareByDescending<Pair<Int, Outlet>> { it.first }.thenBy { it.second.code }).map { it.second }
  }

  /** 按某个字段分组：(值, 网点数)，网点多的在前。每个网点取它排在最前、有这个字段的表 */
  fun groupBy(field: String): List<Pair<String, Int>> =
      groups.getOrPut(field) {
        val m = HashMap<String, Int>()
        for (o in outlets) {
          val v = o.sheets.firstNotNullOfOrNull { si -> o.bySheet.getValue(si)[field]?.takeIf { it.filled() } } ?: continue
          m[v] = (m[v] ?: 0) + 1
        }
        m.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value }
      }

  /** 某个字段等于某个值的网点（任一个表里是就算） */
  fun listBy(field: String, value: String): List<Outlet> = outlets.filter { o -> o.bySheet.values.any { it[field] == value } }

  /** 同一个归属营业店下的其他网点（按 [sheet] 表里的归属） */
  fun siblings(o: Outlet, sheet: Int): List<Outlet> {
    val p = o.bySheet[sheet]?.get(OutletFields.PCODE)?.takeIf { it.filled() } ?: return emptyList()
    return outlets.filter { it.code != o.code && it.bySheet[sheet]?.get(OutletFields.PCODE) == p }
  }

  companion object {
    fun build(sheets: List<OutletSheet>, rows: List<OutletRow>): OutletBook {
      val fields = sheets.associate { it.id to it.fields.split(SEP) }
      val records = LinkedHashMap<String, HashMap<Int, Map<String, String>>>()
      for (r in rows) {
        val fl = fields[r.sheet] ?: continue
        val cells = r.cells.split(SEP)
        val rec = LinkedHashMap<String, String>()
        for (i in fl.indices) cells.getOrNull(i)?.takeIf { it.isNotEmpty() }?.let { rec[fl[i]] = it }
        records.getOrPut(r.code) { HashMap() }.getOrPut(r.sheet) { rec }
      }
      val outlets = records.map { (code, by) -> Outlet(code, by) }.sortedBy { it.code }
      val book = sheets.map { BookSheet(it.id, it.name, it.label, fields.getValue(it.id), it.rowCount) }
      return OutletBook(book, outlets, sheets.firstOrNull()?.source.orEmpty(), sheets.firstOrNull()?.importedAt ?: 0L)
    }
  }
}

/** 网点数据：导入、清空、读到内存（读一次，之后都用内存里的） */
class OutletStore(private val db: AppDatabase) {
  class Summary(val sheets: List<String>, val outlets: Int, val skipped: List<String>)

  private val mutex = Mutex()
  private var loaded = false
  private var cached: OutletBook? = null
  private val _version = MutableStateFlow(0)

  /** 导入或清空后加一（页面据此重新读取） */
  val version: StateFlow<Int> = _version

  /** 没有数据时为 null */
  suspend fun book(): OutletBook? =
      mutex.withLock {
        if (!loaded) {
          val sheets = db.outlets().sheets()
          cached = if (sheets.isEmpty()) null else OutletBook.build(sheets, db.outlets().rows())
          loaded = true
        }
        cached
      }

  /** 导入 xlsx：替换原来的全部网点数据 */
  suspend fun import(bytes: ByteArray, source: String): Summary = importSheets(Xlsx.read(bytes), source)

  /** 导入已经读出来的工作表 */
  suspend fun importSheets(sheets: List<Xlsx.Sheet>, source: String): Summary {
    val r = OutletImport.parse(sheets, source, nowMillis())
    if (r.rows.isEmpty()) throw IllegalArgumentException("表里没找到网点：需要有一列表头是「网点代码」")
    val dao = db.outlets()
    db.inTransaction {
      dao.clearRows()
      dao.clearSheets()
      dao.insertSheets(r.sheets)
      r.rows.chunked(500).forEach { dao.insertRows(it) }
    }
    val book = OutletBook.build(r.sheets, r.rows)
    mutex.withLock {
      cached = book
      loaded = true
    }
    _version.value++
    return Summary(r.sheets.map { "${it.label}（${it.rowCount}）" }, book.outlets.size, r.skipped)
  }

  suspend fun clear() {
    val dao = db.outlets()
    db.inTransaction {
      dao.clearRows()
      dao.clearSheets()
    }
    mutex.withLock {
      cached = null
      loaded = true
    }
    _version.value++
  }
}
