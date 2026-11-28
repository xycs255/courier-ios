package com.courier.helper.logic

import kotlin.test.Test
import kotlin.test.assertEquals

/** fixed() 和 JVM 的 "%.Nf".format 结果一样（界面上的公里数、百分比在安卓、iOS 上显示一致） */
class FixedVsJvmTest {
  @Test
  fun sameAsStringFormat() {
    val r = java.util.Random(1)
    repeat(20_000) {
      val x = (r.nextDouble() - 0.3) * 10.0.pow(r.nextInt(5))
      for (d in 0..2) assertEquals(String.format(java.util.Locale.ROOT, "%.${d}f", x), fixed(x, d), "$x / $d")
    }
  }

  private fun Double.pow(n: Int) = Math.pow(this, n.toDouble())
}
