package com.courier.helper.logic

/**
 * 高德 Key 的填写、分享和检测结果说明（样稿 ㊷–㊺）。
 * 一个网点申请一次：同一个安装包签名一样，大家可以共用同一个 Key。
 */
object AmapKey {
  /** 「分享给同事」二维码里的内容前缀（避免扫到别的二维码误填） */
  private const val QR_PREFIX = "courier-amap-key:"

  /** 高德控制台：应用管理 → 我的应用 */
  const val CONSOLE_URL = "https://console.amap.com/dev/key/app"

  private val KEY = Regex("^[0-9a-fA-F]{32}$")

  fun toQr(key: String): String = QR_PREFIX + key.trim()

  /** 从扫到的二维码里取 Key：本 APP 分享的码，或者直接就是一串 Key */
  fun fromQr(raw: String): String? {
    val v = raw.trim()
    val k = if (v.startsWith(QR_PREFIX)) v.removePrefix(QR_PREFIX).trim() else v
    return k.takeIf { looksValid(it) }
  }

  /** 高德 Key 是 32 位十六进制 */
  fun looksValid(key: String): Boolean = KEY.matches(key.trim())

  /** 从剪贴板里的一段文字里找 Key（微信转发时常带着别的字） */
  fun findIn(text: String): String? = Regex("(?<![0-9a-fA-F])[0-9a-fA-F]{32}(?![0-9a-fA-F])").find(text)?.value

  /**
   * 高德 Key 绑定的平台和 APP 身份：安卓绑定签名 SHA1 + 包名，iOS 绑定 Bundle ID。
   * [ids] 是申请时要填的项（名称 → 这台手机上的值）。
   */
  data class KeyPlatform(val name: String, val ids: List<Pair<String, String>>) {
    /** 「「发布版安全码 SHA1」和「PackageName」」 */
    val idLabels: String get() = ids.joinToString("和") { "「${it.first}」" }

    /** 「这两项」/「这一项」 */
    val idCount: String get() = if (ids.size == 1) "这一项" else "这${listOf("零", "一", "两", "三")[ids.size.coerceAtMost(3)]}项"
  }

  /** 安卓：签名 SHA1 + 包名 */
  fun android(sha1: String, packageName: String) = KeyPlatform("Android 平台", listOf("发布版安全码 SHA1" to sha1, "PackageName" to packageName))

  /** iOS：Bundle ID */
  fun ios(bundleId: String) = KeyPlatform("iOS 平台", listOf("Bundle ID" to bundleId))

  /** 检测没通过的原因：[title] 一句话，[fix] 怎么改；[signature] 为 true 时要去高德控制台核对 APP 身份（SHA1 和包名 / Bundle ID） */
  data class Problem(val title: String, val fix: String, val signature: Boolean = false, val code: Int? = null)

  /** 按高德返回的错误码说清楚哪里不对 */
  fun explain(code: Int?, platform: KeyPlatform = android("", "")): Problem =
      when (code) {
        1008, 1012 ->
            Problem("Key 和这台手机的安装包对不上（错误 $code）", "在高德控制台把这个 Key 的${platform.idLabels}改成下面${platform.idCount}，保存后回来重新检测（不用换 Key）。", signature = true, code = code)
        1001, 1002 -> Problem("Key 不对（错误 $code）", "可能复制少了几位，或者申请时服务平台选成了「Web 服务」。请重新复制，或按教程申请一个「${platform.name}」的 Key。", signature = true, code = code)
        1013, 1903 -> Problem("这个 Key 被停用了，或者没有开通需要的服务（错误 $code）", "到高德控制台看看这个 Key 的状态，或者重新申请一个。", code = code)
        1007, 1810 -> Problem("今天的调用次数用完了（错误 $code）", "明天会自动恢复；件特别多时可以到高德控制台申请提额。", code = code)
        1802, 1806, 1902 -> Problem("没联网，检测不了", "连上网络后点「重新检测」。", code = code)
        null -> Problem("没联网，检测不了", "连上网络后点「重新检测」。")
        else -> Problem("地图服务出错（错误 $code）", "稍后重新检测；一直不行的话按教程检查 Key 的设置。", code = code)
      }

  /** 「发到电脑」：申请时要填的项 + 步骤，用微信发给自己 */
  fun computerNote(platform: KeyPlatform): String =
      (listOf(
              "高德 Key 申请（网点派件助手）",
              "1. 电脑打开 $CONSOLE_URL ，手机号登录",
              "2. 应用管理 → 我的应用 → 创建新应用（名称：网点派件助手）",
              "3. 在应用上点「添加 Key」，服务平台选「${platform.name}」",
          ) +
              platform.ids.mapIndexed { i, (k, v) -> (if (i == 0) "4. " else "   ") + "$k：$v" } +
              "5. 提交后把生成的 Key 发回手机，粘贴到「我的 → 地图与定位」")
          .joinToString("\n")

  /** 安卓版的写法（保留旧接口） */
  fun computerNote(sha1: String, pkg: String): String = computerNote(android(sha1, pkg))
}
