package com.courier.helper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.Ic
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首页：手机上就是清单；折叠屏展开、平板上清单在左、详情在右（样稿 ㉘ ㉚）。
 * 点清单只换右栏，不跳页。
 */
@Composable
fun HomeScreen(nav: NavController, entry: NavBackStackEntry) {
  val wc = widthClass()
  // 首页水印：盖在整页上，只画不拦截点击
  if (wc == WidthClass.COMPACT) {
    Box(Modifier.fillMaxSize().watermark()) { ListScreen(nav) }
    return
  }
  var selected by rememberSaveable { mutableLongStateOf(0L) }
  Row(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background).watermark()) {
    // 清单栏宽度：折叠屏 330dp，平板 360dp
    PaneWidthScope(Modifier.width(if (wc == WidthClass.EXPANDED) 360.dp else 330.dp).fillMaxHeight()) {
      ListScreen(nav, selectedId = selected, onOpen = { selected = it })
    }
    Box(Modifier.width(1.dp).fillMaxHeight().background(MiuixTheme.colorScheme.dividerLine))
    PaneWidthScope(Modifier.weight(1f).fillMaxHeight()) {
      val id = selected
      if (id == 0L) {
        EmptyDetail()
      } else {
        // 换件时整块重建：地图视野、签收状态、展开状态都按新的一件来
        key(id) { DetailScreen(nav, entry, id, pane = DetailPane(onOpen = { selected = it }, onClose = { selected = 0L })) }
      }
    }
  }
}

@Composable
private fun EmptyDetail() {
  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    CIcon(Ic.Parcel, null, size = 48.dp, tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    Text("在左边选一件查看详情", fontSize = 16.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
  }
}
