package com.courier.helper.logic

import com.courier.helper.data.CheckStatus
import com.courier.helper.data.Parcel
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** 派件清单导出：文字摘要（发微信群交接）和 CSV 表格（Excel 打开） */
object Report {
  private fun time(ms: Long?): String {
    if (ms == null) return ""
    val t = kotlin.time.Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())
    fun two(n: Int) = n.toString().padStart(2, '0')
    return "${t.year}-${two(t.month.ordinal + 1)}-${two(t.day)} ${two(t.hour)}:${two(t.minute)}"
  }

  private fun status(p: Parcel) =
      when {
        p.delivered -> "已送达"
        p.exception != null -> "异常"
        else -> "待派送"
      }

  private fun check(p: Parcel) =
      when (p.checkStatus) {
        CheckStatus.OK -> "通过"
        CheckStatus.WARN -> "需留意"
        CheckStatus.ERROR -> "异常"
        else -> "未核对"
      }

  /**
   * 文字清单：待派件按站点顺序分组，然后是已送达、异常、未定位。
   * @param maskPhone 电话中间四位打码（默认打码，发群里更安全）
   */
  fun text(date: String, parcels: List<Parcel>, maskPhone: Boolean = true): String {
    fun phone(p: Parcel) = if (maskPhone) AddressParser.maskPhone(p.phone) else p.phone
    fun who(p: Parcel) = listOf(p.name.ifBlank { "未填姓名" }, phone(p), p.waybillNo).filter { it.isNotBlank() }.joinToString(" ")

    val pending = parcels.filter { it.pending }
    val sb = StringBuilder()
    sb.append("【${date.substring(5)}（${Dates.label(date)}）派件清单】共 ${parcels.size} 件：")
    sb.append("待派 ${pending.size}、已送 ${parcels.count { it.delivered }}、异常 ${parcels.count { !it.delivered && it.exception != null }}\n")

    val stops =
        Stops.group(pending).sortedWith(compareBy<Stop> { it.seq ?: Int.MAX_VALUE }.thenBy { it.first.createdAt })
    stops.forEachIndexed { i, st ->
      sb.append("\n${i + 1}. ${st.first.address}")
      if (st.parcels.size > 1) sb.append("（${st.parcels.size} 单）")
      sb.append("\n")
      st.parcels.forEach { p ->
        sb.append("   ${who(p)}")
        if (p.remark.isNotBlank()) sb.append("  备注：${p.remark}")
        sb.append("\n")
      }
    }
    val noGeo = pending.filter { !it.located }
    if (noGeo.isNotEmpty()) {
      sb.append("\n未定位：\n")
      noGeo.forEach { sb.append("- ${who(it)}  ${it.address}\n") }
    }
    val exceptions = parcels.filter { !it.delivered && it.exception != null }
    if (exceptions.isNotEmpty()) {
      sb.append("\n异常：\n")
      exceptions.forEach { sb.append("- ${who(it)}  ${it.address}（${it.exception}）\n") }
    }
    val delivered = parcels.filter { it.delivered }
    if (delivered.isNotEmpty()) {
      sb.append("\n已送达：\n")
      delivered.sortedBy { it.deliveredAt ?: 0 }.forEach {
        sb.append("- ${who(it)}  ${it.address}  ${time(it.deliveredAt).takeLast(5)}${it.signType?.let { s -> "  $s" }.orEmpty()}\n")
      }
    }
    return sb.toString().trimEnd()
  }

  private fun cell(s: String): String = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

  /** CSV 表格（UTF-8 带 BOM，Excel 直接打开不乱码） */
  fun csv(parcels: List<Parcel>): String {
    val header = listOf("派送日期", "顺序", "状态", "运单号", "快递公司", "收件人", "电话", "地址", "备注", "异常原因", "核对结果", "核对说明", "登记时间", "送达时间", "签收方式", "签收说明")
    val rows =
        parcels.map { p ->
          listOf(
              p.deliveryDate,
              p.seq?.toString().orEmpty(),
              status(p),
              p.waybillNo,
              Carrier.of(p.waybillNo).label,
              p.name,
              p.phone,
              p.address,
              p.remark,
              p.exception.orEmpty(),
              check(p),
              Verifier.decode(p.checkNotes).joinToString("；") { it.text },
              time(p.createdAt),
              time(p.deliveredAt),
              p.signType.orEmpty(),
              p.signNote,
          )
        }
    return "\uFEFF" + (listOf(header) + rows).joinToString("\r\n") { r -> r.joinToString(",") { cell(it) } } + "\r\n"
  }
}
