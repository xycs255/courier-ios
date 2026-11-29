package com.courier.helper.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import okio.Buffer

/** xlsx 读取和网点查询（数据全是编的） */
class OutletsTest {
  // ---------- 造一个小 xlsx ----------

  private fun xlsx(sheets: List<Triple<String, Boolean, String>>, shared: List<String>): ByteArray {
    val buf = Buffer()
    Zip.Writer(buf).use { z ->
      val list = sheets.mapIndexed { i, (name, hidden, _) ->
        """<sheet name="$name" sheetId="${i + 7}"${if (hidden) " state=\"hidden\"" else ""} r:id="rId${i + 1}"/>"""
      }
      z.add(
          "xl/workbook.xml",
          """<?xml version="1.0" encoding="UTF-8"?><workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${list.joinToString("")}</sheets></workbook>"""
              .encodeToByteArray())
      val rels = sheets.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Type="x/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" }
      z.add("xl/_rels/workbook.xml.rels", """<Relationships>$rels<Relationship Id="rIdS" Type="x/sharedStrings" Target="sharedStrings.xml"/></Relationships>""".encodeToByteArray())
      z.add("xl/sharedStrings.xml", """<sst count="${shared.size}">${shared.joinToString("")}</sst>""".encodeToByteArray())
      sheets.forEachIndexed { i, (_, _, data) ->
        z.add("xl/worksheets/sheet${i + 1}.xml", """<worksheet><sheetPr><tabColor rgb="FF00B050"/></sheetPr><cols><col min="1" max="2"/></cols><sheetData>$data</sheetData><rowBreaks count="0"/></worksheet>""".encodeToByteArray())
      }
    }
    return buf.readByteArray()
  }

  private fun si(t: String) = "<si><t>$t</t></si>"

  /** 一行：每个值是共享字符串的序号（Int）、数字（Double / Long 写成字符串前加 #）或内联文字 */
  private fun row(r: Int, vararg cells: Pair<String, Any>): String =
      "<row r=\"$r\" spans=\"1:9\">" +
          cells.joinToString("") { (ref, v) ->
            when (v) {
              is Int -> "<c r=\"$ref$r\" s=\"3\" t=\"s\"><v>$v</v></c>"
              is String -> if (v.startsWith("#")) "<c r=\"$ref$r\"><v>${v.drop(1)}</v></c>" else "<c r=\"$ref$r\" t=\"inlineStr\"><is><t>$v</t></is></c>"
              else -> ""
            }
          } +
          "<c r=\"XEI$r\" s=\"21\"/></row>"

  @Test
  fun readsCellsSharedStringsAndNumbers() {
    val shared =
        listOf(
            si("网点代码"),
            si("系统名称"),
            "<si><r><rPr><b/></rPr><t>示例</t></r><r><t xml:space=\"preserve\">营业部 </t></r><rPh sb=\"0\" eb=\"1\"><t>シ</t></rPh></si>",
            si("A&amp;B &lt;店&gt;"),
            "<si><t/></si>",
            si("备注_x000D_第二行"))
    val sheet =
        row(1, "A" to 0, "B" to 1) +
            row(2, "A" to "#123456789", "B" to 2, "D" to 3) +
            "<row r=\"3\"/>" +
            row(4, "A" to "#1.2345678E7", "B" to "#0.30000000000000004", "C" to 4, "E" to 5)
    val book = Xlsx.read(xlsx(listOf(Triple("表一", false, sheet), Triple("隐藏表", true, row(1, "A" to 0))), shared))
    assertEquals(listOf("表一", "隐藏表"), book.map { it.name })
    assertEquals(listOf(false, true), book.map { it.hidden })
    val rows = book[0].rows
    assertEquals(listOf("网点代码", "系统名称"), rows[0])
    assertEquals(listOf("123456789", "示例营业部 ", "", "A&B <店>"), rows[1])
    assertEquals(emptyList(), rows[2])
    assertEquals(listOf("12345678", "0.3", "", "", "备注\r第二行"), rows[3])
  }

  @Test
  fun rejectsNonXlsx() {
    assertFailsWith<IllegalArgumentException> { Xlsx.read("网点代码,系统名称\n".encodeToByteArray()) }
  }

  @Test
  fun columnsAndNumbers() {
    assertEquals(0, Xlsx.columnOf("A1"))
    assertEquals(26, Xlsx.columnOf("AA3"))
    assertEquals(16384 - 1, Xlsx.columnOf("XFD9"))
    assertNull(Xlsx.columnOf("12"))
    assertEquals("40985570", Xlsx.number("4.098557E7"))
    assertEquals("-3", Xlsx.number("-3"))
    assertEquals("2.5", Xlsx.number("2.5"))
  }

  // ---------- 导入 ----------

  private val fullHeader =
      listOf("网点代码", "系统名称", "类型", "归属营业店代码", "归属网点名称", "简称", "运营姓名", "工号", "店经理", "片区代码", "片区名称", "工号", "片长", "备注", "战区", "-", "归属")

  private fun sheet(name: String, hidden: Boolean, vararg rows: List<String>) = Xlsx.Sheet(name, hidden, rows.toList())

  private fun sample(): List<Xlsx.Sheet> =
      listOf(
          // 字段少、月份新的表放在工作簿最前面
          sheet(
              "示例区汇总9月",
              false,
              listOf("网点代码", "系统名称", "类型", "归属营业店代码", "归属网点名称", "简称"),
              listOf("999AB", "青松营业部", "营业点", "999A", "青松营业店", "青松"),
              listOf("999ZZ", "新开营业点", "营业点", "999A", "青松营业店", "-")),
          sheet("说明", false, listOf("这一页不是数据")),
          sheet(
              "示例汇总4月",
              true,
              listOf("标题行：示例汇总"),
              fullHeader,
              listOf("999AB", "青松营业部(旧)", "营业点", "999A", "青松营业店", "青松", "王小明", "10001", "李四", "999P1", "青松片区", "20001", "赵六", "", "示例战区", "x", "工业园")),
          sheet(
              "示例汇总5月",
              true,
              fullHeader,
              listOf("999AB", "青松营业部", "营业点", "999A", "青松营业店", "青松", "王小明", "10001", "李四", "999P1", "青松片区", "20001", "赵六", "", "示例战区", "x", "工业园"),
              listOf("999AB", "重复的行", "", "", "", "", "", "", "", "", "", "", "", "", "", "", ""),
              listOf("999A", "青松营业店", "营业站", "999A", "青松营业店", "青松店", "王小明", "10001", "李四", "999P1", "青松片区", "20001", "赵六", "店本部", "示例战区", "", "工业园"),
              listOf("999C", "白云服务点", "服务中心", "999A", "青松营业店", "白云", "陈一", "10002", "周五", "999P2", "白云片区", "20002", "吴七", "", "示例战区", "", ""),
              listOf("网点代码", "系统名称"),
              listOf("", "没有代码的行")),
      )

  @Test
  fun importOrdersSheetsAndRenamesIdColumns() {
    val r = OutletImport.parse(sample(), "网点汇总.xlsx", 1000L)
    assertEquals(listOf("示例 5月", "示例 4月", "示例区 9月"), r.sheets.map { it.label })
    assertEquals(listOf(0, 1, 2), r.sheets.map { it.id })
    assertEquals(listOf("说明"), r.skipped)
    assertEquals(listOf(3, 1, 2), r.sheets.map { it.rowCount })
    val fields = r.sheets[0].fields.split('\u001F')
    assertTrue("店经理工号" in fields && "片长工号" in fields, fields.toString())
    assertTrue("-" !in fields && "工号" !in fields)
    assertEquals(6, r.rows.size)
  }

  @Test
  fun headerNames() {
    assertEquals(listOf("运营姓名", "运营姓名工号", null, "备注"), OutletImport.headerFields(listOf("运营姓名", "工号", "-", " 备\n注 ")))
    assertEquals(listOf("简称", "简称(2)", null), OutletImport.headerFields(listOf("简称", "简称", "")))
    assertEquals("广佛 5月", OutletImport.label("广佛汇总5月"))
    assertEquals("粤西区 9月", OutletImport.label("粤西区汇总9月 "))
  }

  private fun book(): OutletBook {
    val r = OutletImport.parse(sample(), "网点汇总.xlsx", 1000L)
    return OutletBook.build(r.sheets, r.rows)
  }

  @Test
  fun bookMergesSheetsPerCode() {
    val b = book()
    assertEquals(listOf("999A", "999AB", "999C", "999ZZ"), b.outlets.map { it.code })
    val ab = b["999AB"]!!
    assertEquals(listOf(0, 1, 2), ab.sheets)
    assertEquals("青松营业部", ab.name)
    assertEquals("青松营业部(旧)", ab.bySheet[1]!![OutletFields.NAME])
    assertEquals("李四", ab.main["店经理"])
    assertEquals("10001", ab.main["店经理工号"])
    assertEquals("20001", ab.main["片长工号"])
    // 只在字段少的表里出现的网点：主记录就是那个表
    val zz = b["999ZZ"]!!
    assertEquals(listOf(2), zz.sheets)
    assertEquals("-", zz.main[OutletFields.ABBR])
    assertTrue(!zz.main[OutletFields.ABBR].filled())
    assertNull(b["000"])
  }

  @Test
  fun searchRanksCodeThenName() {
    val b = book()
    assertEquals("999A", b.search("999a").first().code)
    // 代码开头：短的在前
    assertEquals(listOf("999A", "999C", "999AB", "999ZZ"), b.search("999").map { it.code })
    // 名称、人名、工号、多个词
    assertEquals(listOf("999C"), b.search("白云").map { it.code })
    assertEquals(listOf("999C"), b.search("20002").map { it.code })
    assertEquals(listOf("999A", "999AB"), b.search("赵六 青松").map { it.code })
    assertEquals(emptyList(), b.search("  "))
    assertEquals(emptyList(), b.search("不存在"))
  }

  @Test
  fun groupsListsAndSiblings() {
    val b = book()
    assertEquals(listOf("青松片区" to 2, "白云片区" to 1), b.groupBy(OutletFields.ZNAME))
    assertEquals(listOf("营业点" to 2, "服务中心" to 1, "营业站" to 1), b.groupBy(OutletFields.TYPE))
    assertEquals(listOf("999A", "999AB"), b.listBy(OutletFields.ZNAME, "青松片区").map { it.code })
    assertEquals(listOf("999A", "999C"), b.siblings(b["999AB"]!!, 0).map { it.code })
    assertEquals(listOf("999AB"), b.siblings(b["999ZZ"]!!, 2).map { it.code })
  }

  @Test
  fun xlsxEndToEnd() {
    val shared = fullHeader.map { si(it) } + listOf(si("999AB"), si("青松营业部"))
    val header = fullHeader.indices.map { i -> letters(i) to (i as Any) }.toTypedArray()
    val data = row(1, *header) + row(2, "A" to fullHeader.size, "B" to fullHeader.size + 1, "H" to "#10001")
    val sheets = Xlsx.read(xlsx(listOf(Triple("示例汇总5月", false, data)), shared))
    val r = OutletImport.parse(sheets, "a.xlsx", 0L)
    val b = OutletBook.build(r.sheets, r.rows)
    assertEquals("青松营业部", b["999AB"]!!.name)
    assertEquals("10001", b["999AB"]!!.main["店经理工号"])
  }

  private fun letters(i: Int): String = if (i < 26) ('A' + i).toString() else letters(i / 26 - 1) + ('A' + i % 26)
}
