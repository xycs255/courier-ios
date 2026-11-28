package com.courier.helper.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.CourierIcon
import top.yukonga.miuix.kmp.basic.Text

/**
 * 语义色（样稿 ㉗）：所有状态色都从这里取，深色、户外高对比自动换一套，页面里不再写死颜色。
 */
enum class Tone {
  /** 需留意 / 只到道路 / 区不一致 */
  WARN,
  /** 未定位 / 异常 / 待处理 */
  DANGER,
  /** 备注 / 待派 / 提示 */
  INFO,
  /** 已送 / 核对通过 */
  OK,
}

/** [bg] 标签 / 提示底色，[fg] 上面的文字和图标颜色 */
@Immutable data class ToneColors(val bg: Color, val fg: Color)

object ToneTokens {
  val light =
      mapOf(
          Tone.WARN to ToneColors(Color(0xFFFFF3DC), Color(0xFF8A5300)),
          Tone.DANGER to ToneColors(Color(0xFFFDE7E7), Color(0xFFB42318)),
          Tone.INFO to ToneColors(Color(0xFFE8F0FE), Color(0xFF1F4FB0)),
          Tone.OK to ToneColors(Color(0xFFE6F4EC), Color(0xFF17603D)),
      )
  val dark =
      mapOf(
          Tone.WARN to ToneColors(Color(0xFF3A2C12), Color(0xFFF3C26B)),
          Tone.DANGER to ToneColors(Color(0xFF3D1A1A), Color(0xFFFF9B91)),
          Tone.INFO to ToneColors(Color(0xFF1B2A44), Color(0xFF8FB8FF)),
          Tone.OK to ToneColors(Color(0xFF16301F), Color(0xFF7FD6A4)),
      )
  /** 户外：实色底白字，对比度都 ≥ 7.7:1 */
  val outdoor =
      mapOf(
          Tone.WARN to ToneColors(Color(0xFF7A3E00), Color.White),
          Tone.DANGER to ToneColors(Color(0xFF9B1C13), Color.White),
          Tone.INFO to ToneColors(Color(0xFF1747C2), Color.White),
          Tone.OK to ToneColors(Color(0xFF0B5A34), Color.White),
      )
}

@Composable
fun tone(t: Tone): ToneColors =
    when {
      outdoor() -> ToneTokens.outdoor.getValue(t)
      isDark() -> ToneTokens.dark.getValue(t)
      else -> ToneTokens.light.getValue(t)
    }

/** 状态色用作文字 / 图标（放在普通白底或深底上），比如「未定位」的红字 */
@Composable
fun toneInk(t: Tone): Color =
    when {
      // 户外时底色本身就是深色实色，可直接当文字色
      outdoor() -> ToneTokens.outdoor.getValue(t).bg
      else -> tone(t).fg
    }

/** 户外高对比时按钮、卡片加的 2dp 黑边；平时为 null */
@Composable fun outdoorBorder(): BorderStroke? = if (outdoor()) BorderStroke(2.dp, Color.Black) else null

/**
 * 状态标签：只写 2–5 个字（「区不一致」「只到道路」「未定位」），原因放进详情页。
 * [big] 用在详情页（可点），列表卡片上用小号。
 */
@Composable
fun ToneChip(text: String, t: Tone, modifier: Modifier = Modifier, icon: CourierIcon? = null, big: Boolean = false, maxLines: Int = 1, onClick: (() -> Unit)? = null) {
  val c = tone(t)
  val o = outdoor()
  Row(
      modifier
          .clip(RoundedCornerShape(8.dp))
          .background(c.bg)
          .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
          .heightIn(min = if (big) 30.dp else 24.dp)
          .padding(horizontal = if (big) 10.dp else 8.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (icon != null) CIcon(icon, null, size = if (big) 15.dp else 13.dp, tint = c.fg, accent = c.fg, strokeWidth = 2.2f)
        Text(
            text,
            color = c.fg,
            fontSize = if (big) 14.sp else 13.sp,
            fontWeight = if (o) FontWeight.Bold else FontWeight.Medium,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis)
      }
}

/** 户外高对比时给卡片、按钮描 2dp 黑边（白底白卡也分得清边界）；平时不变 */
@Composable
fun Modifier.outdoorOutline(shape: androidx.compose.ui.graphics.Shape): Modifier =
    outdoorBorder()?.let { this.then(Modifier.border(it, shape)) } ?: this

/**
 * 大块提示区（提示条、改约区、常送地址提示）的配色：平时和标签一样用浅底 / 深底；
 * 户外时大片实色太重、里面的次要文字也看不清，改成白底 + 状态色字 + 2dp 状态色边（见 [tonePanel]）。
 */
@Composable
fun tonePanelColors(t: Tone): ToneColors = if (outdoor()) ToneColors(Color.White, ToneTokens.outdoor.getValue(t).bg) else tone(t)

/** 大块提示区的背景：裁圆角 + 底色，户外时加状态色边 */
@Composable
fun Modifier.tonePanel(t: Tone, shape: androidx.compose.ui.graphics.Shape): Modifier {
  val c = tonePanelColors(t)
  return this.clip(shape).then(if (outdoor()) Modifier.border(2.dp, c.fg, shape) else Modifier).background(c.bg)
}
