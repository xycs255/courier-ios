package com.courier.helper.logic

import com.courier.helper.logic.AddressBook.Entry
import com.courier.helper.logic.AddressBook.Kind
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test

class AddressBookTest {
  private val book =
      listOf(
          Entry("广东省广州市番禺区南村镇万博中心B座1806", 3),
          Entry("广东省广州市番禺区南村镇万博中心B座1807"),
          Entry("广东省广州市天河区猎德大道48号保利中心B1层快递柜", 2),
          Entry("广东省广州市天河区天河北路561号二层", 5),
          Entry("广东省广州市越秀区东风西路197号中国银行广东省分行交易银行部"),
      )

  @Test fun exact() = assertEquals(Kind.EXACT, AddressBook.match("广东省广州市天河区天河北路561号二层", book)?.kind)

  @Test fun spacesAndFullwidthAreIgnored() =
      assertEquals(Kind.EXACT, AddressBook.match("广东省广州市天河区 天河北路５６１号二层", book)?.kind)

  @Test
  fun lookalikeCharsAreFixed() {
    // B 认成 8：只差形近字，自动纠正
    val m = AddressBook.match("广东省广州市天河区猎德大道48号保利中心81层快递柜", book)!!
    assertEquals(Kind.FIX, m.kind)
    assertEquals("广东省广州市天河区猎德大道48号保利中心B1层快递柜", m.address)
    // 禺→禹、1→l、杂点
    assertEquals(Kind.FIX, AddressBook.match("广东省广州市天河区天河北路56l号二层", book)?.kind)
    assertEquals(Kind.FIX, AddressBook.match("广东省广州市天河区天河北路561号-二层", book)?.kind)
  }

  @Test
  fun neighbourIsNotForcedWhenRealDigitDiffers() {
    // 1808 库里没有：和 1806、1807 都差一个实际数字 → 只提示，不自动改
    val m = AddressBook.match("广东省广州市番禺区南村镇万博中心B座1808", book)!!
    assertEquals(Kind.SIMILAR, m.kind)
  }

  @Test
  fun garbledCharSuggests() {
    // 「心」认成「△」、B 认成 8：有一处实际不同 → 提示
    val m = AddressBook.match("广东省广州市番禺区南村镇万博中△8座1806", book)!!
    assertEquals(Kind.SIMILAR, m.kind)
    assertEquals("广东省广州市番禺区南村镇万博中心B座1806", m.address)
  }

  @Test
  fun truncatedAddressSuggestsCompletion() {
    val m = AddressBook.match("广东省广州市越秀区东风西路197号中国银行", book)!!
    assertEquals(Kind.COMPLETE, m.kind)
  }

  @Test
  fun unrelatedAddressHasNoMatch() {
    assertNull(AddressBook.match("广东省深圳市南山区粤海街道科苑路15号10栋501室", book))
    assertNull(AddressBook.match("天河", book))
  }
}
