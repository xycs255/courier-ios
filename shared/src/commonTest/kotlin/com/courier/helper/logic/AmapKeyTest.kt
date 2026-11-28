package com.courier.helper.logic

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class AmapKeyTest {
  private val key = "0123456789abcdef0123456789ABCDEF"

  @Test
  fun qrRoundTrip() {
    assertEquals(key, AmapKey.fromQr(AmapKey.toQr(key)))
    // 直接是一串 Key 的二维码也认
    assertEquals(key, AmapKey.fromQr(" $key "))
    // 别的二维码不认
    assertNull(AmapKey.fromQr("https://example.com/abc"))
    assertNull(AmapKey.fromQr("courier-amap-key:123"))
  }

  @Test
  fun findKeyInForwardedText() {
    assertEquals(key, AmapKey.findIn("网点的高德 Key：$key，别外传"))
    assertNull(AmapKey.findIn("没有 Key"))
    // 更长的十六进制串不是 Key
    assertNull(AmapKey.findIn(key + "00"))
  }

  @Test
  fun explainSignatureMismatch() {
    val p = AmapKey.explain(1008)
    assertTrue(p.signature)
    assertTrue(p.title.contains("安装包对不上"))
    assertEquals("没联网，检测不了", AmapKey.explain(null).title)
    assertTrue(AmapKey.explain(1001).fix.contains("Android 平台"))
  }

  @Test
  fun computerNoteHasBothValues() {
    val t = AmapKey.computerNote("AA:BB", "com.courier.helper")
    assertTrue(t.contains("AA:BB") && t.contains("com.courier.helper") && t.contains("Android 平台"))
  }
}

class AmapKeyPlatformTest {
  @Test
  fun iosWording() {
    val ios = AmapKey.ios("com.courier.helper")
    val p = AmapKey.explain(1008, ios)
    assertTrue(p.fix.contains("「Bundle ID」改成下面这一项"), p.fix)
    assertTrue(AmapKey.explain(1001, ios).fix.contains("「iOS 平台」"))
    val note = AmapKey.computerNote(ios)
    assertTrue(note.contains("服务平台选「iOS 平台」") && note.contains("4. Bundle ID：com.courier.helper"), note)
  }

  @Test
  fun androidWordingUnchanged() {
    assertEquals(
        "在高德控制台把这个 Key 的「发布版安全码 SHA1」和「PackageName」改成下面这两项，保存后回来重新检测（不用换 Key）。",
        AmapKey.explain(1012).fix)
    assertEquals(
        """
        高德 Key 申请（网点派件助手）
        1. 电脑打开 https://console.amap.com/dev/key/app ，手机号登录
        2. 应用管理 → 我的应用 → 创建新应用（名称：网点派件助手）
        3. 在应用上点「添加 Key」，服务平台选「Android 平台」
        4. 发布版安全码 SHA1：AA:BB
           PackageName：com.courier.helper
        5. 提交后把生成的 Key 发回手机，粘贴到「我的 → 地图与定位」
        """.trimIndent(),
        AmapKey.computerNote("AA:BB", "com.courier.helper"))
  }
}
