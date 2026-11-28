package com.courier.helper.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.data.AppDatabase
import com.courier.helper.data.inTransaction
import com.courier.helper.data.nowMillis
import com.courier.helper.data.Parcel
import com.courier.helper.logic.AddressParser
import com.courier.helper.logic.Stops
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import okio.FileSystem
import okio.Path.Companion.toPath
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.Ic
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/** 签收方式（第一项是本人签收，其余是代收 / 放置） */
val SIGN_TYPES = listOf("本人签收", "家人代收", "同事 / 前台代收", "门卫代收", "快递柜 / 驿站", "放门口（已电话确认）")

/** 签收方式的图标和按钮上显示的短名（保存的仍是完整名称） */
private fun signIcon(type: String): Pair<com.courier.helper.ui.icons.CourierIcon, String> =
    when {
      type.startsWith("本人") -> Ic.SelfSign to type
      type.startsWith("家人") -> Ic.Family to type
      type.startsWith("同事") -> Ic.FrontDesk to "同事 / 前台"
      type.startsWith("门卫") -> Ic.Guard to type
      type.startsWith("快递柜") -> Ic.Locker to type
      type.startsWith("放门口") -> Ic.Door to "放门口"
      else -> Ic.Sign to type
    }

/** 离送货地多远以内算「在附近」（米），超过就醒目提醒核对地址 */
const val SIGN_NEAR_METERS = 100.0

/** 不同签收方式的补充说明提示 */
private fun noteHint(type: String) =
    when {
      type.contains("代收") -> "代收人（选填，如：张阿姨 / 3 号门岗）"
      type.contains("快递柜") -> "柜号或驿站名（选填）"
      type.contains("放门口") -> "放置位置（选填，如：门口鞋柜上）"
      else -> ""
    }

/** 同一站的其他件：同地址，或都已定位且相距 30 米内 */
fun sameStop(p: Parcel, sameDay: List<Parcel>): List<Parcel> =
    sameDay.filter {
      it.id != p.id &&
          (it.address.replace(" ", "") == p.address.replace(" ", "") || (it.located && p.located && Stops.group(listOf(it, p)).size == 1))
    }

/**
 * 签收送达：第一件用拍下的照片，其余件各自复制一份（删除其中一件不影响其他件的照片），
 * 然后一次性标记送达并记录签收方式。
 */
@OptIn(ExperimentalUuidApi::class)
suspend fun signParcels(db: AppDatabase, ids: List<Long>, type: String, note: String, photo: String, fs: FileSystem = FileSystem.SYSTEM) {
  val dao = db.parcels()
  val src = photo.toPath()
  val isFile = fs.metadataOrNull(src)?.isRegularFile == true
  val paths =
      ids.mapIndexed { i, _ ->
        if (i == 0 || !isFile) photo
        else (src.parent!! / "${Uuid.random()}.jpg").also { fs.copy(src, it) }.toString()
      }
  val now = nowMillis()
  val old = ids.mapNotNull { dao.get(it)?.proofPath }
  db.inTransaction { ids.forEachIndexed { i, id -> dao.markSigned(id, now, type, note.trim(), paths[i]) } }
  // 旧的留证照片被新照片替换
  old.filter { it !in paths }.forEach { runCatching { fs.delete(it.toPath(), mustExist = false) } }
}

/**
 * 签收页：核对送达地址（离送货地的距离、与面单一致的确认），选签收方式，拍照后才算送达。
 * [distance] 为当前位置到送货地的直线距离（米），没有定位时为 null。
 */
@Composable
fun SignOffDialog(show: Boolean, parcels: List<Parcel>, distance: Double?, onDismiss: () -> Unit, onTakePhoto: (type: String, note: String) -> Unit) {
  var type by remember { mutableStateOf<String?>(null) }
  var note by remember { mutableStateOf("") }
  var checked by remember { mutableStateOf(false) }
  // 每次打开都重新选、重新确认
  LaunchedEffect(show) {
    if (show) {
      type = null
      note = ""
      checked = false
    }
  }
  val first = parcels.firstOrNull()
  WindowDialog(show = show && first != null, title = if (parcels.size > 1) "签收 ${parcels.size} 件" else "签收", onDismissRequest = onDismiss) {
    if (first == null) return@WindowDialog
    // 弹窗是单独的窗口：不采样页面背后的地图（坐标对不上），玻璃按钮用着色 + 光边
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassBackdrop provides null) {
    Column(Modifier.heightIn(max = 620.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      // ---------- 核对送达地址 ----------
      val (kind, distText) =
          when {
            distance == null -> Tone.WARN to "没有获取到你的位置，请仔细核对门牌"
            distance <= SIGN_NEAR_METERS -> Tone.OK to "你在送货地附近（约 ${distance.toInt()} 米）"
            else ->
                Tone.DANGER to "你离送货地约 ${if (distance >= 1000) "${com.courier.helper.logic.fixed(distance / 1000, 1)} 公里" else "${distance.toInt()} 米"}，确认地址一致再签收"
          }
      val tone = tonePanelColors(kind).fg
      Column(
          Modifier.fillMaxWidth().tonePanel(kind, RoundedCornerShape(14.dp)).padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              CIcon(if (distance != null && distance > SIGN_NEAR_METERS) Ic.Exception else Ic.Pin, null, size = 18.dp, tint = tone)
              Text(" 请核对送达地址与面单一致", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = tone)
            }
            Text(addressTitle(first.address), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)
            AddressParser.collapseRepeats(first.address).let { full ->
              val title = addressTitle(first.address)
              full.removeSuffix(title).takeIf { it.isNotBlank() && it != full }?.let { Text(it, fontSize = 13.sp, color = inkSoft()) }
            }
            Text(
                "收件人：" + parcels.joinToString("、") { it.name.ifBlank { "未填姓名" } },
                fontSize = 14.sp,
                color = inkSoft())
            Row(verticalAlignment = Alignment.CenterVertically) {
              CIcon(Ic.Locate, null, size = 16.dp, tint = tone)
              Text(" $distText", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = tone)
            }
          }

      // ---------- 签收方式 ----------
      Text("签收方式", fontSize = 14.sp, color = inkSoft())
      SIGN_TYPES.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          row.forEach { t ->
            val (icon, short) = signIcon(t)
            ChoiceChip(icon, short, selected = t == type, onClick = { type = t }, modifier = Modifier.weight(1f).semantics { contentDescription = t })
          }
          if (row.size == 1) Spacer(Modifier.weight(1f))
        }
      }
      type?.let { t ->
        noteHint(t).takeIf { it.isNotBlank() }?.let { hint ->
          TextField(note, { note = it }, label = hint, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
      }

      // ---------- 确认核对 ----------
      CheckRow("我已核对，送达地址与面单一致", checked, onToggle = { checked = !checked })

      // ---------- 拍照签收 ----------
      val ready = type != null && checked
      PrimaryButton(
          "拍照签收",
          onClick = { type?.let { onTakePhoto(it, note) } },
          modifier = Modifier.fillMaxWidth(),
          icon = Ic.Camera,
          color = StopGreen,
          enabled = ready,
          disabledText = if (type == null) "先选签收方式" else "先确认地址一致")
      Text("签收需要拍照留证：本人签收拍包裹交到收件人手里，代收、放置拍包裹放的位置。", fontSize = 12.sp, color = inkSoft())
      TextButton(text = "取消", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
      Spacer(Modifier.width(1.dp))
    }
    }
  }
}
