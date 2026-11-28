package com.courier.helper.logic

import com.courier.helper.data.CheckStatus
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class VerifierTest {
  private val gz = GeoPoint(23.128, 113.262)
  private val ok =
      VerifyInput(
          waybillNo = "SF0205791645307",
          name = "陈*梅",
          phone = "13812340125",
          address = "广东省广州市越秀区东风西路197号中国银行",
          point = gz,
          geoReliable = true,
          regeoCity = "广州市",
          regeoDistrict = "越秀区",
          cityHint = "广州",
      )

  private fun texts(i: VerifyInput) = Verifier.verify(i).map { it.text }

  @Test
  fun allGood() {
    assertEquals(emptyList<Issue>(), Verifier.verify(ok))
    assertEquals(CheckStatus.OK, Verifier.status(Verifier.verify(ok)))
  }

  @Test
  fun carrier() {
    assertEquals(Carrier.SF, Carrier.of("SF0205791645307"))
    assertEquals(Carrier.JD, Carrier.of("JD0162495536702-1-1-"))
    assertEquals(Carrier.OTHER, Carrier.of("773012345678901"))
    assertTrue(Carrier.looksLikeWaybill("773012345678901"))
  }

  @Test
  fun wrongLabelPhotographed() {
    val i = ok.copy(ocrLines = listOf("运单号SF 020 579 164 9999", "收 陈*梅/1*0125", "广东省广州市越秀区东风西路197号"))
    val issues = Verifier.verify(i)
    assertEquals(CheckStatus.ERROR, Verifier.status(issues))
    assertTrue(issues.first().text.contains("不一致"))
  }

  @Test
  fun jdPackageSuffixIsSameWaybill() {
    val i = ok.copy(waybillNo = "JD0162495536702-1-1", ocrLines = listOf("JD0162495536702", "广东佛山市禅城区石湾镇街道永联超市"), address = "广东佛山市禅城区石湾镇街道永联超市", regeoDistrict = "禅城区", regeoCity = "佛山市", cityHint = "")
    assertTrue(texts(i).none { it.contains("不一致") })
  }

  @Test
  fun districtMismatch() {
    val t = texts(ok.copy(regeoDistrict = "荔湾区"))
    assertTrue(t.any { it.contains("定位点在荔湾区") }, t.toString())
  }

  @Test
  fun outsideDefaultCity() {
    val t = texts(ok.copy(regeoCity = "佛山市", regeoDistrict = null, cityHint = "深圳"))
    assertTrue(t.any { it.contains("不在默认城市") }, t.toString())
  }

  @Test
  fun outlier() {
    val near = listOf(GeoPoint(23.13, 113.26), GeoPoint(23.12, 113.27), GeoPoint(23.125, 113.265), GeoPoint(23.131, 113.268))
    assertTrue(texts(ok.copy(otherPoints = near)).isEmpty())
    val far = ok.copy(point = GeoPoint(22.54, 114.05), regeoDistrict = null, regeoCity = null, otherPoints = near)
    assertTrue(texts(far).any { it.contains("公里") })
  }

  @Test
  fun missingInfo() {
    val t = texts(ok.copy(address = "越秀区", phone = "12345", point = null, regeoDistrict = null))
    assertTrue(t.any { it.contains("详细信息") }, t.toString())
    assertTrue(t.any { it.contains("电话号码格式") })
    assertTrue(t.any { it.contains("未定位") })
  }

  @Test
  fun maskedPhoneIsInfoOnly() {
    val issues = Verifier.verify(ok.copy(phone = "1*0125"))
    assertEquals(CheckStatus.OK, Verifier.status(issues))
    assertEquals(1, issues.size)
  }

  @Test
  fun encodeDecode() {
    val issues = listOf(Issue(Level.WARN, "a|b"), Issue(Level.INFO, "c"))
    assertEquals(issues, Verifier.decode(Verifier.encode(issues)))
  }

  @Test
  fun districtOf() {
    assertEquals("越秀区", Verifier.districtOf("广东省广州市越秀区东风西路"))
    assertEquals("禅城区", Verifier.districtOf("广东佛山市禅城区石湾镇"))
    assertEquals("西湖区", Verifier.districtOf("西湖区学院路77号"))
  }
}
