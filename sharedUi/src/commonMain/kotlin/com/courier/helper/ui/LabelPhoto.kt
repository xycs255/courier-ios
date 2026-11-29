package com.courier.helper.ui

import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.logic.AddressParser
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.foundation.horizontalScroll

/** 核对卡片里可以「点照片文字填入」的字段 */
enum class LabelField(val label: String, val color: Color) {
  WAYBILL("运单号", Color(0xFFE0781F)),
  NAME("收件人", Color(0xFF2F6FEB)),
  PHONE("电话", Color(0xFF2F6FEB)),
  ADDRESS("地址", Color(0xFF1A9E5C)),
  REMARK("备注", Color(0xFF7A8190)),
}

/** 照片上每个文字框的角色（决定框的颜色） */
enum class BoxRole {
  WAYBILL,
  RECIPIENT,
  ADDRESS,
  SENDER,
  OTHER,
}

object LabelText {
  private val LABEL = Regex("^(收件人地址|收件地址|收货地址|收件人|收货人|收件|地址|姓名|电话|手机|收)[:：\\s]*")
  private val SENDER = Regex("^(寄件人|寄件|寄方|寄)[:：\\s]?")
  private val RECV = Regex("^(收件人|收件|收方|收)[:：\\s]?")

  fun compact(s: String) = s.filter { it.isLetterOrDigit() || it == '*' }

  fun stripLabel(s: String) = s.trim().replace(LABEL, "").trim()

  /** 按当前表单内容给每行文字分类：已被用作运单号 / 收件人电话 / 地址，或属于寄件人 */
  fun roles(lines: List<String>, waybill: String, name: String, phone: String, address: String): List<BoxRole> {
    val wb = compact(waybill).takeLast(8)
    val nm = compact(name)
    val ph = compact(phone)
    val addr = compact(address)
    var inSender = false
    return lines.map { raw ->
      val line = raw.trim()
      if (SENDER.containsMatchIn(line)) inSender = true else if (RECV.containsMatchIn(line)) inSender = false
      val c = compact(line)
      val body = compact(stripLabel(line))
      when {
        inSender -> BoxRole.SENDER
        wb.length >= 8 && c.contains(wb) -> BoxRole.WAYBILL
        (nm.isNotEmpty() && c.contains(nm)) || (ph.length >= 5 && c.contains(ph)) -> BoxRole.RECIPIENT
        body.length >= 2 && addr.contains(body) -> BoxRole.ADDRESS
        else -> BoxRole.OTHER
      }
    }
  }

  /** 点了某行文字：按选中的字段取出对应内容 */
  fun valueFor(field: LabelField, line: String): String {
    val parsed = AddressParser.parse(line)
    return when (field) {
      LabelField.WAYBILL -> AddressParser.findWaybill(listOf(line)) ?: compact(line)
      LabelField.NAME -> parsed.name.ifBlank { stripLabel(line).replace(Regex("[0-9*\\-/（）()]{4,}.*$"), "").trim() }
      LabelField.PHONE -> parsed.phone.ifBlank { Regex("[0-9*][0-9*\\-]{3,}").find(line)?.value.orEmpty() }
      LabelField.ADDRESS, LabelField.REMARK -> stripLabel(line)
    }
  }

  /** 地址 / 备注：点一次加上，再点一次去掉 */
  fun toggle(current: String, part: String): String =
      if (part.isBlank()) current
      else if (current.contains(part)) current.replaceFirst(part, "").trim()
      else (current + part).trim()
}

private fun roleColor(r: BoxRole) =
    when (r) {
      BoxRole.WAYBILL -> LabelField.WAYBILL.color
      BoxRole.RECIPIENT -> LabelField.NAME.color
      BoxRole.ADDRESS -> LabelField.ADDRESS.color
      BoxRole.SENDER -> Color(0xFF9097A3)
      // 没归类的行：深色虚线（白底面单上也看得见，常常正是要点来补地址的那行）
      BoxRole.OTHER -> Color(0xFF434A55).copy(alpha = 0.75f)
    }

/**
 * 面单照片 + 识别框：运单号橙、收件人蓝、地址绿、寄件人灰色虚线；点框把文字填进选中的字段。
 * [boxes] 是按照片宽高归一化的四边形。
 */
@Composable
fun LabelPhoto(
    path: String,
    boxes: List<FloatArray>,
    roles: List<BoxRole>,
    modifier: Modifier = Modifier,
    onTap: (Int) -> Unit,
) {
  val img = rememberPhoto(path, 1280)
  Column(modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFF2C3036))) {
    Text(
        "点照片上的文字，填入下方选中的字段",
        color = Color.White,
        fontSize = 13.sp,
        modifier = Modifier.padding(start = 14.dp, top = 10.dp, end = 14.dp))
    Box(Modifier.fillMaxWidth().height(340.dp).padding(10.dp)) {
      if (img == null) return@Box
      Image(img, "面单照片", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
      Canvas(
          Modifier.fillMaxSize().pointerInput(boxes) {
            detectTapGestures { pos ->
              val r = fitRect(size.width.toFloat(), size.height.toFloat(), img.width.toFloat(), img.height.toFloat())
              // 点在框里：取最小的框；没点中：取 16dp 以内最近的框（字行只有 10~15dp 高，戴手套很难正好点中）
              val reach = 16.dp.toPx()
              fun rect(b: FloatArray) =
                  floatArrayOf(
                      r[0] + minOf(b[0], b[2], b[4], b[6]) * r[2],
                      r[1] + minOf(b[1], b[3], b[5], b[7]) * r[3],
                      r[0] + maxOf(b[0], b[2], b[4], b[6]) * r[2],
                      r[1] + maxOf(b[1], b[3], b[5], b[7]) * r[3])
              fun dist(q: FloatArray): Float {
                val dx = maxOf(q[0] - pos.x, 0f, pos.x - q[2])
                val dy = maxOf(q[1] - pos.y, 0f, pos.y - q[3])
                return kotlin.math.sqrt(dx * dx + dy * dy)
              }
              val rects = boxes.map(::rect)
              val inside = rects.indices.filter { dist(rects[it]) == 0f }
              val hit =
                  if (inside.isNotEmpty()) inside.minByOrNull { (rects[it][2] - rects[it][0]) * (rects[it][3] - rects[it][1]) }
                  else rects.indices.filter { dist(rects[it]) <= reach }.minByOrNull { dist(rects[it]) }
              hit?.let(onTap)
            }
          }) {
            val r = fitRect(size.width, size.height, img.width.toFloat(), img.height.toFloat())
            fun pt(b: FloatArray, k: Int) = Offset(r[0] + b[k * 2] * r[2], r[1] + b[k * 2 + 1] * r[3])
            boxes.forEachIndexed { i, b ->
              val role = roles.getOrElse(i) { BoxRole.OTHER }
              val path =
                  Path().apply {
                    moveTo(pt(b, 0).x, pt(b, 0).y)
                    for (k in 1..3) lineTo(pt(b, k).x, pt(b, k).y)
                    close()
                  }
              val c = roleColor(role)
              if (role == BoxRole.ADDRESS || role == BoxRole.RECIPIENT || role == BoxRole.WAYBILL) drawPath(path, c.copy(alpha = 0.16f), style = Fill)
              drawPath(
                  path,
                  c,
                  style =
                      Stroke(
                          width = if (role == BoxRole.OTHER) 1.5.dp.toPx() else 2.dp.toPx(),
                          pathEffect = if (role == BoxRole.SENDER || role == BoxRole.OTHER) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
            }
          }
    }
  }
}

/** ContentScale.Fit 后图片在容器中的位置：left, top, width, height */
private fun fitRect(cw: Float, ch: Float, iw: Float, ih: Float): FloatArray {
  val s = minOf(cw / iw, ch / ih)
  val w = iw * s
  val h = ih * s
  return floatArrayOf((cw - w) / 2, (ch - h) / 2, w, h)
}

/** 选择「点照片文字」填入哪个字段 */
@Composable
fun LabelFieldChips(selected: LabelField, onSelect: (LabelField) -> Unit, modifier: Modifier = Modifier) {
  // 能横向滑动：大字号时「备注」不会被挤出去
  Row(modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    LabelField.entries.forEach { f ->
      val on = f == selected
      val bg by androidx.compose.animation.animateColorAsState(if (on) f.color else f.color.copy(alpha = 0.12f), Motion.standard(), label = "fieldChip")
      Row(
          Modifier.touchTarget()
              .pressClick(scaleDown = 0.94f) { onSelect(f) }
              .semantics {
                contentDescription = "填入${f.label}"
                this.selected = on
              }
              .clip(RoundedCornerShape(20.dp))
              .background(bg)
              .padding(horizontal = 12.dp, vertical = 11.dp),
          verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(end = 4.dp).size(8.dp).clip(CircleShape).background(if (on) Color.White else f.color))
            Text(f.label, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) Color.White else f.color)
          }
    }
  }
}
