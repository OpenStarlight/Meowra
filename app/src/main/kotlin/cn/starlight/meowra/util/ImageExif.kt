package cn.starlight.meowra.util

import androidx.exifinterface.media.ExifInterface
import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

// 只读 TIFF 主目录的方向和原生缩略图需要的色彩标记，不按字段声明的数量分配内存
internal fun exifOrientation(bytes: ByteArray, thumbnail: Boolean = false): Int {
    if (bytes.size < 14) return 0
    val data = ByteBuffer.wrap(bytes)
    val base = if (data.getInt(0) == 0x45786966 && data.getShort(4).toInt() == 0) 6 else 0
    when (data.getShort(base).toInt()) {
        0x4949 -> data.order(ByteOrder.LITTLE_ENDIAN)
        0x4d4d -> Unit
        else -> return 0
    }
    if (data.getShort(base + 2).toInt() != 42) return 0
    var offset = data.getInt(base + 4)
    var orientation = 0
    // 主目录至多跟进一个 EXIF 子目录，不追踪缩略图、定位和厂商私有数据
    for (level in 0..1) {
        if (offset !in 8..bytes.size - base - 2) return 0
        val start = base + offset + 2
        val count = data.getShort(start - 2).toInt() and 0xffff
        if (count > (bytes.size - start) / 12) return 0
        var child = 0
        for (pos in start until start + count * 12 step 12) {
            val tag = data.getShort(pos).toInt() and 0xffff
            when {
                level == 0 && tag == 0x0112 -> {
                    if (orientation != 0 || data.getShort(pos + 2).toInt() != 3 || data.getInt(pos + 4) != 1) return 0
                    orientation = data.getShort(pos + 8).toInt()
                    if (orientation !in 1..8) return 0
                }
                thumbnail && tag == 0x02bc -> return 0
                thumbnail && tag == 0x8769 -> {
                    if (level != 0 || child != 0 || data.getShort(pos + 2).toInt() != 4 || data.getInt(pos + 4) != 1) return 0
                    child = data.getInt(pos + 8)
                    if (child < 8) return 0
                }
                thumbnail && tag == 0xa001 -> {
                    if (data.getShort(pos + 2).toInt() != 3 || data.getInt(pos + 4) != 1 ||
                        data.getShort(pos + 8).toInt() != ExifInterface.COLOR_SPACE_S_RGB) return 0
                }
            }
        }
        if (child == 0) break
        offset = child
    }
    return orientation
}

internal fun imageOrientation(stream: InputStream, mime: String?): Int {
    val input = DataInputStream(stream)
    var orientation = ExifInterface.ORIENTATION_NORMAL
    when (mime) {
        "image/jpeg" -> {
            if (input.readUnsignedShort() != 0xffd8) return orientation
            while (input.readUnsignedByte() == 0xff) {
                var marker = input.readUnsignedByte()
                while (marker == 0xff) marker = input.readUnsignedByte()
                if (marker == 0xda || marker == 0xd9) break
                val length = input.readUnsignedShort() - 2
                if (length < 0) break
                if (marker == 0xe1 && length >= 14) {
                    val bytes = ByteArray(length)
                    input.readFully(bytes)
                    if (bytes[0] != 0x45.toByte() || bytes[1] != 0x78.toByte()) continue
                    val value = exifOrientation(bytes)
                    if (value != 0) orientation = value
                } else if (input.skipBytes(length) != length) break
            }
        }
        "image/png", "image/webp" -> {
            val png = mime == "image/png"
            var remaining = if (png) {
                if (input.readLong() != 0x89504e470d0a1a0aUL.toLong()) return orientation
                Long.MAX_VALUE
            } else {
                if (input.readInt() != 0x52494646) return orientation
                val size = Integer.reverseBytes(input.readInt()).toLong() and 0xffffffffL
                if (input.readInt() != 0x57454250) return orientation
                size - 4
            }
            while (remaining >= 8) {
                val first = input.readInt()
                val type = if (png) input.readInt() else first
                val size = if (png) first else Integer.reverseBytes(input.readInt())
                if (size < 0 || size > remaining - 8 || png && type == 0x49454e44) break
                if (type == (if (png) 0x65584966 else 0x45584946)) {
                    val bytes = ByteArray(minOf(size, 256 * 1024))
                    input.readFully(bytes)
                    val value = exifOrientation(bytes)
                    if (png) {
                        val crc = CRC32()
                        crc.update(byteArrayOf(0x65, 0x58, 0x49, 0x66))
                        crc.update(bytes)
                        var left = size - bytes.size
                        while (left > 0) {
                            val length = minOf(left, bytes.size)
                            input.readFully(bytes, 0, length)
                            crc.update(bytes, 0, length)
                            left -= length
                        }
                        if (input.readInt() != crc.value.toInt()) break
                    }
                    if (value != 0) orientation = value
                    break
                }
                val skip = size.toLong() + if (png) 4 else (size and 1)
                remaining -= 8 + skip
                if (remaining <= 0 || skip > Int.MAX_VALUE || input.skipBytes(skip.toInt()) != skip.toInt()) break
            }
        }
        "image/gif", "image/bmp", "image/x-icon" -> Unit
        else -> return ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, orientation)
    }
    return orientation
}
