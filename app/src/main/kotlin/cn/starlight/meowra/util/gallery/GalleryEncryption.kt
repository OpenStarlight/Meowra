package cn.starlight.meowra.util.gallery

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal object GalleryEncryption {
    const val extension = "meowraenc"

    private const val keyAlias = "meowra.gallery.files.v1"
    private const val transformation = "AES/GCM/NoPadding"
    private const val keyBytes = 32
    private const val ivBytes = 12
    private const val tagBytes = 16
    private const val blockBytes = 256 * 1024
    private val header = byteArrayOf(0x4D, 0x45, 0x4F, 0x57, 0x52, 0x41, 0x01)
    private val random = SecureRandom()

    @Synchronized
    private fun wrappingKey(create: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        if (!create || keyStore.containsAlias(keyAlias)) {
            throw IOException("Gallery encryption key is unavailable")
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(keyBytes * Byte.SIZE_BITS)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            generateKey()
        }
    }

    fun encrypt(output: OutputStream, write: (OutputStream) -> Unit) {
        val data = DataOutputStream(output)
        val wrappingCipher = Cipher.getInstance(transformation).apply {
            init(Cipher.ENCRYPT_MODE, wrappingKey(create = true))
            updateAAD(header)
        }
        val rawKey = ByteArray(keyBytes).also(random::nextBytes)
        val key = try {
            val wrappedKey = wrappingCipher.doFinal(rawKey)
            val iv = wrappingCipher.iv
            if (iv.size != ivBytes || wrappedKey.size != keyBytes + tagBytes) {
                throw IOException("Invalid gallery encryption key envelope")
            }
            data.write(header)
            data.write(iv)
            data.write(wrappedKey)
            SecretKeySpec(rawKey, KeyProperties.KEY_ALGORITHM_AES)
        } finally {
            rawKey.fill(0)
        }

        val block = ByteArray(blockBytes)
        val stream = object : OutputStream() {
            private var offset = 0
            private var sequence = 0L
            private var closed = false

            override fun write(value: Int) {
                if (closed) throw IOException("Gallery image stream is closed")
                block[offset++] = value.toByte()
                if (offset == block.size) writeBlock()
            }

            override fun write(buffer: ByteArray, start: Int, length: Int) {
                if (start < 0 || length < 0 || start > buffer.size - length) throw IndexOutOfBoundsException()
                if (closed) throw IOException("Gallery image stream is closed")
                var position = start
                val end = start + length
                while (position < end) {
                    val count = minOf(end - position, block.size - offset)
                    buffer.copyInto(block, offset, position, position + count)
                    position += count
                    offset += count
                    if (offset == block.size) writeBlock()
                }
            }

            override fun flush() {
                if (closed) throw IOException("Gallery image stream is closed")
                if (offset > 0) writeBlock()
                data.flush()
            }

            override fun close() {
                closed = true
            }

            fun finish() {
                closed = true
                if (offset > 0) writeBlock()
                writeBlock()
            }

            private fun writeBlock() {
                val encrypted = blockCipher(Cipher.ENCRYPT_MODE, key, sequence++, offset).doFinal(block, 0, offset)
                data.writeInt(offset)
                data.write(encrypted)
                offset = 0
            }
        }
        try {
            write(stream)
            stream.finish()
        } finally {
            stream.close()
            block.fill(0)
        }
    }

    private fun readKey(data: DataInputStream): SecretKey {
        if (!ByteArray(header.size).also(data::readFully).contentEquals(header)) {
            throw IOException("Invalid gallery encryption header")
        }
        val iv = ByteArray(ivBytes).also(data::readFully)
        val wrappedKey = ByteArray(keyBytes + tagBytes).also(data::readFully)
        val rawKey = Cipher.getInstance(transformation).run {
            init(Cipher.DECRYPT_MODE, wrappingKey(create = false), GCMParameterSpec(tagBytes * Byte.SIZE_BITS, iv))
            updateAAD(header)
            doFinal(wrappedKey)
        }
        return try {
            SecretKeySpec(rawKey, KeyProperties.KEY_ALGORITHM_AES)
        } finally {
            rawKey.fill(0)
        }
    }

    fun open(input: InputStream): InputStream {
        val data = DataInputStream(input)
        try {
            return DecryptedInputStream(data, readKey(data))
        } catch (error: Exception) {
            closeOnFailure(data, error)
            throw error
        }
    }

    fun openVideo(input: GalleryVideoFile): GalleryVideoFile {
        try {
            val envelope = ByteArray(header.size + ivBytes + keyBytes + tagBytes)
            input.readFully(0L, envelope)
            val key = readKey(DataInputStream(envelope.inputStream()))
            // 视频按整块连续写入，末尾还有一个经过认证的空块
            val overhead = Int.SIZE_BYTES + tagBytes
            val payload = input.size - envelope.size - overhead
            if (payload <= 0) throw IOException()
            val stride = blockBytes + overhead
            val blocks = (payload - 1) / stride + 1
            val length = payload - blocks * overhead
            if (length <= (blocks - 1) * blockBytes) throw IOException()

            return object : GalleryVideoFile {
                override val size = length
                private var current = -1L
                private var block = ByteArray(0)

                init {
                    decrypt(blocks)
                }

                private fun decrypt(sequence: Long): ByteArray {
                    val start = minOf(sequence * blockBytes, size)
                    val count = minOf(size - start, blockBytes.toLong()).toInt()
                    val record = ByteArray(count + overhead)
                    input.readFully(envelope.size + start + sequence * overhead, record)
                    if (ByteBuffer.wrap(record).int != count) throw IOException()
                    return try {
                        blockCipher(Cipher.DECRYPT_MODE, key, sequence, count).doFinal(record, Int.SIZE_BYTES, count + tagBytes)
                    } catch (error: GeneralSecurityException) {
                        throw IOException(error)
                    }
                }

                override fun readFully(position: Long, buffer: ByteArray, offset: Int, count: Int) {
                    if (position < 0 || count < 0 || position > size - count) throw IOException()
                    var copied = 0
                    while (copied < count) {
                        val sequence = (position + copied) / blockBytes
                        if (sequence != current) {
                            val next = decrypt(sequence)
                            block.fill(0)
                            block = next
                            current = sequence
                        }
                        val start = ((position + copied) % blockBytes).toInt()
                        val bytes = minOf(count - copied, block.size - start)
                        block.copyInto(buffer, offset + copied, start, start + bytes)
                        copied += bytes
                    }
                }

                override fun close() {
                    block.fill(0)
                    input.close()
                }
            }
        } catch (error: Exception) {
            closeOnFailure(input, error)
            throw error
        }
    }

    private fun blockCipher(mode: Int, key: SecretKey, sequence: Long, count: Int): Cipher {
        val nonce = ByteBuffer.allocate(ivBytes).putLong(sequence).array()
        return Cipher.getInstance(transformation).apply {
            init(mode, key, GCMParameterSpec(tagBytes * Byte.SIZE_BITS, nonce))
            updateAAD(header)
            updateAAD(nonce)
            updateAAD(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(count).array())
        }
    }

    private class DecryptedInputStream(
        private val data: DataInputStream,
        private val key: SecretKey
    ) : InputStream() {
        private var block = ByteArray(0)
        private var offset = 0
        private var sequence = 0L
        private var ended = false
        private var closed = false

        override fun read(): Int {
            if (!readBlock()) return -1
            return block[offset++].toInt() and 0xFF
        }

        override fun read(buffer: ByteArray, start: Int, length: Int): Int {
            if (start < 0 || length < 0 || start > buffer.size - length) throw IndexOutOfBoundsException()
            if (length == 0) return 0
            if (!readBlock()) return -1
            val count = minOf(length, block.size - offset)
            block.copyInto(buffer, start, offset, offset + count)
            offset += count
            return count
        }

        override fun available(): Int {
            if (closed) throw IOException("Gallery image stream is closed")
            return block.size - offset
        }

        override fun close() {
            if (closed) return
            closed = true
            block.fill(0)
            data.close()
        }

        private fun readBlock(): Boolean {
            if (closed) throw IOException("Gallery image stream is closed")
            if (offset < block.size) return true
            if (ended) return false
            try {
                val count = data.readInt()
                if (count !in 0..blockBytes) throw IOException("Invalid gallery image block size")
                val encrypted = ByteArray(count + tagBytes).also(data::readFully)
                block = blockCipher(Cipher.DECRYPT_MODE, key, sequence++, count).doFinal(encrypted)
                offset = 0
                if (count == 0) {
                    if (data.read() != -1) throw IOException("Unexpected data after gallery image")
                    ended = true
                }
                return !ended
            } catch (error: Exception) {
                closeOnFailure(this, error)
                if (error is GeneralSecurityException) {
                    throw IOException("Could not decrypt gallery image block", error)
                }
                throw error
            }
        }
    }

    private fun closeOnFailure(input: Closeable, error: Exception) {
        try {
            input.close()
        } catch (closeError: Exception) {
            if (error !== closeError) error.addSuppressed(closeError)
        }
    }
}
