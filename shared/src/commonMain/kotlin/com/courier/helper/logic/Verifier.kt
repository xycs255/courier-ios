package com.courier.helper.logic

/** 快递公司（按运单号前缀识别；纯数字单号各家规则重叠，不做猜测） */
enum class Carrier(val label: String, private val pattern: Regex?) {
  SF("顺丰", Regex("^SF\\d{12,13}$")),
  JD("京东", Regex("^JD[A-Z]?\\d{11,14}(-\\d{1,3}){0,2}$")),
  JT("极兔", Regex("^JT\\d{13}$")),
  YTO("圆通", Regex("^YT\\d{13}$")),
  DPK("德邦", Regex("^DPK\\d{12,13}$")),
  OTHER("其他", null);

  companion object {
    fun of(waybill: String): Carrier {
      val w = AddressParser.normalizeWaybill(waybill).uppercase()
      return entries.firstOrNull { it.pattern?.matches(w) == true } ?: OTHER
    }

    /** 常见运单号格式：字母前缀 + 10~16 位数字，或 10~16 位纯数字 */
    private val GENERIC = Regex("^([A-Z]{1,4})?\\d{10,16}(-\\d{1,3}){0,2}$")

    fun looksLikeWaybill(waybill: String) = GENERIC.matches(AddressParser.normalizeWaybill(waybill).uppercase())
  }
}

enum class Level {
  INFO,
  WARN,
  ERROR,
}

data class Issue(val level: Level, val text: String)

/** 二次核对所需的全部信息（由后台任务收集，核对本身是纯函数，便于测试） */
data class VerifyInput(
    val waybillNo: String,
    val name: String,
    val phone: String,
    val address: String,
    val point: GeoPoint?,
    val geoReliable: Boolean,
    /** 登记时的面单 OCR 原文；手动录入时为空 */
    val ocrLines: List<String>? = null,
    /** 定位点逆地理得到的城市、区县（高德） */
    val regeoCity: String? = null,
    val regeoDistrict: String? = null,
    /** 设置里的默认城市 */
    val cityHint: String = "",
    /** 同一天其他快件的位置 */
    val otherPoints: List<GeoPoint> = emptyList(),
    /** 同一天、同收件人同地址的其他快件运单号 */
    val sameRecipient: List<String> = emptyList(),
)

/**
 * 后台二次核对：根据面单信息检查登记结果，发现扫错面单、定位偏差、信息缺失等问题。
 * 结果只做提示，不会自动改数据。
 */
object Verifier {
  // 区县名本身不含「省市区县旗」，避免把「广州市越秀区」整体当成区县
  private const val DN = "(?:(?![省市区县旗])[\\u4e00-\\u9fa5])"
  private val DISTRICT_AFTER_CITY = Regex("(?:省|市|自治区|自治州|地区|盟)($DN{1,6}(?:区|县|旗))")
  private val DISTRICT_AT_START = Regex("^($DN{1,5}(?:区|县|旗))")
  private val DETAIL = Regex("(路|街|道|巷|弄|里|村|号|栋|幢|楼|单元|室|小区|花园|公寓|大厦|广场|中心|园|苑|府|庭|城|店|行|部|馆|院|校|厂|站)")
  private val MOBILE = Regex("^1[3-9]\\d{9}(-\\d{3,4})?$")
  private val LANDLINE = Regex("^0\\d{2,3}-?\\d{7,8}$")

  /** 从地址文字中取区县，如「广东省广州市越秀区东风西路」→「越秀区」 */
  fun districtOf(address: String): String? =
      DISTRICT_AFTER_CITY.find(address)?.groupValues?.get(1) ?: DISTRICT_AT_START.find(address)?.groupValues?.get(1)

  /** 运单号比较：忽略空格、大小写和京东包裹后缀（-1-1） */
  private fun baseWaybill(w: String) = AddressParser.normalizeWaybill(w).uppercase().replace(Regex("(-\\d{1,3}){1,2}$"), "")

  private fun sameName(a: String, b: String): Boolean {
    val x = a.removeSuffix("区").removeSuffix("县").removeSuffix("旗")
    val y = b.removeSuffix("区").removeSuffix("县").removeSuffix("旗")
    return x == y || x.contains(y) || y.contains(x)
  }

  fun verify(input: VerifyInput): List<Issue> {
    val issues = mutableListOf<Issue>()
    val waybill = input.waybillNo.trim()

    // 1. 运单号
    if (waybill.isEmpty()) {
      issues += Issue(Level.ERROR, "缺少运单号")
    } else if (Carrier.of(waybill) == Carrier.OTHER && !Carrier.looksLikeWaybill(waybill)) {
      issues += Issue(Level.WARN, "运单号格式不常见，请确认扫的是运单条码而不是其他条码")
    }

    // 2. 面单原文交叉核对：面单上印的运单号应与扫码结果一致
    val lines = input.ocrLines.orEmpty()
    if (lines.isNotEmpty() && waybill.isNotEmpty()) {
      val printed = AddressParser.findWaybill(lines)
      if (printed != null && baseWaybill(printed) != baseWaybill(waybill)) {
        issues += Issue(Level.ERROR, "面单上的运单号 $printed 与扫码结果 $waybill 不一致，可能拍错了面单")
      }
      val ocr = AddressParser.fromOcr(lines)
      if (ocr.address.isNotEmpty() && input.address.isNotEmpty()) {
        val d1 = districtOf(ocr.address)
        val d2 = districtOf(input.address)
        if (d1 != null && d2 != null && !sameName(d1, d2)) {
          issues += Issue(Level.WARN, "登记地址的区县（$d2）与面单上的（$d1）不同")
        }
      }
    }

    // 3. 地址完整度
    val address = input.address.trim()
    if (address.isEmpty()) {
      issues += Issue(Level.ERROR, "缺少地址")
    } else {
      val district = districtOf(address)
      if (district == null && !address.contains("市")) issues += Issue(Level.WARN, "地址缺少城市和区县")
      else if (district == null) issues += Issue(Level.INFO, "地址里没有区县，定位可能不准")
      val rest = district?.let { address.substringAfter(it) } ?: address
      if (!DETAIL.containsMatchIn(rest)) issues += Issue(Level.WARN, "地址缺少路名、门牌或楼栋等详细信息")
    }

    // 4. 定位
    val p = input.point
    if (p == null) {
      issues += Issue(Level.ERROR, "未定位，不会出现在地图和路线中")
    } else {
      if (!input.geoReliable) issues += Issue(Level.WARN, "定位精度只到道路或区域，建议地图选点校正")
      // 5. 定位点所在区县应与地址一致
      val addrDistrict = districtOf(address)
      val rd = input.regeoDistrict?.takeIf { it.isNotBlank() }
      if (rd != null && addrDistrict != null && !sameName(rd, addrDistrict)) {
        issues += Issue(Level.WARN, "定位点在$rd，与地址中的$addrDistrict 不一致")
      }
      // 6. 默认城市
      val hint = input.cityHint.trim().removeSuffix("市")
      val rc = input.regeoCity?.takeIf { it.isNotBlank() }
      if (hint.isNotEmpty() && rc != null && !rc.contains(hint) && !address.contains(hint)) {
        issues += Issue(Level.WARN, "定位在$rc，不在默认城市（$hint）")
      }
      // 7. 离群点：离当天其他快件特别远
      if (input.otherPoints.size >= 3) {
        val c = GeoPoint(input.otherPoints.map { it.lat }.sorted()[input.otherPoints.size / 2], input.otherPoints.map { it.lng }.sorted()[input.otherPoints.size / 2])
        val spread = input.otherPoints.map { RoutePlanner.haversine(it, c) }.sorted()[input.otherPoints.size / 2]
        val d = RoutePlanner.haversine(p, c)
        if (d > maxOf(15_000.0, spread * 6)) {
          issues += Issue(Level.WARN, "距离当天其他快件约 ${kotlin.math.round(d / 1000).toLong()} 公里，可能定位错误")
        }
      }
    }

    // 8. 电话
    val phone = input.phone.trim()
    when {
      phone.isEmpty() -> issues += Issue(Level.INFO, "没有收件人电话")
      phone.contains('*') -> issues += Issue(Level.INFO, "隐私号码，需通过快递公司 App 联系收件人")
      !MOBILE.matches(phone) && !LANDLINE.matches(phone) -> issues += Issue(Level.WARN, "电话号码格式不正确：$phone")
    }

    // 9. 同一收件人多件
    if (input.sameRecipient.isNotEmpty()) {
      issues +=
          Issue(Level.INFO, "同一收件人当天还有 ${input.sameRecipient.size} 件（${input.sameRecipient.take(3).joinToString("、")}），可一起派送")
    }
    return issues
  }

  fun encode(issues: List<Issue>): String = issues.joinToString("\n") { "${it.level.name}|${it.text}" }

  fun decode(s: String): List<Issue> =
      s.lines().filter { it.contains('|') }.mapNotNull { l ->
        val (lv, text) = l.split('|', limit = 2)
        runCatching { Issue(Level.valueOf(lv), text) }.getOrNull()
      }

  /** 汇总状态：没有问题或只有提示 → 通过 */
  fun status(issues: List<Issue>): Int =
      when {
        issues.any { it.level == Level.ERROR } -> com.courier.helper.data.CheckStatus.ERROR
        issues.any { it.level == Level.WARN } -> com.courier.helper.data.CheckStatus.WARN
        else -> com.courier.helper.data.CheckStatus.OK
      }
}
