package com.courier.helper.recognize

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 扫码 / 拍面单页带回给上一页的结果（安卓、iOS 共用）。
 * 页面之间用 [toJson] 的文字传（导航的回传只能放简单类型），收到后用 [parse] 还原。
 */
class ScanResult(
    /** 扫到的条码 */
    var barcode: String? = null,
    /** 识别出的文字行（按阅读顺序） */
    var lines: List<String> = emptyList(),
    /** 面单 / 留证照片的本机路径 */
    var photo: String? = null,
    /** 每行文字在照片上的四边形（每行 8 个数），核对卡片上点字用 */
    var boxes: List<FloatArray> = emptyList(),
    /** 云端识别失败的原因（已改用本机识别） */
    var cloudError: String? = null,
    /** 识别引擎（本机 / 百度 / 腾讯） */
    var source: String? = null,
    /** 运单号只在面单两侧小字里认到，没把握 */
    var waybillWeak: Boolean = false,
    /** 扫码页的用途（ScanMode 的名字） */
    var mode: String? = null,
    /** 打开扫码页时带的标记，原样带回（如 sign = 拍照签收） */
    var tag: String? = null,
    /** 连续扫码时为什么要人工核对 */
    var review: String? = null,
    /** 已经定位好的坐标（连续扫码时定位过，核对卡片不用再定位） */
    var geo: Pair<Double, Double>? = null,
    var geoReliable: Boolean = false,
    /** 定位结果的说明（「…（门牌号）」） */
    var geoText: String? = null,
) {
  fun toJson(): String =
      buildJsonObject {
            barcode?.let { put("barcode", it) }
            put("lines", buildJsonArray { lines.forEach { add(JsonPrimitive(it)) } })
            photo?.let { put("photo", it) }
            if (boxes.isNotEmpty()) put("boxes", buildJsonArray { boxes.forEach { b -> add(buildJsonArray { b.forEach { add(JsonPrimitive(it)) } }) } })
            cloudError?.let { put("cloudError", it) }
            source?.let { put("source", it) }
            if (waybillWeak) put("waybillWeak", true)
            mode?.let { put("mode", it) }
            tag?.let { put("tag", it) }
            review?.let { put("review", it) }
            geo?.let { (a, b) -> put("geo", buildJsonArray { add(JsonPrimitive(a)); add(JsonPrimitive(b)) }) }
            if (geoReliable) put("geoReliable", true)
            geoText?.let { put("geoText", it) }
          }
          .toString()

  companion object {
    private val json = Json { ignoreUnknownKeys = true }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

    private fun JsonObject.bool(k: String): Boolean = (this[k] as? JsonPrimitive)?.booleanOrNull ?: false

    /** 还原；不是扫码结果（空、格式不对）返回 null */
    fun parse(s: String?): ScanResult? {
      if (s.isNullOrBlank()) return null
      val o = runCatching { json.parseToJsonElement(s).jsonObject }.getOrNull() ?: return null
      return ScanResult(
          barcode = o.str("barcode"),
          lines = (o["lines"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty(),
          photo = o.str("photo"),
          boxes = (o["boxes"] as? JsonArray)?.map { row -> row.jsonArray.map { it.jsonPrimitive.floatOrNull ?: 0f }.toFloatArray() }.orEmpty(),
          cloudError = o.str("cloudError"),
          source = o.str("source"),
          waybillWeak = o.bool("waybillWeak"),
          mode = o.str("mode"),
          tag = o.str("tag"),
          review = o.str("review"),
          geo = (o["geo"] as? JsonArray)?.takeIf { it.size == 2 }?.let { a -> a[0].jsonPrimitive.doubleOrNull?.let { x -> a[1].jsonPrimitive.doubleOrNull?.let { y -> x to y } } },
          geoReliable = o.bool("geoReliable"),
          geoText = o.str("geoText"),
      )
    }
  }
}
