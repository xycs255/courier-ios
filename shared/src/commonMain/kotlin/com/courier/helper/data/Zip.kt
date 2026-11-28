package com.courier.helper.data

import okio.Buffer
import okio.BufferedSink
import okio.ByteString
import okio.Deflater
import okio.DeflaterSink
import okio.Inflater
import okio.InflaterSource
import okio.buffer
import okio.use

/**
 * 最简单的 zip 读写（安卓、iOS 共用）：备份文件只有 parcels.json 和 photos/ 下的照片，
 * 用标准的「压缩（deflate）」格式，和安卓 java.util.zip 打的包互相能读。
 * 不支持加密、分卷和 zip64（备份不会超过 4GB）。
 */
object Zip {
  private const val LOCAL = 0x04034b50
  private const val CENTRAL = 0x02014b50
  private const val END = 0x06054b50
  private const val STORED = 0
  private const val DEFLATED = 8
  /** 文件名用 UTF-8（中文文件名） */
  private const val FLAG_UTF8 = 0x0800

  class Entry(val name: String, val data: ByteArray)

  /** 打包：逐个写入，最后写目录 */
  class Writer(private val sink: BufferedSink) : AutoCloseable {
    private class Written(val name: ByteString, val crc: Int, val compressed: Long, val size: Long, val offset: Long)

    private val written = mutableListOf<Written>()
    private var offset = 0L

    fun add(name: String, data: ByteArray) {
      val nameBytes = name.encodeToByteArrayUtf8()
      val crc = Crc32.of(data)
      val packed = Buffer()
      DeflaterSink(packed, Deflater(6, true)).use { it.write(Buffer().write(data), data.size.toLong()) }
      val compressed = packed.size
      sink.writeIntLe(LOCAL)
      sink.writeShortLe(20) // 需要的版本 2.0
      sink.writeShortLe(FLAG_UTF8)
      sink.writeShortLe(DEFLATED)
      sink.writeShortLe(0) // 时间
      sink.writeShortLe(0x21) // 日期 1980-01-01
      sink.writeIntLe(crc)
      sink.writeIntLe(compressed.toInt())
      sink.writeIntLe(data.size)
      sink.writeShortLe(nameBytes.size)
      sink.writeShortLe(0)
      sink.write(nameBytes)
      sink.writeAll(packed)
      written += Written(nameBytes, crc, compressed, data.size.toLong(), offset)
      offset += 30 + nameBytes.size + compressed
    }

    override fun close() {
      val dirStart = offset
      var dirSize = 0L
      for (w in written) {
        sink.writeIntLe(CENTRAL)
        sink.writeShortLe(20)
        sink.writeShortLe(20)
        sink.writeShortLe(FLAG_UTF8)
        sink.writeShortLe(DEFLATED)
        sink.writeShortLe(0)
        sink.writeShortLe(0x21)
        sink.writeIntLe(w.crc)
        sink.writeIntLe(w.compressed.toInt())
        sink.writeIntLe(w.size.toInt())
        sink.writeShortLe(w.name.size)
        sink.writeShortLe(0) // 附加字段
        sink.writeShortLe(0) // 注释
        sink.writeShortLe(0) // 磁盘号
        sink.writeShortLe(0) // 内部属性
        sink.writeIntLe(0) // 外部属性
        sink.writeIntLe(w.offset.toInt())
        sink.write(w.name)
        dirSize += 46 + w.name.size
      }
      sink.writeIntLe(END)
      sink.writeShortLe(0)
      sink.writeShortLe(0)
      sink.writeShortLe(written.size)
      sink.writeShortLe(written.size)
      sink.writeIntLe(dirSize.toInt())
      sink.writeIntLe(dirStart.toInt())
      sink.writeShortLe(0)
      sink.flush()
      sink.close()
    }
  }

  /**
   * 解包：读出整个文件后按末尾的目录找每个文件（安卓打包时数据长度写在数据后面，只能靠目录）。
   * [accept] 按文件名决定要不要解出来（不要的跳过，省内存）。
   */
  fun read(bytes: ByteArray, accept: (String) -> Boolean = { true }): List<Entry> {
    val end = findEnd(bytes) ?: throw IllegalArgumentException("不是 zip 文件")
    val count = u16(bytes, end + 10)
    var p = u32(bytes, end + 16).toInt()
    val out = mutableListOf<Entry>()
    repeat(count) {
      require(i32(bytes, p) == CENTRAL) { "zip 目录损坏" }
      val method = u16(bytes, p + 10)
      val crc = i32(bytes, p + 16)
      val compressed = u32(bytes, p + 20).toInt()
      val size = u32(bytes, p + 24).toInt()
      val nameLen = u16(bytes, p + 28)
      val extraLen = u16(bytes, p + 30)
      val commentLen = u16(bytes, p + 32)
      val localOffset = u32(bytes, p + 42).toInt()
      val name = bytes.copyOfRange(p + 46, p + 46 + nameLen).decodeToString()
      p += 46 + nameLen + extraLen + commentLen
      if (name.endsWith("/") || !accept(name)) return@repeat
      require(i32(bytes, localOffset) == LOCAL) { "zip 文件头损坏" }
      val dataStart = localOffset + 30 + u16(bytes, localOffset + 26) + u16(bytes, localOffset + 28)
      val raw = bytes.copyOfRange(dataStart, dataStart + compressed)
      val data =
          when (method) {
            STORED -> raw
            DEFLATED -> InflaterSource(Buffer().write(raw), Inflater(true)).buffer().use { it.readByteArray() }
            else -> throw IllegalArgumentException("不支持的压缩方式 $method")
          }
      require(data.size == size && Crc32.of(data) == crc) { "zip 里的 $name 已损坏" }
      out += Entry(name, data)
    }
    return out
  }

  /** 文件开头是不是 zip（PK） */
  fun isZip(head: ByteArray): Boolean = head.size >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()

  private fun findEnd(b: ByteArray): Int? {
    // 末尾目录记录 22 字节 + 最多 65535 字节注释
    val min = maxOf(0, b.size - 22 - 65_535)
    for (i in b.size - 22 downTo min) if (i32(b, i) == END) return i
    return null
  }

  private fun u16(b: ByteArray, i: Int) = (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8)

  private fun i32(b: ByteArray, i: Int) = u16(b, i) or (u16(b, i + 2) shl 16)

  private fun u32(b: ByteArray, i: Int) = i32(b, i).toLong() and 0xffffffffL

  private fun String.encodeToByteArrayUtf8(): ByteString = with(ByteString) { this@encodeToByteArrayUtf8.encodeUtf8() }
}

/** CRC-32（zip 用的那种，和 java.util.zip.CRC32 一样） */
object Crc32 {
  private val table =
      IntArray(256) { n ->
        var c = n
        repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }
        c
      }

  fun of(data: ByteArray): Int {
    var c = -1
    for (b in data) c = table[(c xor b.toInt()) and 0xff] xor (c ushr 8)
    return c.inv()
  }
}
