package com.courier.helper.logic

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test

class FieldCheckTest {
  @Test
  fun phone() {
    assertNull(FieldCheck.phone(""))
    assertNull(FieldCheck.phone("13812340125"))
    assertNull(FieldCheck.phone("138****0125"))
    assertNull(FieldCheck.phone("13812340125-1234"))
    assertNull(FieldCheck.phone("020-12345678"))
    assertNull(FieldCheck.phone("02012345678"))
    assertEquals("手机号少了 1 位（应为 11 位）", FieldCheck.phone("1381234012"))
    assertEquals("手机号多了 1 位（应为 11 位）", FieldCheck.phone("138123401255"))
    assertEquals("座机号位数不对（区号 + 7–8 位号码）", FieldCheck.phone("0201234"))
  }

  @Test
  fun missing() {
    assertEquals(listOf("运单号", "详细地址"), FieldCheck.missing("", " "))
    assertEquals(emptyList<String>(), FieldCheck.missing("SF1", "某路1号"))
  }
}
