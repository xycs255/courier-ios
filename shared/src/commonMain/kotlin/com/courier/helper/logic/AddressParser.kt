package com.courier.helper.logic

data class Contact(val name: String = "", val phone: String = "", val address: String = "", val remark: String = "")

/**
 * 收件信息解析：从粘贴文本或面单 OCR 结果中提取 姓名 / 电话 / 地址 / 客户留言。
 * 启发式实现，结果需要快递员确认后再保存。
 *
 * 面单通用规则（顺丰、京东、通达系）：
 *  - 有「收」标记时从该行开始解析，否则从头开始；收件人总在寄件人之前
 *  - 电话取第一个号码（含顺丰 1*0125、京东 姓^_^156^_^3770 等隐私格式）
 *  - 地址取第一个以省/市开头的行，后续折行接上，遇到寄件人、电话、另一个完整地址或杂项行停止
 *  - 分拣中心、营业部、时间、计费、客服等面单杂项行一律忽略
 */
object AddressParser {
  // 号码两侧不能紧挨数字或字母，避免从运单号（如 JD0162495536702）里截出"电话"
  private const val NB = "(?<![0-9A-Za-z*])"
  private const val NA = "(?![0-9])"

  /**
   * 手机号（含打码 138****5678）+ 可选分机（-1234 / 转1234）。
   * 前面可以紧挨打码姓名的 *（「李*15010015838」：OCR 常把姓名和电话之间的空格丢掉），
   * 但不能紧挨「数字*」（那是打码号码的一部分）。
   */
  private val MOBILE = Regex("""(?<![0-9A-Za-z])(?<!\d\*)(1[3-9]\d[\d*]{4}\d{4})$NA(?:\s*(?:-|转|,|，)\s*(\d{3,4})$NA)?""")

  /** 顺丰隐私面单：1*0125（首位 + 后四位） */
  /** 顺丰打码电话：手机「1*1234」，座机打码成「0*1234」 */
  private val SF_MASKED = Regex("""${NB}([01])([*xX×+]{1,8})(\d{4})$NA""")

  private val LANDLINE = Regex("""$NB(0\d{2,3}-\d{7,8}|0\d{2,3}\d{7,8})$NA""")

  /** 京东隐私面单：姓^_^156^_^3770（OCR 可能把 ^_^ 识别成 ^-^、∧_∧、^ ^ 等） */
  private const val SEP = """\s*[\^∧][\^∧_\-\s]{0,4}"""
  private val JD_MASKED = Regex("""([一-龥*]{1,4})?$SEP(1\d{2})$SEP(\d{4})$NA""")

  private val ADDR_KEYWORDS =
      Regex("(省|市|区|县|镇|乡|街道|路|街|道|巷|弄|里|村|号|栋|幢|楼|单元|室|小区|花园|公寓|大厦|广场|中心|园区|苑|府|庭|湾|城|店|行|部)")

  private const val PROVINCE =
      "北京|天津|上海|重庆|河北|山西|辽宁|吉林|黑龙江|江苏|浙江|安徽|福建|江西|山东|河南|湖北|湖南|广东|海南|四川|贵州|云南|陕西|甘肃|青海|台湾|内蒙古|广西|西藏|宁夏|新疆|香港|澳门"

  /** 地址行开头：省份名，或「XX市」 */
  private val ADDR_START = Regex("^($PROVINCE)|^[\\u4e00-\\u9fa5]{2,4}市")

  /**
   * 一个完整的新地址（以省份或「XX市」开头，后面跟着区/县/镇/旗），用于判断折行是否已经跑到另一个地址。
   * 「小区、园区、社区」等不算行政区，避免把「新城市花园小区」当成新地址。
   */
  private val FULL_ADDR = Regex("(省|市).{0,8}?(?<![小园社校厂景街片宅活营商])(区|县|镇|旗)")

  /** 公司名后面跟着完整地址（「互云影像中心广东省广州市越秀区…」）：寄件人那一行 */
  private val EMBEDDED_FULL_ADDR = Regex("^.{2,16}?($PROVINCE)省?[\\u4e00-\\u9fa5]{2,4}市[\\u4e00-\\u9fa5]{1,6}(区|县)")

  private fun isNewAddress(l: String) = (ADDR_START.containsMatchIn(l) && FULL_ADDR.containsMatchIn(l)) || EMBEDDED_FULL_ADDR.containsMatchIn(l)

  /** 像打码电话的一行（「1*0574」被认成「2*0574」也算）：前面的单独姓名是寄件人 */
  private val PHONE_LIKE = Regex("""^[0-9lI|][*xX×+]{1,8}\d{4}$""")

  private fun phoneLike(l: String?) = l != null && (findPhone(l) != null || PHONE_LIKE.matches(l.replace(" ", "")))

  /** 寄件人的公司名（寄件人姓名下一行常是公司） */
  private val COMPANY = Regex("有限公司|有限责任|股份|集团|公司$")

  /** 地址旁二维码被认成的碎字（口、回、O、□…）：跳过，不当作地址结束 */
  private val QR_NOISE = Regex("^[口回O0o□■囗田目○◎]{1,3}$")

  /** 地址折行里单独的楼栋 / 房号：10栋501室、B座1203、2栋、3号楼2单元（只含字母数字和楼栋房号用字，且有数字和楼栋字） */
  private val UNIT_LINE = Regex("^(?=.*\\d)(?=.*[栋幢座号楼单元层室房铺])[0-9A-Za-z#\\-－栋幢座号楼单元层室房铺]+$")

  private fun isUnitLine(l: String) = UNIT_LINE.matches(l.replace(" ", ""))

  /** 面单杂项：中转/路由、时间、支付计费、客服、网址、提示语等 */
  private val NOISE =
      Regex(
          "今日水印|真实可验|签字|完好|防伪[A-Z0-9]|^[\\u4e00-\\u9fa5]{2,4}市[\\u4e00-\\u9fa5]{2,4}区·|顺丰标快|顺丰特快|标快|特快|半日达|即日达|次日达|次晨|隔日达|陆运件|电商快递|分拣中心|接货仓|营业部|分拨|转运|集散|中转|配送站|客服|热线|签收|验视|运单|订单|工号|打印|www|http|\\.com|送达|支付|计费|体积|重量|件数|寄付|到付|月结|现结|保价|代收|赔付|温馨提示|二维码|始发|目的地|商家|\\d{1,2}月\\d{1,2}日|\\d{1,2}:\\d{2}|\\d+(\\.\\d+)?\\s*KG",
          RegexOption.IGNORE_CASE)

  /** 地址里的客户留言起始词，拆到备注 */
  private val REMARK_START = Regex("(到了|到达后|打电话|电话联系|电联|放门卫|放门口|放快递柜|放驿站|放菜鸟|送货前|请放|请送|不在家)")

  // 长标签在前，避免"手机"先于"手机号码"被匹配
  private val LABEL =
      Regex("^(收件地址|收货地址|详细地址|联系电话|手机号码|手机号|收件人|收货人|联系人|收件|收货|姓名|电话|手机|地址|收)\\s*[:：]?\\s*")

  private val NAME = Regex("^[\\u4e00-\\u9fa5]{1,4}(?:\\*{1,3}[\\u4e00-\\u9fa5]{0,2})?$|^[\\u4e00-\\u9fa5]\\*{1,3}$")

  private val RECV_MARK = Regex("^[(（]?(收件人?|收货人?|收)[)）]?\\s*[:：]?")
  private val SEND_MARK = Regex("^[(（]?(寄件人?|发件人?|寄)[)）]?\\s*[:：]?")

  /**
   * 运单号：1~4 位字母前缀 + 10~16 位数字（数字间允许空格，如顺丰面单印的 SF 020 579 164 5307），
   * 可带京东包裹后缀 -1-1-；或 12~16 位纯数字（避开 11 位手机号）
   */
  private val WAYBILL =
      Regex("(?<![0-9A-Za-z])(?:[A-Z]{1,4}\\s?\\d(?:\\s?\\d){9,15}(?:-\\d{1,3}){0,2}-?|\\d{12,16})(?![0-9])")

  /** 顺丰「姓*名/1*1234」：OCR 常把「/」认成 1、l、|、丨，或在「/」前多认出一个字（「周*宁干/1*2580」） */
  private val SF_SLASH = Regex("""([\u4e00-\u9fa5])\*([\u4e00-\u9fa5]?)[\u4e00-\u9fa5]?[1lI|丨/]+([01][*xX×+]{1,8}\d{4})(?!\d)""")

  private fun clean(s: String) =
      s.replace('　', ' ')
          .replace('\t', ' ')
          .replace('＊', '*')
          .replace('／', '/')
          .replace(Regex("\\s+"), " ")
          .trim()
          .replace(SF_SLASH) { m -> "${m.groupValues[1]}*${m.groupValues[2]}/${m.groupValues[3]}" }

  /** 扫码结果规范化：去掉空格和京东条码末尾多余的 "-" */
  fun normalizeWaybill(code: String): String = code.replace(" ", "").trim().trimEnd('-')

  fun findWaybill(text: String): String? = WAYBILL.find(text)?.value?.let(::normalizeWaybill)

  /** 在 OCR 行中逐行找运单号（不拼接，避免带空格的运单号吃进下一行的数字） */
  fun findWaybill(lines: List<String>): String? = readWaybill(lines)?.code

  /** 从文字认出的运单号；[sure] 为 false 时请快递员核对 */
  data class WaybillRead(val code: String, val sure: Boolean)

  /**
   * 先找写着「运单号」的那行（照片里信封上别的编号也可能长得像运单号）。
   *
   * 这行没认出来时才用别处的号码。顺丰面单两侧竖着重复印的运单号用的是带斜杠的 0（Ø），
   * OCR 经常把它认成 8 或 2，所以这种号码只当「没把握」：几处副本一字不差才算有把握。
   */
  fun readWaybill(lines: List<String>): WaybillRead? {
    lines.filter { it.contains("运单") }.firstNotNullOfOrNull { findWaybill(clean(it)) }?.let { return WaybillRead(it, true) }
    val all = lines.flatMap { l -> WAYBILL.findAll(clean(l)).map { normalizeWaybill(it.value) }.toList() }
    if (all.isEmpty()) return null
    // 出现次数最多的那个；一样多时取先出现的
    val counts = all.groupingBy { it }.eachCount()
    val best = all.maxBy { counts[it]!! }
    // 有其他「差一两位」的号码 = 几处副本互相矛盾
    val conflicting = all.any { it != best && it.length == best.length && it.indices.count { i -> it[i] != best[i] } <= 3 }
    return WaybillRead(best, counts[best]!! >= 2 && !conflicting)
  }

  /**
   * 从扫到的码中取运单号：条形码直接用；二维码内容（顺丰、京东面单上的二维码通常是网址或加密数据）
   * 只有能从中找到运单号时才采用，否则忽略。
   */
  fun waybillFromCode(raw: String, isQr: Boolean): String? {
    val v = raw.trim()
    if (v.isEmpty()) return null
    if (!isQr) return normalizeWaybill(v)
    return findWaybill(v.uppercase())
  }

  private fun stripWaybills(s: String) = WAYBILL.replace(s, " ").trim()

  private data class PhoneHit(val phone: String, val name: String, val range: IntRange)

  private fun findPhone(text: String): PhoneHit? {
    JD_MASKED.find(text)?.let { m ->
      return PhoneHit("${m.groupValues[2]}****${m.groupValues[3]}", m.groupValues[1], m.range)
    }
    MOBILE.find(text)?.let { m ->
      val ext = m.groupValues[2]
      return PhoneHit(m.groupValues[1] + if (ext.isNotEmpty()) "-$ext" else "", "", m.range)
    }
    // OCR 可能把 * 识别成 x、×、+，统一成 *
    SF_MASKED.find(text)?.let { m -> return PhoneHit(m.groupValues[1] + "*".repeat(m.groupValues[2].length) + m.groupValues[3], "", m.range) }
    LANDLINE.find(text)?.let { m -> return PhoneHit(m.groupValues[1], "", m.range) }
    return null
  }

  /** 把地址末尾的客户留言拆出来 */
  private fun splitRemark(addr: String): Pair<String, String> {
    val m = REMARK_START.find(addr) ?: return addr to ""
    if (m.range.first < 6) return addr to ""
    return addr.substring(0, m.range.first).trimEnd(' ', ',', '，', '。') to
        addr.substring(m.range.first).trim(' ', ',', '，', '。')
  }

  private fun isNameOnly(s: String) = NAME.matches(s.replace(" ", "")) && !ADDR_KEYWORDS.containsMatchIn(s)

  private fun hanCount(s: String) = s.count { it in '一'..'龥' }

  /** 解析一段「姓名 电话 地址」文本（粘贴或单行） */
  fun parse(text: String): Contact {
    var rest = clean(text)
    if (rest.isBlank()) return Contact()
    var phone = ""
    var name = ""
    findPhone(rest)?.let { h ->
      phone = h.phone
      name = h.name
      rest = (rest.substring(0, h.range.first) + " " + rest.substring(h.range.last + 1)).trim()
    }
    val addr = StringBuilder()
    stripWaybills(rest)
        .split(Regex("[\\s,，;；|/]+"))
        .map { it.replace(LABEL, "").trim() }
        .filter { it.isNotEmpty() }
        .forEach { t ->
          if (name.isEmpty() && NAME.matches(t) && !ADDR_KEYWORDS.containsMatchIn(t)) name = t else addr.append(t)
        }
    val (address, remark) = splitRemark(addr.toString())
    return Contact(name, phone, collapseRepeats(address), remark)
  }

  private val REPEAT = Regex("([\\u4e00-\\u9fa5]{2,10}?(街道|镇|乡|社区|小区))\\1")

  /** 面单上有时把街道、社区印两遍（「梅花村街道梅花村街道」），合并成一个 */
  fun collapseRepeats(address: String): String = address.replace(REPEAT, "$1")

  /**
   * 从面单 OCR 文本行中提取收件人。
   * @param lines 按阅读顺序排列的文本行
   */
  fun fromOcr(lines: List<String>): Contact {
    val all = lines.map(::clean).filter { it.isNotEmpty() }
    // 有「收」标记就从这里开始（寄件人在上方的面单也能排除寄件人）
    val start = all.indexOfFirst { RECV_MARK.containsMatchIn(it) }.coerceAtLeast(0)
    // 去掉收标记、运单号和杂项行
    val ls =
        all.drop(start)
            .mapIndexed { i, l -> if (i == 0) l.replace(RECV_MARK, "").trim() else l }
            .map(::stripWaybills)
            .filter { it.isNotEmpty() && !NOISE.containsMatchIn(it) && !QR_NOISE.matches(it.replace(" ", "")) }

    // 寄件人从这里开始，之后的内容都不属于收件人
    val sendIdx = ls.indexOfFirst { SEND_MARK.containsMatchIn(it) }
    val recv = if (sendIdx >= 0) ls.subList(0, sendIdx) else ls

    // 电话：收件区第一个号码
    val phoneIdx = recv.indexOfFirst { findPhone(it) != null }
    val hit = if (phoneIdx >= 0) findPhone(recv[phoneIdx]) else null

    // 每行去掉姓名电话后剩下的地址部分
    fun addrPart(i: Int): String = if (findPhone(recv[i]) != null) parse(recv[i]).address else recv[i]

    var addrIdx = recv.indices.indexOfFirst { ADDR_START.containsMatchIn(addrPart(it)) }
    if (addrIdx < 0) {
      // 没有省市开头：取地址关键词最多的行
      addrIdx =
          recv.indices
              .maxByOrNull { i -> ADDR_KEYWORDS.findAll(addrPart(i)).count() * 10 + addrPart(i).length }
              ?.takeIf { ADDR_KEYWORDS.findAll(addrPart(it)).count() >= 2 } ?: -1
    }
    var address = ""
    if (addrIdx >= 0) {
      val sb = StringBuilder(addrPart(addrIdx))
      var j = addrIdx + 1
      var added = 0
      while (j < recv.size && j <= addrIdx + 8 && added < 3) {
        val l = recv[j]
        val next = recv.getOrNull(j + 1)
        when {
          // 下一个人的电话（寄件人）、另一个完整地址：地址结束
          phoneLike(l) || isNewAddress(l) -> break
          // 楼栋房号（10栋501室、B座1203）：接上
          isUnitLine(l) -> sb.append(l).also { added++ }
          // 单独一行像姓名的：后面紧跟电话或新地址，是寄件人姓名；否则是小区名（如「碧桂园」）或折到下一行的字（「院」），接上
          isNameOnly(l) ->
              if (phoneLike(next) || (next != null && (isNewAddress(next) || COMPANY.containsMatchIn(next)))) break else sb.append(l).also { added++ }
          // 两个以上汉字的折行（含以数字开头的「3号楼2单元」）：接上
          hanCount(l) >= 2 -> sb.append(l).also { added++ }
          // 不含汉字的杂项（NA、路由码、信封上的英文）跳过，不中断
          hanCount(l) == 0 -> {}
          else -> break
        }
        j++
      }
      address = sb.toString().replace(" ", "")
    }
    val (addr, remark) = splitRemark(restorePrefix(address))

    // 姓名：京东格式自带；否则从电话所在行解析；再否则取紧挨地址前的单独姓名行
    var name = hit?.name.orEmpty()
    if (name.isEmpty() && phoneIdx >= 0) name = parse(recv[phoneIdx]).name
    if (name.isEmpty() && addrIdx > 0 && isNameOnly(recv[addrIdx - 1])) name = recv[addrIdx - 1].replace(" ", "")

    return Contact(name = name, phone = hit?.phone.orEmpty(), address = collapseRepeats(addr), remark = remark)
  }

  /** 常见的省 + 市开头（本网点在广东；其他省份的件很少） */
  private val PREFIXES =
      listOf("广州", "深圳", "佛山", "东莞", "珠海", "中山", "惠州", "江门", "肇庆", "汕头", "湛江", "茂名", "清远", "韶关", "揭阳", "梅州", "汕尾", "河源", "阳江", "潮州", "云浮")
          .map { "广东省${it}市" }

  /** 开头一两个字没认出来（「东省广州市…」「省广州市…」）：按常见开头补回 */
  fun restorePrefix(address: String): String {
    if (address.length < 6) return address
    for (p in PREFIXES) {
      if (address.startsWith(p)) return address
      for (drop in 1..2) if (address.startsWith(p.substring(drop))) return p + address.substring(p.length - drop)
    }
    return address
  }

  fun maskPhone(phone: String): String = phone.replace(Regex("^(1\\d{2})\\d{4}(\\d{4})"), "$1****$2")

  /** 是否为可直接拨打的完整号码 */
  fun isDialable(phone: String) = phone.isNotBlank() && !phone.contains('*')
}
