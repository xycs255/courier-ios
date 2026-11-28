package com.courier.helper.logic

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * 保留 [decimals] 位小数（四舍五入），等同于 JVM 上的 "%.Nf".format(x)；安卓、iOS 结果一样。
 */
fun fixed(x: Double, decimals: Int): String {
  val f = 10.0.pow(decimals)
  val n = (abs(x) * f).roundToLong()
  // 和 JVM 一样：负数四舍五入成 0 也保留负号（-0.2 → "-0"）
  val sign = if (x < 0) "-" else ""
  if (decimals == 0) return "$sign$n"
  val whole = n / f.toLong()
  val frac = (n % f.toLong()).toString().padStart(decimals, '0')
  return "$sign$whole.$frac"
}
