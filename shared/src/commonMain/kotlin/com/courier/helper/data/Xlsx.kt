package com.courier.helper.data

/**
 * 最简单的 Excel（.xlsx）读取（安卓、iOS 共用）：只读每个工作表里单元格的文字，
 * 支持共享字符串、内联文字、数字和公式的缓存结果；不管样式、合并单元格和公式本身。
 * 老的 .xls（二进制格式）不支持。
 */
object Xlsx {
  /** 一个工作表：[rows] 按行排列，每行从 A 列开始，空单元格是 ""，行尾的空单元格去掉 */
  class Sheet(val name: String, val hidden: Boolean, val rows: List<List<String>>)

  fun read(bytes: ByteArray): List<Sheet> {
    require(Zip.isZip(bytes)) { "不是 xlsx 文件（老的 .xls 请先在 Excel / WPS 里另存为 .xlsx）" }
    val meta = Zip.read(bytes) { it == WORKBOOK || it == RELS || it == SHARED }.associate { it.name to it.data.decodeToString() }
    val workbook = meta[WORKBOOK] ?: throw IllegalArgumentException("不是 xlsx 文件（缺少 workbook.xml）")
    val targets = HashMap<String, String>()
    meta[RELS]?.let { rels ->
      forEachTag(rels, "Relationship") { tag ->
        val id = attr(tag, "Id") ?: return@forEachTag
        val target = attr(tag, "Target") ?: return@forEachTag
        targets[id] = if (target.startsWith("/")) target.removePrefix("/") else "xl/$target"
      }
    }
    val shared = meta[SHARED]?.let { sharedStrings(it) } ?: emptyList()
    val out = mutableListOf<Sheet>()
    forEachTag(workbook, "sheet") { tag ->
      val name = attr(tag, "name") ?: return@forEachTag
      // r:id 的前缀不一定是 r
      val rid = attrEndingWith(tag, ":id") ?: return@forEachTag
      val path = targets[rid] ?: return@forEachTag
      val xml = Zip.read(bytes) { it == path }.firstOrNull()?.data?.decodeToString() ?: return@forEachTag
      out += Sheet(unescape(name), attr(tag, "state").let { it == "hidden" || it == "veryHidden" }, sheetRows(xml, shared))
    }
    return out
  }

  private const val WORKBOOK = "xl/workbook.xml"
  private const val RELS = "xl/_rels/workbook.xml.rels"
  private const val SHARED = "xl/sharedStrings.xml"

  /** 共享字符串表：每个 <si> 一条，富文本把各段 <t> 连起来，注音（<rPh>）不要 */
  internal fun sharedStrings(xml: String): List<String> {
    val out = ArrayList<String>()
    var p = 0
    while (true) {
      val start = xml.indexOf("<si", p)
      if (start < 0) break
      val open = xml.indexOf('>', start)
      if (open < 0) break
      if (xml[open - 1] == '/') {
        out += ""
        p = open + 1
        continue
      }
      val end = xml.indexOf("</si>", open)
      if (end < 0) break
      out += texts(xml, open + 1, end)
      p = end + 5
    }
    return out
  }

  /** [from, to) 之间所有 <t> 的文字连起来（跳过 <rPh> 注音） */
  private fun texts(xml: String, from: Int, to: Int): String {
    val sb = StringBuilder()
    var p = from
    while (p < to) {
      val t = xml.indexOf("<t", p)
      if (t < 0 || t >= to) break
      val ph = xml.indexOf("<rPh", p)
      if (ph in 0 until t) {
        p = xml.indexOf("</rPh>", ph).let { if (it < 0) to else it + 6 }
        continue
      }
      // <t> 或 <t xml:space="preserve">，不是 <tabColor> 之类
      val c = xml.getOrNull(t + 2)
      if (c != '>' && c != ' ' && c != '/') {
        p = t + 2
        continue
      }
      val open = xml.indexOf('>', t)
      if (xml[open - 1] == '/') {
        p = open + 1
        continue
      }
      val close = xml.indexOf("</t>", open)
      if (close < 0) break
      sb.append(unescape(xml.substring(open + 1, close)))
      p = close + 4
    }
    return sb.toString()
  }

  /** 工作表里的所有行 */
  internal fun sheetRows(xml: String, shared: List<String>): List<List<String>> {
    val rows = ArrayList<List<String>>()
    val data = xml.indexOf("<sheetData")
    if (data < 0) return rows
    val dataEnd = xml.indexOf("</sheetData>", data).let { if (it < 0) xml.length else it }
    var p = data
    val cells = HashMap<Int, String>()
    while (true) {
      val r = xml.indexOf("<row", p)
      if (r < 0 || r >= dataEnd) break
      val rOpen = xml.indexOf('>', r)
      if (xml[r + 4] != ' ' && xml[r + 4] != '>' && xml[r + 4] != '/') {
        p = r + 4
        continue
      }
      if (xml[rOpen - 1] == '/') {
        rows += emptyList<String>()
        p = rOpen + 1
        continue
      }
      val rEnd = xml.indexOf("</row>", rOpen).let { if (it < 0) xml.length else it }
      cells.clear()
      var col = 0
      var max = -1
      var q = rOpen + 1
      while (true) {
        val c = xml.indexOf("<c", q)
        if (c < 0 || c >= rEnd) break
        val ch = xml[c + 2]
        if (ch != ' ' && ch != '>' && ch != '/') {
          q = c + 2
          continue
        }
        val cOpen = xml.indexOf('>', c)
        val tag = xml.substring(c, cOpen)
        attr(tag, "r")?.let { ref -> columnOf(ref)?.let { col = it } }
        if (xml[cOpen - 1] == '/') {
          // 只有样式、没有值的空单元格
          col++
          q = cOpen + 1
          continue
        }
        val cEnd = xml.indexOf("</c>", cOpen).let { if (it < 0) rEnd else it }
        val v = cellValue(xml, cOpen + 1, cEnd, attr(tag, "t"), shared)
        if (v.isNotEmpty()) {
          cells[col] = v
          if (col > max) max = col
        }
        col++
        q = cEnd + 4
      }
      rows += if (max < 0) emptyList() else List(max + 1) { cells[it] ?: "" }
      p = rEnd + 6
    }
    return rows
  }

  private fun cellValue(xml: String, from: Int, to: Int, type: String?, shared: List<String>): String {
    if (type == "inlineStr") return texts(xml, from, to)
    val v = xml.indexOf("<v", from)
    if (v < 0 || v >= to) return ""
    val open = xml.indexOf('>', v)
    if (xml[open - 1] == '/') return ""
    val close = xml.indexOf("</v>", open)
    if (close < 0 || close > to) return ""
    val raw = unescape(xml.substring(open + 1, close))
    return when (type) {
      "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
      "str", "e" -> if (type == "e") "" else raw
      "b" -> if (raw == "1") "TRUE" else "FALSE"
      else -> number(raw)
    }
  }

  /** 数字按 Excel 显示的样子：整数不带 .0、不用科学计数法（工号、代码常被存成数字） */
  internal fun number(raw: String): String {
    val s = raw.trim()
    if (s.isEmpty() || (s.all { it.isDigit() || it == '-' } && !s.contains('E'))) return s
    val d = s.toDoubleOrNull() ?: return s
    if (d == kotlin.math.floor(d) && kotlin.math.abs(d) < 1e15) return d.toLong().toString()
    // 浮点误差（0.30000000000000004）：最多保留 10 位小数
    val r = kotlin.math.round(d * 1e10) / 1e10
    return r.toString()
  }

  /** "AB12" → 27（从 0 开始的列号） */
  internal fun columnOf(ref: String): Int? {
    var n = 0
    var any = false
    for (ch in ref) {
      if (ch in 'A'..'Z') {
        n = n * 26 + (ch - 'A' + 1)
        any = true
      } else if (ch in 'a'..'z') {
        n = n * 26 + (ch - 'a' + 1)
        any = true
      } else break
    }
    return if (any) n - 1 else null
  }

  /** 对每个 <name ...> 标签调用 [block]（标签文字，不含 >） */
  private fun forEachTag(xml: String, name: String, block: (String) -> Unit) {
    var p = 0
    val open = "<$name"
    while (true) {
      val s = xml.indexOf(open, p)
      if (s < 0) break
      val next = xml.getOrNull(s + open.length)
      val e = xml.indexOf('>', s)
      if (e < 0) break
      if (next == ' ' || next == '/' || next == '>') block(xml.substring(s, e))
      p = e + 1
    }
  }

  private fun attr(tag: String, name: String): String? {
    var p = 0
    while (true) {
      val i = tag.indexOf("$name=", p)
      if (i < 0) return null
      p = i + name.length + 1
      if (i == 0 || !tag[i - 1].isWhitespace()) continue
      val quote = tag.getOrNull(p) ?: return null
      if (quote != '"' && quote != '\'') continue
      val end = tag.indexOf(quote, p + 1)
      if (end < 0) return null
      return unescape(tag.substring(p + 1, end))
    }
  }

  private fun attrEndingWith(tag: String, suffix: String): String? {
    val i = tag.indexOf("$suffix=")
    if (i < 0) return null
    var s = i
    while (s > 0 && !tag[s - 1].isWhitespace()) s--
    return attr(tag, tag.substring(s, i + suffix.length))
  }

  /** XML 转义：&amp; &lt; &gt; &quot; &apos; &#123; &#x1F; */
  internal fun unescape(s: String): String {
    if (s.indexOf('&') < 0 && s.indexOf("_x") < 0) return s
    val sb = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
      val ch = s[i]
      if (ch == '&') {
        val semi = s.indexOf(';', i)
        if (semi > i) {
          val ent = s.substring(i + 1, semi)
          val rep =
              when {
                ent == "amp" -> "&"
                ent == "lt" -> "<"
                ent == "gt" -> ">"
                ent == "quot" -> "\""
                ent == "apos" -> "'"
                ent.startsWith("#x") || ent.startsWith("#X") -> ent.substring(2).toIntOrNull(16)?.let { codePoint(it) }
                ent.startsWith("#") -> ent.substring(1).toIntOrNull()?.let { codePoint(it) }
                else -> null
              }
          if (rep != null) {
            sb.append(rep)
            i = semi + 1
            continue
          }
        }
      } else if (ch == '_' && i + 6 < s.length && s[i + 1] == 'x' && s[i + 6] == '_') {
        // Excel 自己的转义：_x000D_ 是回车
        val code = s.substring(i + 2, i + 6).toIntOrNull(16)
        if (code != null) {
          sb.append(codePoint(code))
          i += 7
          continue
        }
      }
      sb.append(ch)
      i++
    }
    return sb.toString()
  }

  private fun codePoint(cp: Int): String =
      if (cp < 0x10000) cp.toChar().toString()
      else {
        val v = cp - 0x10000
        charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
      }
}
