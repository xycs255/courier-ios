// 安卓、iOS 共用的代码：地址解析、路线规划、天气、扫码对准、OCR 后处理、数据库等（不依赖界面）
plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.kmp.library)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.androidx.room)
}

kotlin {
  android {
    namespace = "com.courier.helper.shared"
    compileSdk = 37
    minSdk = 26
    // 电脑上跑的测试（commonTest + androidHostTest）
    withHostTest {}
  }
  iosArm64()
  iosSimulatorArm64()

  sourceSets {
    commonMain.dependencies {
      api(libs.kotlinx.datetime)
      api(libs.kotlinx.coroutines.core)
      api(libs.androidx.room.runtime)
      api(libs.okio)
      api(libs.kotlinx.serialization.json)
    }
    androidMain.dependencies { implementation(libs.androidx.room.ktx) }
    iosMain.dependencies { implementation(libs.androidx.sqlite.bundled) }
    commonTest.dependencies { implementation(kotlin("test")) }
  }
}

// 数据库代码生成：每个平台各跑一次
dependencies {
  add("kspAndroid", libs.androidx.room.compiler)
  add("kspIosArm64", libs.androidx.room.compiler)
  add("kspIosSimulatorArm64", libs.androidx.room.compiler)
}

// 导出数据库结构（shared/schemas），每次改表结构都能在代码评审里看到差异，并用于迁移测试
room { schemaDirectory("$projectDir/schemas") }

// 测试失败时打印完整的异常和原因（CI 上看不到 HTML 报告时也能定位）
tasks.withType<AbstractTestTask>().configureEach {
  testLogging {
    events("failed")
    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    showCauses = true
    showStackTraces = true
  }
}
