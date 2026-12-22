package com.courier.helper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.logic.Dates
import com.courier.helper.logic.Weather
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.CourierIcon
import com.courier.helper.ui.icons.Ic
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowBottomSheet

fun weatherIcon(k: Weather.Kind): CourierIcon =
    when (k) {
      Weather.Kind.SUNNY -> Ic.WxSun
      Weather.Kind.CLOUDY -> Ic.WxCloudy
      Weather.Kind.OVERCAST -> Ic.WxOvercast
      Weather.Kind.RAIN -> Ic.WxRain
      Weather.Kind.STORM -> Ic.WxStorm
      Weather.Kind.WIND -> Ic.WxWind
      Weather.Kind.HOT -> Ic.WxHot
      Weather.Kind.COLD, Weather.Kind.SNOW -> Ic.WxSnow
      Weather.Kind.FOG -> Ic.WxFog
    }

fun Weather.Level.tone(): Tone =
    when (this) {
      Weather.Level.INFO -> Tone.INFO
      Weather.Level.WARN -> Tone.WARN
      Weather.Level.DANGER -> Tone.DANGER
    }

private fun hintIcon(h: Weather.Hint): CourierIcon =
    when {
      "雨" in h.short && "雷" !in h.short -> Ic.WxDrop
      "雷" in h.short -> Ic.WxStorm
      "雪" in h.short -> Ic.WxSnow
      "风" in h.short -> Ic.WxWind
      "高温" in h.short -> Ic.WxHot
      "冷" in h.short -> Ic.WxSnow
      else -> Ic.WxFog
    }

/** 天气条底色：叠在天气背景上的半透明白（深色下很淡） */
@Composable
private fun pillFill(): Color = if (outdoor()) Color.White else if (isDark()) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.62f)

/** 首页天气条：「☀ 晴 26° · 今天 22~30°」；[compact] 收起时只留温度 */
@Composable
fun WeatherPill(v: Weather.View, compact: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val ink = MiuixTheme.colorScheme.onBackground
  val glass = glassMode()
  Row(
      modifier
          .semantics(mergeDescendants = true) {
            contentDescription = "天气：${v.text}，点开看详情"
            role = Role.Button
          }
          .pressClick(scaleDown = 0.95f, onClick = onClick)
          .then(if (glass) Modifier.glassSurface(GlassKind.THIN, 16.dp) else Modifier.clip(RoundedCornerShape(16.dp)).background(pillFill()))
          .outdoorOutline(RoundedCornerShape(16.dp))
          .heightIn(min = if (compact) 28.dp else 32.dp)
          .padding(horizontal = if (compact) 10.dp else 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CIcon(weatherIcon(v.kind), null, size = if (compact) 16.dp else 18.dp, tint = ink, accent = ink)
        Text(if (compact) v.short else v.text, fontSize = if (compact) 13.sp else 14.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
      }
}

/** 首页天气条旁边的派件提示 */
@Composable
fun WeatherHintChip(h: Weather.Hint, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val c = tonePanelColors(h.level.tone())
  Row(
      modifier
          .clip(RoundedCornerShape(16.dp))
          .background(c.bg)
          .clickable(onClick = onClick)
          .heightIn(min = 32.dp)
          .padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        CIcon(hintIcon(h), null, size = 15.dp, tint = c.fg, accent = c.fg, strokeWidth = 2.2f)
        Text(h.short, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
}

/** 天气没取到时首页上的提示（只在 [com.courier.helper.data.WeatherStore.showFailureOnHome] 打开时用）：说原因，点一下重试 */
@Composable
fun WeatherErrorChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val c = tonePanelColors(Tone.WARN)
  Text(
      "天气没取到：$text　点这里重试",
      fontSize = 13.sp,
      color = c.fg,
      maxLines = 3,
      overflow = TextOverflow.Ellipsis,
      modifier = modifier.clip(RoundedCornerShape(16.dp)).background(c.bg).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp))
}

private val WEEK = mapOf(
    DayOfWeek.MONDAY to "周一", DayOfWeek.TUESDAY to "周二", DayOfWeek.WEDNESDAY to "周三", DayOfWeek.THURSDAY to "周四",
    DayOfWeek.FRIDAY to "周五", DayOfWeek.SATURDAY to "周六", DayOfWeek.SUNDAY to "周日")

private fun dayName(date: String): String {
  val l = Dates.label(date)
  if (!l.contains('-')) return l
  return runCatching { WEEK.getValue(LocalDate.parse(date).dayOfWeek) }.getOrDefault(l)
}

/** 毫秒时间 → 本地「HH:mm」 */
private fun hhmm(ms: Long): String {
  val t = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())
  return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
}

/** 点天气条：实时 + 未来 4 天 + 派件提示 + 首页显示天气开关（样稿 ㊾） */
@Composable
fun WeatherSheet(show: Boolean, report: Weather.Report?, view: Weather.View?, date: String, onDismiss: () -> Unit) {
  val app = services()
  val scope = rememberCoroutineScope()
  val ui = LocalUiSettings.current
  val update = LocalUpdateUi.current
  val soft = MiuixTheme.colorScheme.onSurfaceVariantSummary
  WindowBottomSheet(show = show, title = "天气", onDismissRequest = onDismiss) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
      if (report == null) {
        Text("还没有天气数据：需要先填高德 Key，并允许定位或在设置里填派送城市。", fontSize = 15.sp, color = soft)
        // 上一次刷新失败的原因（Key 不对、没网、没城市……），不用再猜
        app.weather.error?.let { Text("上次刷新失败：$it", fontSize = 14.sp, color = tonePanelColors(Tone.WARN).fg, modifier = Modifier.padding(top = 8.dp)) }
        return@Column
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        CIcon(Ic.Pin, null, size = 16.dp, tint = soft)
        Text(report.place.ifBlank { "当前城市" }, fontSize = 14.sp, color = soft, modifier = Modifier.padding(start = 4.dp).weight(1f))
        val stamp = report.reportTime.takeIf { it.length >= 16 }?.substring(11, 16) ?: hhmm(report.fetchedAt)
        Text(
            if (app.weather.loading) "正在刷新…" else "$stamp 发布 · 刷新",
            fontSize = 14.sp,
            color = soft,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { scope.launch { app.weather.refresh(force = true) } }.padding(horizontal = 6.dp, vertical = 4.dp))
      }
      // 有旧数据但刷新失败了：提示一下，不然「刷新」点了没反应
      app.weather.error?.let { Text("刷新失败：$it", fontSize = 13.sp, color = tonePanelColors(Tone.WARN).fg, modifier = Modifier.padding(top = 6.dp)) }
      val live = report.live
      val today = report.days.firstOrNull { it.date == Dates.day(0) }
      if (live != null || today != null) {
        // 上面这块总是「现在」的天气（首页可能正看着明天）
        val k = (if (date == Dates.day(0)) view?.kind else null) ?: Weather.kindOf(live?.weather ?: today!!.dayWeather)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(softFill()), contentAlignment = Alignment.Center) {
            CIcon(weatherIcon(k), null, size = 34.dp, tint = MiuixTheme.colorScheme.onBackground, accent = MiuixTheme.colorScheme.primary)
          }
          Column(Modifier.padding(start = 14.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
              Text(live?.temp?.let { "$it°" } ?: today?.high?.let { "$it°" }.orEmpty(), fontSize = 38.sp, fontWeight = FontWeight.Bold)
              val sub = listOfNotNull(live?.weather ?: today?.dayWeather, today?.high?.let { "最高 $it°" }).joinToString(" · ")
              Text(sub, fontSize = 16.sp, color = soft, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            }
            val extra = listOfNotNull(live?.humidity?.takeIf { it.isNotBlank() }?.let { "湿度 $it%" }, live?.let { "${it.windDir}风 ${it.windPower}级".takeIf { _ -> it.windPower.isNotBlank() } }).joinToString(" · ")
            if (extra.isNotBlank()) Text(extra, fontSize = 14.sp, color = soft)
          }
        }
      }
      view?.hint?.let { h ->
        val c = tonePanelColors(h.level.tone())
        Column(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.bg).padding(horizontal = 14.dp, vertical = 12.dp)) {
          Text(if (date == Dates.day(0)) "派件提示" else "${Dates.label(date)}派件提示", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.fg)
          Text(h.detail, fontSize = 15.sp, lineHeight = 22.sp, color = c.fg, modifier = Modifier.padding(top = 2.dp))
        }
      }
      if (report.days.isNotEmpty()) {
        Text("未来几天", fontSize = 13.sp, color = soft, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
        report.days.forEach { d ->
          Box(Modifier.fillMaxWidth().height(1.dp).background(MiuixTheme.colorScheme.dividerLine))
          Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(dayName(d.date), fontSize = 15.sp, fontWeight = if (d.date == Dates.day(0)) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.width(48.dp))
            CIcon(weatherIcon(Weather.dayKind(d)), null, size = 20.dp, tint = MiuixTheme.colorScheme.onBackground)
            val w = if (d.dayWeather == d.nightWeather || d.nightWeather.isBlank()) d.dayWeather else "${d.dayWeather}转${d.nightWeather}"
            Text(w, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp).weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (d.windPower.isNotBlank()) Text("${d.windDir}风 ${d.windPower}级", fontSize = 13.sp, color = soft, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp))
            Text(if (d.low != null && d.high != null) "${d.low}~${d.high}°" else "", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Weather.dayTag(d)?.let { (tag, lv) -> ToneChip(tag, lv.tone(), Modifier.padding(start = 6.dp)) } ?: Spacer(Modifier.width(0.dp))
          }
        }
      }
      Spacer(Modifier.height(8.dp))
      SwitchPreference(
          checked = ui.weather,
          onCheckedChange = { v ->
            update { it.copy(weather = v) }
            if (!v) onDismiss()
          },
          title = "首页显示天气",
          summary = "按定位城市；没定位时用设置里的派送城市",
          insideMargin = androidx.compose.foundation.layout.PaddingValues(0.dp, 8.dp))
    }
  }
}
