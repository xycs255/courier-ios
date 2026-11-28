package com.courier.helper.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import okio.Buffer

class ZipTest {
  @Test
  fun roundTrip() {
    val big = ByteArray(200_000) { (it * 31 % 256).toByte() }
    val out = Buffer()
    Zip.Writer(out).use { z ->
      z.add("parcels.json", """{"format":1,"parcels":[{"name":"张三"}]}""".encodeToByteArray())
      z.add("photos/a.jpg", big)
      z.add("photos/空.jpg", ByteArray(0))
    }
    val bytes = out.readByteArray()
    assertTrue(Zip.isZip(bytes))
    val entries = Zip.read(bytes)
    assertEquals(listOf("parcels.json", "photos/a.jpg", "photos/空.jpg"), entries.map { it.name })
    assertTrue(entries[0].data.decodeToString().contains("张三"))
    assertTrue(entries[1].data.contentEquals(big))
    assertEquals(0, entries[2].data.size)
    // 只解需要的
    assertEquals(listOf("parcels.json"), Zip.read(bytes) { it == "parcels.json" }.map { it.name })
  }

  @Test
  fun crcMatchesKnownValue() {
    // 「123456789」的 CRC-32 是 0xCBF43926（标准测试值）
    assertEquals(0xCBF43926.toInt(), Crc32.of("123456789".encodeToByteArray()))
  }

  @Test
  fun rejectsGarbage() {
    assertFailsWith<IllegalArgumentException> { Zip.read("not a zip".encodeToByteArray()) }
  }
}
