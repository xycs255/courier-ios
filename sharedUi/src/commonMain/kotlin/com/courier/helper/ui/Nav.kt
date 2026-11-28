package com.courier.helper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController

// ---------- 安全导航 ----------

/**
 * 只在本页仍是栈顶时才返回 / 回传结果 / 跳转。
 * 页面退出动画约 0.7 秒，期间旧页面仍可点击；不加判断时连点两下会把上一页也退掉，
 * 或把结果传给错误的页面。
 */
class SafeNav(private val nav: NavController, private val entry: androidx.navigation.NavBackStackEntry?) {
  val isCurrent: Boolean
    get() = entry == null || nav.currentBackStackEntry?.id == entry.id

  fun back() {
    if (isCurrent) nav.popBackStack()
  }

  /** 把结果写给上一页并返回 */
  fun backWithResult(vararg results: Pair<String, Any?>) {
    if (!isCurrent) return
    nav.previousBackStackEntry?.savedStateHandle?.let { h -> results.forEach { (k, v) -> h[k] = v } }
    nav.popBackStack()
  }

  fun navigate(route: String, builder: androidx.navigation.NavOptionsBuilder.() -> Unit = {}) {
    if (isCurrent) nav.navigate(route, builder)
  }

  /** 一路退回到指定页面（如首页） */
  fun backTo(route: String) {
    if (isCurrent && !nav.popBackStack(route, inclusive = false)) nav.popBackStack()
  }
}

@Composable
fun rememberSafeNav(nav: NavController): SafeNav {
  val entry = LocalLifecycleOwner.current as? androidx.navigation.NavBackStackEntry
  return remember(nav, entry) { SafeNav(nav, entry) }
}
