package cn.starlight.meowra.gallery.storage

import cn.starlight.meowra.gallery.media.BufferedGalleryVideoFile
import cn.starlight.meowra.gallery.media.GalleryVideoFile
import cn.starlight.meowra.gallery.storage.RootGalleryFiles.RootCommand
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal class RootAccess private constructor(private val command: RootCommand) : Closeable {
    private val input = DataInputStream(command.input)
    private val output = DataOutputStream(command.output.buffered(1024))
    private var sequence = 0
    private var ready = true
    private var pending = false
    private var published = false
    private var closed = false
    private var current: Source? = null
    private val digest by lazy(LazyThreadSafetyMode.NONE) { MessageDigest.getInstance("SHA-256") }
    private var buffer = ByteArray(0)
    private val scratch: ByteArray
        get() {
            if (buffer.isEmpty()) buffer = ByteArray(64 * 1024)
            return buffer
        }

    // 与 RootAccess.cpp 一致，响应完整之前不允许发出下一条请求
    private enum class Operation(val code: Int) {
        Prepare(1), Open(2), Read(3), Begin(4), Write(5), Seal(6), Verify(7),
        Publish(8), Inspect(9), Remove(10), End(11), Cancel(12), StorageBytes(13), Existing(14),
    }

    private fun request(
        op: Operation, position: Long = 0, length: Int = 0, data: ByteArray? = null, offset: Int = 0,
        files: List<File>? = null, owners: Map<String, Long>? = null,
    ): Long {
        if (!ready || closed || sequence == Int.MAX_VALUE) throw IOException()
        if (files != null && (length !in 1..32 || length != files.size)) throw IOException()
        ready = false
        output.writeInt(++sequence)
        output.writeInt(op.code)
        output.writeLong(position)
        output.writeInt(length)
        val receiving = op == Operation.Read || op == Operation.Verify
        if (files != null) {
            for (file in files) {
                val name = RootGalleryFiles.checkedPath(file).name.encodeToByteArray()
                if (op == Operation.Remove) output.writeLong(owners?.getValue(file.name) ?: 0L)
                output.writeByte(name.size)
                output.write(name)
            }
        } else if (!receiving && data != null) output.write(data, offset, length)
        output.flush()
        if (input.readInt() != sequence) throw IOException("Invalid gallery response")
        val status = input.readInt()
        val value = input.readLong()
        if (status == 1 && value == 0L && (op == Operation.Open || op == Operation.Inspect)) {
            ready = true
            return -1L
        }
        if (status != 0 || value < 0) throw IOException("Gallery $op failed ($status, $value)")
        when (op) {
            Operation.Read, Operation.Verify, Operation.Write -> {
                if (value != length.toLong()) throw IOException()
                if (receiving) input.readFully(checkNotNull(data), offset, length)
            }
            Operation.Inspect, Operation.Seal -> if (value == 0L) throw IOException()
            Operation.Existing -> if (value ushr length != 0L) throw IOException()
            Operation.Open, Operation.StorageBytes -> Unit
            else -> if (value != 0L) throw IOException()
        }
        ready = true
        return value
    }

    private fun named(op: Operation, file: File, argument: Long = 0): Long {
        val name = RootGalleryFiles.checkedPath(file).name.encodeToByteArray()
        return request(op, argument, name.size, name)
    }

    fun prepare() {
        request(Operation.Prepare)
    }

    fun existing(files: List<File>): Long = request(Operation.Existing, length = files.size, files = files)

    fun storageBytes(): Long = request(Operation.StorageBytes)

    fun delete(files: List<File>, owners: Map<String, Long>?) {
        files.chunked(32) { chunk ->
            request(Operation.Remove, length = chunk.size, files = chunk, owners = owners)
            nextFile()
        }
    }

    fun open(file: File, allowMissing: Boolean = false, single: Boolean = false): Source? {
        if (current != null) throw IOException()
        val size = named(Operation.Open, file)
        if (size >= 0L) return Source(size, single).also { current = it }
        if (!allowMissing) throw IOException("Gallery file missing")
        return null
    }

    fun checksum(file: File): ByteArray? {
        val source = open(file, allowMissing = true) ?: return null
        source.use {
            while (!source.complete) {
                val read = source.read(scratch)
                if (read <= 0) throw IOException()
                digest.update(scratch, 0, read)
            }
        }
        return digest.digest()
    }

    inner class Source(private val size: Long, private val single: Boolean) : InputStream() {
        private var position = 0L
        private var start = 0
        private var end = 0
        private var released = false
        val complete get() = position == size

        private fun fill() {
            start = 0
            end = minOf(scratch.size.toLong(), size - position).toInt()
            request(Operation.Read, position, end, scratch)
        }

        override fun read(): Int {
            if (released || closed) throw IOException()
            if (complete) return -1
            if (start == end) fill()
            position++
            return scratch[start++].toInt() and 0xFF
        }

        override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
            if (offset < 0 || count < 0 || offset > buffer.size - count) throw IndexOutOfBoundsException()
            if (released || closed) throw IOException()
            if (count == 0) return 0
            if (complete) return -1
            val length = if (start == end && count >= 64 * 1024) {
                val bytes = minOf(size - position, count.toLong(), 512L * 1024).toInt()
                request(Operation.Read, position, bytes, buffer, offset)
                bytes
            } else {
                if (start == end) fill()
                val bytes = minOf(count, end - start)
                scratch.copyInto(buffer, offset, start, start + bytes)
                start += bytes
                bytes
            }
            position += length
            return length
        }

        override fun close() {
            if (released) return
            released = true
            current = null
            if (single) this@RootAccess.close()
        }
    }

    fun video(file: File): GalleryVideoFile {
        val size = named(Operation.Open, file, 1L)
        if (size < 0L) throw IOException()
        command.pauseDeadline()
        val block = 512 * 1024
        return object : BufferedGalleryVideoFile(size, block) {
            override fun readBlock(index: Long, length: Int, reuse: ByteArray): ByteArray {
                val buffer = if (reuse.size >= length) reuse else ByteArray(block)
                if (index < 0L || index > size / block || length !in 1..block || index * block > size - length) throw IOException()
                command.renewDeadline()
                request(Operation.Read, index * block, length, buffer)
                command.pauseDeadline()
                return buffer
            }

            override fun close() {
                super.close()
                this@RootAccess.close()
            }
        }
    }

    fun write(
        file: File, expected: ByteArray? = null, onSealed: ((File, Long) -> Unit)? = null,
        write: (OutputStream) -> Unit,
    ) {
        if (pending || (expected != null && current != null)) throw IOException()
        named(Operation.Begin, file)
        pending = true
        var position = 0L
        val stream = object : OutputStream() {
            override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)

            override fun write(buffer: ByteArray, offset: Int, count: Int) {
                if (offset < 0 || count < 0 || offset > buffer.size - count) throw IndexOutOfBoundsException()
                var current = offset
                while (current < offset + count) {
                    val length = minOf(512 * 1024, offset + count - current)
                    request(Operation.Write, position, length, buffer, current)
                    position += length
                    current += length
                }
            }
        }
        if (expected == null) stream.buffered().use(write) else stream.use(write)
        val inode = request(Operation.Seal, position)
        if (expected != null) {
            var read = 0L
            while (read < position) {
                val length = minOf(scratch.size.toLong(), position - read).toInt()
                request(Operation.Verify, read, length, scratch)
                digest.update(scratch, 0, length)
                read += length
            }
            if (!MessageDigest.isEqual(expected, digest.digest())) throw IOException("Gallery copy mismatch")
        }
        onSealed?.invoke(file, inode)
        try {
            request(Operation.Publish, inode)
        } catch (failure: IOException) {
            // 发布确认丢失时只核对同一个文件，不重放写入
            val actual = try {
                connect()?.use { it.named(Operation.Inspect, file, inode) } ?: throw IOException()
            } catch (probe: IOException) {
                failure.addSuppressed(probe)
                throw UnknownCommit(failure)
            }
            if (actual != inode) throw failure
        }
        pending = false
        published = true
        command.renewDeadline()
    }

    fun nextFile() = command.renewDeadline()

    override fun close() {
        if (closed) return
        try {
            if (ready) {
                command.renewDeadline()
                request(if (pending) Operation.Cancel else Operation.End)
                command.finish()
            }
        } catch (error: IOException) {
            // 发布已确认，退出通知的失败不应触发上层回滚
            if (!published || pending) throw error
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            if (!published || pending) throw interrupted
        } finally {
            closed = true
            current?.close()
            buffer.fill(0)
            command.close()
        }
    }

    class UnknownCommit(cause: IOException) : IOException("Gallery publish status unknown", cause)

    companion object {
        @Volatile private var executable: File? = null

        fun initialize(nativeLibraryDir: String?) {
            executable = nativeLibraryDir?.let { File(it, "libmeowra_root.so") }
        }

        fun connect(timeout: Long = 25): RootAccess? {
            val tool = executable ?: return null
            if (!tool.isFile || !tool.canExecute()) return null
            if (!tool.isAbsolute || tool.canonicalFile != tool || tool.canWrite() || '\'' in tool.path) throw IOException()
            val command = RootCommand("gallery helper", "exec '${tool.path}'", timeoutSeconds = timeout, native = true)
            try {
                val session = RootAccess(command)
                val first = session.input.read()
                if (first == -1) {
                    val status = command.awaitExit()
                    if (status !in 126..127) throw IOException("Gallery helper denied or stopped ($status)")
                    command.close()
                    return null
                }
                if (first != 0x4D || session.input.readUnsignedByte() != 0x52 ||
                    session.input.readUnsignedShort() != 0x5441) throw IOException("Invalid gallery handshake")
                if (session.input.readInt() != 2) {
                    command.close()
                    return null
                }
                return session
            } catch (error: Throwable) {
                command.close()
                throw error
            }
        }
    }
}
