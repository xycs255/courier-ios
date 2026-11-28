// iOS 版（和安卓版共用的 Kotlin Multiplatform 代码）
plugins {
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.kotlin.multiplatform) apply false
  alias(libs.plugins.android.kmp.library) apply false
  alias(libs.plugins.androidx.room) apply false
}
