package com.courier.helper.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import okio.Buffer

/** 共用的 zip 和安卓 java.util.zip 打的包互相能读（安卓导出的备份 iOS 能恢复，反过来也行） */
class ZipVsJvmTest {
  private val photo = ByteArray(50_000) { (it * 7 % 256).toByte() }

  @Test
  fun jvmReadsOurs() {
    val out = Buffer()
    Zip.Writer(out).use { z ->
      z.add("parcels.json", "{\"a\":\"中文\"}".encodeToByteArray())
      z.add("photos/x.jpg", photo)
    }
    val got = mutableMapOf<String, ByteArray>()
    ZipInputStream(ByteArrayInputStream(out.readByteArray())).use { zip ->
      while (true) {
        val e = zip.nextEntry ?: break
        got[e.name] = zip.readBytes()
      }
    }
    assertEquals("{\"a\":\"中文\"}", got["parcels.json"]!!.decodeToString())
    assertTrue(got["photos/x.jpg"]!!.contentEquals(photo))
  }

  @Test
  fun weReadJvms() {
    val bos = ByteArrayOutputStream()
    ZipOutputStream(bos).use { zip ->
      zip.putNextEntry(ZipEntry("parcels.json"))
      zip.write("{\"a\":\"中文\"}".encodeToByteArray())
      zip.closeEntry()
      zip.putNextEntry(ZipEntry("photos/x.jpg"))
      zip.write(photo)
      zip.closeEntry()
    }
    val e = Zip.read(bos.toByteArray()).associate { it.name to it.data }
    assertEquals("{\"a\":\"中文\"}", e["parcels.json"]!!.decodeToString())
    assertTrue(e["photos/x.jpg"]!!.contentEquals(photo))
  }

  @Test
  fun crcMatchesJvm() {
    val c = java.util.zip.CRC32().apply { update(photo) }
    assertEquals(c.value.toInt(), Crc32.of(photo))
  }
}
