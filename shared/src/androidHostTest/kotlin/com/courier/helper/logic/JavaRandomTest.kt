package com.courier.helper.logic

import kotlin.test.Test
import kotlin.test.assertEquals

/** 共用代码里的随机数要和 java.util.Random 一模一样（路线规划的结果不因换平台、升级而变） */
class JavaRandomTest {
  @Test
  fun sameAsJava() {
    for (seed in listOf(42L, 0L, -7L, 123456789L)) {
      val a = JavaRandom(seed)
      val b = java.util.Random(seed)
      repeat(2000) { i ->
        val bound = 1 + (i * 37) % 97 + if (i % 5 == 0) 64 else 0
        assertEquals(b.nextInt(bound), a.nextInt(bound))
      }
      val list = (1 until 30).toList()
      assertEquals(list.shuffled(java.util.Random(seed)), JavaRandom(seed).shuffled(list))
    }
  }
}
