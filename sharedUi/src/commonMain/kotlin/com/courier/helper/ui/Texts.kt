package com.courier.helper.ui

/** 列表标题：去掉省市前缀，突出街道门牌 */
fun addressTitle(raw: String): String {
  val address = com.courier.helper.logic.AddressParser.collapseRepeats(raw)
  val cut = Regex("^(.{2,8}?(省|自治区))?(.{2,8}?市)?(.{1,6}?(区|县|旗))?").find(address)?.value.orEmpty()
  val rest = address.removePrefix(cut)
  return if (rest.length >= 4) rest else address
}
