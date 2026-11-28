package com.courier.helper.recognize

/** 云端识别服务商（每个快递员用自己申请的 Key） */
enum class CloudProvider(val label: String) {
  OFF("关闭（只用本机识别）"),
  BAIDU("百度智能云"),
  TENCENT("腾讯云"),
}

/** access_token 的存取（存在 APP 私有设置里，过期前重复使用） */
interface TokenStore {
  var token: String
  var expiresAt: Long
}
