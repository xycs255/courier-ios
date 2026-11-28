package com.courier.helper.logic

/** 登记页输入框的即时检查：出错时给一句能看懂的原因（样稿 ㉖） */
object FieldCheck {
  /** 电话号码的问题；没问题或没填返回 null。打码号码（带 *）不检查 */
  fun phone(v: String): String? {
    val t = v.trim()
    if (t.isEmpty() || t.contains('*')) return null
    val parts = t.split('-', '转', ',', '，').map { p -> p.filter { it.isDigit() } }
    // 座机「020-12345678」：区号和号码合起来算；其余情况 - 后面是分机号
    val main = if (parts.first().startsWith("0") && parts.first().length in 3..4 && parts.size > 1) parts[0] + parts[1] else parts.first()
    if (main.isEmpty()) return "电话里没有数字"
    return when {
      main.startsWith("1") && main.length < 11 -> "手机号少了 ${11 - main.length} 位（应为 11 位）"
      main.startsWith("1") && main.length > 11 -> "手机号多了 ${main.length - 11} 位（应为 11 位）"
      main.startsWith("1") && main[1] !in '3'..'9' -> "手机号第二位应是 3–9"
      main.startsWith("0") && main.length !in 10..12 -> "座机号位数不对（区号 + 7–8 位号码）"
      !main.startsWith("1") && !main.startsWith("0") && main.length !in 7..8 -> "电话号码位数不对"
      else -> null
    }
  }

  /** 保存前还差哪些必填项（运单号、地址） */
  fun missing(waybill: String, address: String): List<String> =
      listOfNotNull("运单号".takeIf { waybill.isBlank() }, "详细地址".takeIf { address.isBlank() })
}
