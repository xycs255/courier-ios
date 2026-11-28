package com.courier.helper.logic

import kotlin.math.abs
import kotlin.math.max

/**
 * 本地「常送地址库」的匹配：快递员的派送范围小，同一批小区、楼栋、写字楼反复出现。
 * 把识别出的地址和保存过的地址比，差的只是 OCR 常见的形近字（8/B、1/l、禺/禹…）就自动纠正，
 * 差得多一点就提示「是不是这个地址」。
 */
object AddressBook {
  /** 匹配结果 */
  enum class Kind {
    /** 地址库里就有，一字不差 */
    EXACT,
    /** 只差形近字 / 杂点：可以直接纠正 */
    FIX,
    /** 很像但有实际不同的字：提示快递员确认 */
    SIMILAR,
    /** 识别的地址是库里某条的开头（后半截漏了）：提示补全 */
    COMPLETE,
  }

  data class Entry(val address: String, val uses: Int = 1)

  data class Match(val address: String, val kind: Kind, val cost: Float, val hardEdits: Int)

  /** OCR 容易认混的字（双向），替换代价只算 1/4 */
  private val confusable: Set<Pair<Char, Char>> = run {
    val groups =
        listOf(
            // 比较前字母已转大写，所以小写 l、o 也按大写列
            "0ODQ〇", "1LI丨|", "2Z", "5S", "6G", "8B", "9G",
            "天夭", "禺禹", "区匹巨", "号弓", "栋拣楝", "幢憧撞", "元无", "楼搂", "室窒", "街衔", "道逍", "路略",
            "镇慎", "村材", "苑宛", "园圆", "广厂", "东车", "西酉", "层屋", "己已巳", "未末", "土士", "人入八",
            "日曰目", "千干于", "大太犬", "白自百", "木本", "王玉主", "田由甲申", "口囗", "猎精", "博搏", "城域",
            "坊访", "庄压", "厦夏", "湾弯", "铺浦", "滨宾", "岗冈", "沙砂", "洲州", "塘堂", "埔浦")
    buildSet {
      groups.forEach { g -> for (a in g) for (b in g) if (a != b) add(a to b) }
    }
  }

  /** OCR 带进来的杂点：多出来删掉只算半个错 */
  private const val NOISE = "-—_·・.。,，'\"^~△▲□■○●*`"

  /** 比较前统一写法：去空格、全角转半角、括号统一、字母大写 */
  fun normalize(s: String): String =
      buildString {
        for (ch in s) {
          val c =
              when {
                ch == '　' || ch.isWhitespace() -> continue
                ch in '！'..'～' -> (ch.code - 0xFEE0).toChar()
                else -> ch
              }
          append(
              when (c) {
                '（' -> '('
                '）' -> ')'
                else -> c.uppercaseChar()
              })
        }
      }

  private fun subCost(a: Char, b: Char): Float = if (a == b) 0f else if ((a to b) in confusable) 0.25f else 1f

  private fun delCost(c: Char): Float = if (c in NOISE) 0.5f else 1f

  /**
   * 加权编辑距离：把 [ocr] 改成 [known] 的代价，以及其中「实打实不同」的编辑数（形近字和杂点不算）。
   */
  fun distance(ocr: String, known: String): Pair<Float, Int> {
    val n = ocr.length
    val m = known.length
    val cost = Array(n + 1) { FloatArray(m + 1) }
    val hard = Array(n + 1) { IntArray(m + 1) }
    for (i in 1..n) {
      cost[i][0] = cost[i - 1][0] + delCost(ocr[i - 1])
      hard[i][0] = hard[i - 1][0] + if (ocr[i - 1] in NOISE) 0 else 1
    }
    for (j in 1..m) {
      cost[0][j] = j.toFloat()
      hard[0][j] = j
    }
    for (i in 1..n) {
      for (j in 1..m) {
        val s = subCost(ocr[i - 1], known[j - 1])
        var c = cost[i - 1][j - 1] + s
        var h = hard[i - 1][j - 1] + if (s >= 1f) 1 else 0
        val d = cost[i - 1][j] + delCost(ocr[i - 1])
        if (d < c) {
          c = d
          h = hard[i - 1][j] + if (ocr[i - 1] in NOISE) 0 else 1
        }
        val ins = cost[i][j - 1] + 1f
        if (ins < c) {
          c = ins
          h = hard[i][j - 1] + 1
        }
        cost[i][j] = c
        hard[i][j] = h
      }
    }
    return cost[n][m] to hard[n][m]
  }

  /**
   * 在地址库里找 [ocrAddress] 最像的一条。太短的地址（< 6 个字）不比。
   */
  fun match(ocrAddress: String, entries: List<Entry>): Match? {
    val q = normalize(ocrAddress)
    if (q.length < 6 || entries.isEmpty()) return null
    val known = entries.map { normalize(it.address) to it }
    known.firstOrNull { it.first == q }?.let { return Match(it.second.address, Kind.EXACT, 0f, 0) }

    data class Cand(val e: Entry, val cost: Float, val hard: Int)
    val cands =
        known.mapNotNull { (n, e) ->
          if (abs(n.length - q.length) > 6) return@mapNotNull null
          val (c, h) = distance(q, n)
          Cand(e, c, h)
        }
    val best = cands.minWithOrNull(compareBy<Cand>({ it.cost }, { -it.e.uses }))
    if (best != null) {
      val len = max(q.length, normalize(best.e.address).length)
      // 只差形近字 / 杂点，且没有第二条同样接近的：直接纠正
      val rivals = cands.count { it !== best && it.cost <= best.cost + 0.5f }
      if (best.hard == 0 && best.cost <= 1f && rivals == 0) return Match(best.e.address, Kind.FIX, best.cost, 0)
      // 很像：最多两处实际不同
      if (best.hard <= 2 && 1f - best.cost / len >= 0.85f) return Match(best.e.address, Kind.SIMILAR, best.cost, best.hard)
    }
    // 后半截漏了：识别结果是某条地址的开头
    if (q.length >= 10) {
      known
          .filter { (n, _) -> n.length > q.length && n.length - q.length <= 14 && n.startsWith(q) }
          .maxByOrNull { it.second.uses }
          ?.let { return Match(it.second.address, Kind.COMPLETE, (it.first.length - q.length).toFloat(), it.first.length - q.length) }
    }
    return null
  }
}
