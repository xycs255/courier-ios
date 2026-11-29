package com.courier.helper.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.Ic
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 登记页输入框（样稿 ㉖）：标题常驻在框内上方，填了内容也看得出这一栏是什么。
 * 正在填：主色粗边；出错：红边 + 下面红字写原因；[hint] 只在没填时显示。
 */
@Composable
fun LabeledField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    optional: Boolean = false,
    error: String? = null,
    /** 正在输入时也显示 [error]；默认离开这一栏后才提示，免得边打字边报错 */
    errorWhileTyping: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    /** 刚被自动填入（点照片文字）：底色闪一下主色，代替只看 toast */
    highlight: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
  val source = remember { MutableInteractionSource() }
  val focused by source.collectIsFocusedAsState()
  @Suppress("NAME_SHADOWING") val error = error?.takeIf { !focused || errorWhileTyping }
  val primary = MiuixTheme.colorScheme.primary
  val danger = toneInk(Tone.DANGER)
  val o = outdoor()
  val idleLine = if (o) Color(0xFF4A505A) else if (isDark()) Color(0xFF3A4048) else Color(0xFFD5D9E0)
  val lineColor by animateColorAsState(
      when {
        error != null -> danger
        focused -> primary
        else -> idleLine
      },
      Motion.standard(),
      label = "fieldLine")
  val lineWidth by animateDpAsState(if (focused || error != null || o) 2.dp else 1.dp, Motion.standard(), label = "fieldWidth")
  val labelColor = when {
    error != null -> danger
    focused -> primary
    else -> inkSoft()
  }
  // 深色模式聚焦时不变成纯黑（以前像个黑洞），只靠边框表示焦点
  val base = when {
    o -> MiuixTheme.colorScheme.surface
    isDark() -> Color(0xFF22262C)
    focused -> MiuixTheme.colorScheme.surface
    else -> Color(0xFFF4F5F7)
  }
  val fill by animateColorAsState(if (highlight) androidx.compose.ui.graphics.lerp(base, primary, 0.18f) else base, Motion.standard(), label = "fieldFill")
  val shape = RoundedCornerShape(14.dp)
  Column(modifier) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        minLines = minLines,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = source,
        cursorBrush = SolidColor(primary),
        textStyle = TextStyle(fontSize = 17.sp, color = MiuixTheme.colorScheme.onSurface, lineHeight = 24.sp),
        modifier =
            Modifier.fillMaxWidth().semantics {
              contentDescription = label
              if (error != null) error(error)
            },
        decorationBox = { inner ->
          Row(
              Modifier.fillMaxWidth()
                  .heightIn(min = if (minLines > 1) 72.dp else 60.dp)
                  .clip(shape)
                  .background(fill)
                  .border(lineWidth, lineColor, shape)
                  .padding(start = 14.dp, end = if (trailing != null) 4.dp else 14.dp, top = 8.dp, bottom = 8.dp),
              verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Row {
                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = labelColor)
                    if (optional) Text("（选填）", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                  }
                  Box {
                    if (value.isEmpty() && hint != null) Text(hint, fontSize = 16.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = if (singleLine) 1 else 2)
                    inner()
                  }
                }
                trailing?.invoke()
              }
        })
    if (error != null) {
      Row(Modifier.padding(start = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        CIcon(Ic.Exception, null, size = 14.dp, tint = danger)
        Text(" $error", fontSize = 13.sp, color = danger, fontWeight = if (o) FontWeight.Bold else FontWeight.Normal)
      }
    }
  }
}
