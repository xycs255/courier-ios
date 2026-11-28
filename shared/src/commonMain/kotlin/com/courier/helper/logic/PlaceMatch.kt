package com.courier.helper.logic

/**
 * 地址里的楼宇 / 小区名和高德地点名对不对得上。
 *
 * 高德「地理编码」会把地址模糊匹配到最像的一个地点，不核对名字：
 * 「汇德国际大厦」可能被定位到同样带「国际大厦」的「广州国际大厦」，还标成「兴趣点」级别。
 * 所以地址里有楼宇名时，再按名字搜一次地点，名字的「特征部分」（去掉 国际 / 大厦 / 中心 这类通用词）对得上才用。
 */
object PlaceMatch {
  /** 一个候选地点 */
  data class Place(val name: String, val point: GeoPoint, val district: String = "", val address: String = "")

  /** 楼宇 / 小区名常见的结尾 */
  private val LANDMARK_END =
      Regex(
          "(大厦|大楼|写字楼|中心|广场|国际|花园|小区|公寓|苑|府|庭|城|园|村|社区|大院|新村|医院|学校|大学|学院|中学|小学|幼儿园|酒店|宾馆|商场|市场|商城|公司|银行|大酒店|塔|座)")

  /** 名字里不带特征的通用词：比较时去掉 */
  private val GENERIC =
      listOf("写字楼", "大酒店", "大厦", "大楼", "中心", "广场", "国际", "商务", "花园", "小区", "公寓", "酒店", "商城", "大院", "新村", "社区", "大道", "有限公司", "公司")

  /** 地名前缀（省市区）：比较时也去掉 */
  private val PLACE_PREFIX = Regex("^(.{2,3}省|.{2,3}自治区)?(.{2,4}市)?(.{1,4}(区|县|镇))?")

  /** 门牌之后的楼层、房号、栋座等：截掉 */
  private val UNIT_TAIL = Regex("([A-Za-z0-9一二三四五六七八九十]+(栋|幢|座|号楼|楼|层|室|单元|房|期|区)|[-－#(（]|\\d{2,}).*$")

  /** 路名 + 门牌（从这之后才是楼宇名） */
  private val ROAD_NUMBER = Regex(".*(路|街|大道|大街|道|巷|里|村)[东南西北中一二三四五六七八九十]{0,2}(路|段)?[0-9一二三四五六七八九十零〇\\-－]+号(之[0-9一二三四五六七八九十]+)?")

  private val ROAD_ONLY = Regex(".*?(路|街|大道|大街|巷)")

  /**
   * 地址里的「省市区 + 道路 + 门牌号」部分（去掉楼栋、楼层、房号）；没有门牌号时返回 null。
   * 「广东省广州市天河区黄埔大道西100号汇德国际大厦12楼」→「广东省广州市天河区黄埔大道西100号」
   */
  fun roadNumberOf(address: String): String? {
    val a = address.replace(Regex("\\s"), "").replace(Regex("[（(][^）)]*[）)]"), "")
    return ROAD_NUMBER.find(a)?.value
  }

  /** 从地址里取楼宇 / 小区名；取不到（只有路名门牌）时返回 null */
  fun landmarkOf(address: String): String? {
    val a = address.replace(Regex("\\s"), "").replace(Regex("[（(][^）)]*[）)]"), "")
    val afterNumber = ROAD_NUMBER.find(a)?.let { a.substring(it.range.last + 1) }
    val tail =
        afterNumber
            ?: ROAD_ONLY.find(a)?.let { m -> a.substring(m.range.last + 1).takeIf { it.isNotBlank() } }
            ?: a.replace(PLACE_PREFIX, "")
    val name = tail.replace(UNIT_TAIL, "").trim('-', '－', ',', '，', ' ')
    val hanCount = name.count { it in '一'..'龥' }
    if (hanCount < 3) return null
    if (!LANDMARK_END.containsMatchIn(name)) return null
    return name
  }

  /** 去掉通用词，只留名字的特征部分：「汇德国际大厦」→「汇德」 */
  fun core(name: String): String {
    var s = name.replace(PLACE_PREFIX, "")
    GENERIC.forEach { s = s.replace(it, "") }
    return s.replace(Regex("[A-Za-z]?座$|[东南西北]?塔$|期$"), "").trim()
  }

  private fun bigrams(s: String): Set<String> = (0 until s.length - 1).map { s.substring(it, it + 2) }.toSet()

  /** 两个名字的相似度（二字组 Dice 系数，0~1） */
  fun similarity(a: String, b: String): Double {
    val x = bigrams(a)
    val y = bigrams(b)
    if (x.isEmpty() || y.isEmpty()) return if (a == b) 1.0 else 0.0
    return 2.0 * x.intersect(y).size / (x.size + y.size)
  }

  /** 地点名 [candidate] 是不是地址里的 [landmark] */
  fun matches(landmark: String, candidate: String): Boolean {
    val c = candidate.replace(Regex("[（(][^）)]*[）)]"), "")
    if (c.contains(landmark)) return true
    val k = core(landmark)
    // 只剩通用词（如「国际大厦」）：要求整体很像
    if (k.length < 2) return similarity(landmark, c) >= 0.8
    return c.contains(k) && similarity(landmark, c) >= 0.4
  }

  /**
   * 从搜到的地点里挑名字对得上的：同区优先，再取离地理编码结果最近的；都对不上返回 null。
   */
  fun pick(landmark: String, district: String?, places: List<Place>, near: GeoPoint?): Place? {
    val ok = places.filter { matches(landmark, it.name) }
    if (ok.isEmpty()) return null
    return ok.sortedWith(
            compareBy<Place> { if (district != null && it.district.isNotBlank() && !it.district.contains(district.removeSuffix("区"))) 1 else 0 }
                .thenBy { if (it.name.contains(landmark)) 0 else 1 }
                .thenBy { p -> near?.let { RoutePlanner.haversine(it, p.point) } ?: 0.0 })
        .first()
  }
}
