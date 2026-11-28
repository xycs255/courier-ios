package com.courier.helper.ui

/** 主题模式 */
enum class ThemeMode(val label: String) {
  SYSTEM("跟随系统"),
  LIGHT("浅色"),
  DARK("深色"),
}

/**
 * 界面外观设置（「我的 → 主题设置」），全 APP 共用。
 * 模糊、液态玻璃依赖 Android 13 的 RuntimeShader，低版本自动退回不透明样式。
 */
data class UiSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** 顶栏、底栏背景模糊 */
    val blur: Boolean = true,
    /** 首页底栏悬浮（圆角胶囊，四周留空） */
    val floatingBar: Boolean = true,
    /** 悬浮底栏用液态玻璃 */
    val liquidGlass: Boolean = true,
    /** 系统预测性返回手势（Android 14+） */
    val predictiveBack: Boolean = true,
    /** 从屏幕左边缘横移返回上一页 */
    val swipeBack: Boolean = true,
    /** 界面缩放（显示密度倍数） */
    val uiScale: Float = 1f,
    /** 户外高对比：强光下用。固定浅色、字放大 15%、文字纯黑、状态标签实色底、按钮加黑边 */
    val outdoor: Boolean = false,
    /** 首页顶部显示天气和派件提示（样稿 ㊻–㊿） */
    val weather: Boolean = true,
    /** 天气背景动起来（系统移除动画、省电模式时总是静止） */
    val weatherMotion: Boolean = true,
) {
  companion object {
    const val MIN_SCALE = 0.8f
    const val MAX_SCALE = 1.1f

    fun normalizeScale(v: Float): Float = if (v.isFinite()) v.coerceIn(MIN_SCALE, MAX_SCALE) else 1f
  }
}
