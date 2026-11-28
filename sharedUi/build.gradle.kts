// 安卓、iOS 共用的界面（Compose Multiplatform + miuix）：主题、语义色、图标、按钮、页面
plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.kmp.library)
  alias(libs.plugins.kotlin.compose)
}

kotlin {
  android {
    namespace = "com.courier.helper.sharedui"
    compileSdk = 37
    minSdk = 26
    withHostTest {}
  }
  // iOS：打成静态 framework，给 iosApp（Xcode 工程）用；Swift 里 import SharedUi
  listOf(iosArm64(), iosSimulatorArm64()).forEach {
    it.binaries.framework {
      baseName = "SharedUi"
      isStatic = true
    }
  }

  sourceSets {
    commonMain.dependencies {
      api(project(":shared"))
      api(libs.cmp.runtime)
      api(libs.cmp.foundation)
      api(libs.cmp.ui)
      api(libs.cmp.animation)
      api(libs.cmp.ui.backhandler)
      api(libs.jb.lifecycle.runtime.compose)
      api(libs.jb.lifecycle.viewmodel.compose)
      api(libs.jb.lifecycle.viewmodel.savedstate)
      api(libs.jb.navigation.compose)
      api(libs.miuix.kmp.ui)
      api(libs.miuix.kmp.preference)
      api(libs.miuix.kmp.blur)
      api(libs.miuix.kmp.glass)
    }
    androidMain.dependencies { implementation(libs.zxing.core) }
    commonTest.dependencies { implementation(kotlin("test")) }
  }
}
