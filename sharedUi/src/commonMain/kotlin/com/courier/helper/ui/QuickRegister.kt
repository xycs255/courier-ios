package com.courier.helper.ui

import com.courier.helper.recognize.ScanResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.courier.helper.data.Parcel
import com.courier.helper.logic.AddressBook
import com.courier.helper.logic.AddressParser
import com.courier.helper.logic.Level
import com.courier.helper.logic.VerifyInput
import com.courier.helper.logic.Verifier
import kotlin.time.TimeSource

/** 一次连续扫码（从首页点「扫码登记」开始）：计数与最近登记的一件，供扫码页显示和撤销 */
object ScanSession {
  var count by mutableStateOf(0)
  var last by mutableStateOf<Parcel?>(null)
  /** 最近一件是自动保存（核对通过）还是人工核对后保存 */
  var lastReviewed by mutableStateOf(false)

  fun reset() {
    count = 0
    last = null
    lastReviewed = false
  }

  fun saved(p: Parcel, reviewed: Boolean) {
    count++
    last = p
    lastReviewed = reviewed
  }

  /** 撤销最近一件：删除记录和照片 */
  suspend fun undo(app: AppServices): Parcel? {
    val p = last ?: return null
    app.db.parcels().get(p.id)?.let { app.core.deleteParcel(it) }
    count = (count - 1).coerceAtLeast(0)
    last = null
    return p
  }
}

sealed interface QuickResult {
  /** 信息完整、核对通过，已直接保存 */
  data class Saved(val parcel: Parcel) : QuickResult

  /** 运单已登记过（照片已删除） */
  data class Duplicate(val waybillNo: String, val date: String) : QuickResult

  /** 有缺项或核对有问题：交给核对卡片人工确认 */
  data class Review(val result: ScanResult, val reason: String) : QuickResult
}

/**
 * 扫码一次录入：识别结果信息完整、定位到门牌、预核对没有警告时直接保存，否则交给核对卡片。
 * 规则与登记页的「核对无误自动保存」一致。
 */
suspend fun quickRegister(app: AppServices, bundle: ScanResult, date: String): QuickResult {
  val dao = app.db.parcels()
  val lines = bundle.lines
  val photo = bundle.photo
  val barcode = bundle.barcode
  val read = if (barcode == null) AddressParser.readWaybill(lines)?.let { if (bundle.waybillWeak) it.copy(sure = false) else it } else null
  val code = barcode ?: read?.code ?: return QuickResult.Review(bundle, "没有读到运单号")
  val no = AddressParser.normalizeWaybill(code)
  dao.findByWaybill(no)?.let { exist ->
    photo?.let(::deletePhotoFile)
    return QuickResult.Duplicate(no, exist.deliveryDate)
  }
  if (!app.prefs.autoSave) return QuickResult.Review(bundle, "请核对后保存")
  // 没扫到条形码，运单号有数字没把握（只在面单两侧小字里认到，或「运单号」那行有字概率低）：请快递员核对
  if (read != null && !read.sure) return QuickResult.Review(bundle, "运单号没认清，请核对")
  val c0 = AddressParser.fromOcr(lines)
  if (c0.name.isBlank() || c0.address.isBlank()) return QuickResult.Review(bundle, "收件信息不完整")
  // 常送地址库：形近字直接纠正；很像但有实际不同的，交给快递员确认
  val m = app.core.matchAddress(c0.address)
  if (m != null && (m.kind == AddressBook.Kind.SIMILAR || m.kind == AddressBook.Kind.COMPLETE)) return QuickResult.Review(bundle, "地址和常送地址很像，请确认")
  val c = if (m?.kind == AddressBook.Kind.FIX) c0.copy(address = m.address) else c0
  if (app.prefs.amapKey.isBlank()) return QuickResult.Review(bundle, "地图服务未配置，无法定位")
  val geo =
      run {
            val t = TimeSource.Monotonic.markNow()
            runCatching { com.courier.helper.util.hardTimeout(15_000) { app.geo.locate(c.address.trim(), app.prefs.city) } }.getOrNull().also {
              com.courier.helper.recognize.RecognizeStats.geocodeMs = t.elapsedNow().inWholeMilliseconds
            }
          }
          ?: return QuickResult.Review(bundle, "地址定位失败")
  // 定位结果一起交给核对卡片，不用再定位一次
  bundle.geo = geo.point.lat to geo.point.lng
  bundle.geoReliable = geo.reliable
  bundle.geoText = "${geo.formatted}（${geo.level}）"
  if (!geo.reliable) return QuickResult.Review(bundle, "定位只到道路，请校正")
  val issues = Verifier.verify(VerifyInput(waybillNo = no, name = c.name, phone = c.phone, address = c.address, point = geo.point, geoReliable = true, ocrLines = lines.ifEmpty { null }))
  issues.firstOrNull { it.level != Level.INFO }?.let { return QuickResult.Review(bundle, it.text) }
  val parcel =
      Parcel(
          waybillNo = no,
          name = c.name.trim(),
          phone = c.phone.trim(),
          address = c.address.trim(),
          remark = c.remark.trim(),
          deliveryDate = date,
          lat = geo.point.lat,
          lng = geo.point.lng,
          geoReliable = true,
          photoPath = photo,
          ocrText = lines.joinToString("\n").ifBlank { null },
      )
  val id =
      try {
        dao.insert(parcel)
      } catch (e: Exception) {
        if (!e.isUniqueViolation()) throw e
        // 运单号唯一：同时有另一处刚登记了这件
        photo?.let(::deletePhotoFile)
        return QuickResult.Duplicate(no, date)
      }
  app.core.rememberAddress(parcel.address, geo.point.lat, geo.point.lng, true)
  app.core.verifyLater(id)
  return QuickResult.Saved(parcel.copy(id = id))
}
