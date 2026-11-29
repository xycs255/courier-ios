package com.courier.helper.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.Ic
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

// ---------- 卡片里的行（共用）：放在 section { } 里，行间用 [ThinDivider] ----------

/** 按下时整行变浅灰（和「我的」页的设置行一致） */
@Composable
private fun Modifier.rowPress(role: Role, onClick: (() -> Unit)?): Modifier {
  if (onClick == null) return this
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val bg by animateColorAsState(if (pressed) softFill() else Color.Transparent, Motion.standard(), label = "rowPress")
  return this.background(bg).clickable(interactionSource = source, indication = null, role = role, onClick = onClick)
}

/**
 * 一行：左边名称，右边值。[onCopy] 不为空时点整行复制，右边带一个复制小图标（以前可复制的行看不出来能点）。
 * [mono] 数字 / 代码用等宽字。
 */
@Composable
fun ValueRow(label: String, value: String, sub: String? = null, mono: Boolean = false, onCopy: (() -> Unit)? = null) {
  Row(
      Modifier.fillMaxWidth().heightIn(min = 52.dp).rowPress(Role.Button, onCopy).padding(horizontal = 16.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.padding(end = 12.dp)) {
          Text(label, fontSize = 15.sp, color = inkSoft())
          if (sub != null) Text(sub, fontSize = 12.sp, color = inkSoft())
        }
        Text(
            value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else null,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f))
        if (onCopy != null) CIcon(Ic.Copy, null, size = 15.dp, tint = inkSoft(), modifier = Modifier.padding(start = 8.dp))
      }
}

/**
 * 可点的一行 + 右箭头：标题 + 说明；[valueStyle] 时左边是名称、右边是主色的值（像链接）；
 * [trailing] 右侧灰色数字（如网点数）。
 */
@Composable
fun LinkRow(title: String, summary: String?, color: Color? = null, valueStyle: Boolean = false, trailing: String? = null, onClick: () -> Unit) {
  Row(
      Modifier.fillMaxWidth().heightIn(min = 52.dp).rowPress(Role.Button, onClick).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically) {
        if (valueStyle && summary != null) {
          Text(title, fontSize = 15.sp, color = inkSoft(), modifier = Modifier.padding(end = 12.dp))
          Text(summary, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = brand(), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        } else {
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = color ?: ink())
            if (summary != null) Text(summary, fontSize = 13.sp, color = inkSoft(), maxLines = 2, overflow = TextOverflow.Ellipsis)
          }
          if (trailing != null) Text(trailing, fontSize = 15.sp, fontFamily = FontFamily.Monospace, color = inkSoft(), modifier = Modifier.padding(horizontal = 6.dp))
        }
        CIcon(Ic.Chevron, null, size = 16.dp, tint = inkSoft(), modifier = Modifier.padding(start = 4.dp))
      }
}

/** 行间细分隔线，从 [start] 开始画（和文字左边对齐） */
@Composable
fun ThinDivider(start: Dp = 16.dp) {
  Box(Modifier.padding(start = start).fillMaxWidth().height(0.5.dp).background(MiuixTheme.colorScheme.dividerLine))
}

/** 居中的灰色说明（空状态、页脚） */
@Composable
fun Hint(text: String) {
  Text(text, fontSize = 13.sp, color = inkSoft(), lineHeight = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp))
}
