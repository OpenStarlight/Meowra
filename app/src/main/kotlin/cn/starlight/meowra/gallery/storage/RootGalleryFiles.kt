package cn.starlight.meowra.gallery.storage

import android.util.Base64
import android.util.Log
import cn.starlight.meowra.gallery.media.BufferedGalleryVideoFile
import cn.starlight.meowra.gallery.media.GalleryVideoFile
import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

internal object RootGalleryFiles {
    val directory = File("/data/meowra")
    private val imageDirectory = File(directory, "images")
    private val imageName = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.[a-z0-9]{1,12}")
    private val sha256 = Regex("[0-9a-f]{64}")
    private val deadline = ScheduledThreadPoolExecutor(1) { task ->
        Thread(task, "RootGalleryDeadline").apply { isDaemon = true }
    }.apply { removeOnCancelPolicy = true }

    fun contains(file: File): Boolean =
        file.absolutePath == directory.path || file.absolutePath.startsWith("${directory.path}/")

    fun prepare() {
        RootAccess.connect()?.use {
            it.prepare()
            return
        }
        RootCommand(
            "prepare directories",
            $$"""
            umask 077
            for location in '$${directory.path}' '$${imageDirectory.path}'; do
                if [ ! -e "$location" ] && [ ! -L "$location" ]; then
                    /system/bin/mkdir -m 700 "$location" || exit 1
                    /system/bin/chown 0:0 "$location" || exit 1
                fi
                check_directory "$location"
                for temporary in "$location"/.gallery-????????-????-????-????-????????????; do
                    [ -f "$temporary" ] && [ ! -L "$temporary" ] || continue
                    [ "$(/system/bin/stat -c '%u:%g:%a:%h' "$temporary")" = '0:0:600:1' ] || continue
                    /system/bin/find "$temporary" -maxdepth 0 -type f -mtime +1 -exec /system/bin/rm -f {} \;
                done
            done
            exit 0
            """.trimIndent(), discardOutput = true,
        ).use { it.finish() }
    }

    fun storageBytes(): Long = RootAccess.connect()?.use { it.storageBytes() } ?: RootCommand(
        "measure gallery", "$fileChecks\nexec /system/bin/du -sk '${directory.path}'",
    ).use { command ->
        val size = command.input.bufferedReader().readLine()?.trimStart()?.takeWhile { it.isDigit() }?.toLongOrNull()
        command.finish()
        (size?.takeIf { it in 0..Long.MAX_VALUE / 1024 } ?: throw IOException()) * 1024L
    }

    fun existingFiles(files: Collection<File>): Set<File> = inspectFiles(files, hash = false).keys

    fun checksums(files: Collection<File>, session: RootAccess? = null): Map<File, String> =
        inspectFiles(files, hash = true, session)

    private fun inspectFiles(files: Collection<File>, hash: Boolean, session: RootAccess? = null): Map<File, String> {
        if (files.isEmpty()) return emptyMap()
        val paths = files.associateBy { checkedPath(it).path }
        val owned = if (session == null) RootAccess.connect(120) else null
        owned.use {
            val access = session ?: it ?: return@use
            return buildMap {
                for (chunk in paths.values.asSequence().chunked(32)) {
                    if (hash) {
                        for (file in chunk) {
                            access.checksum(file)?.let { put(file, Base64.encodeToString(it, Base64.NO_WRAP)) }
                            access.nextFile()
                        }
                    } else {
                        val mask = access.existing(chunk)
                        for ((i, file) in chunk.withIndex()) if (mask and (1L shl i) != 0L) put(file, "")
                        access.nextFile()
                    }
                }
            }
        }
        val inspect = if (hash) {
            $$"""
                digest="$(/system/bin/toybox sha256sum < "$file")" || exit 1
                printf '%s %s\n' "$file" "${digest%% *}"
            """.trimIndent()
        } else $$"printf '%s\\n' \"$file\""
        return buildMap {
            for (chunk in paths.keys.chunked(32)) {
                RootCommand(
                    if (hash) "hash files" else "check files",
                    $$"""
                    $$fileChecks
                    for file in $${chunk.joinToString(" ") { "'$it'" }}; do
                        if check_file "$file"; then
                            $$inspect
                        fi
                    done
                    """.trimIndent(), timeoutSeconds = 120,
                ).use { command ->
                    command.input.bufferedReader().forEachLine { line ->
                        val path = line.substringBefore(' ')
                        if (path !in chunk) throw IOException()
                        val digest = if (hash) {
                            val hex = line.substringAfter(' ', "")
                            if (!sha256.matches(hex)) throw IOException()
                            Base64.encodeToString(hex.hexToByteArray(), Base64.NO_WRAP)
                        } else {
                            if (line != path) throw IOException()
                            ""
                        }
                        if (put(paths.getValue(path), digest) != null) throw IOException()
                    }
                    command.finish()
                }
            }
        }
    }

    fun inputStream(file: File): InputStream = openFile(file, allowMissing = false) ?: throw IOException()

    fun openIndex(file: File): InputStream? = openFile(file, allowMissing = true)

    private fun openFile(file: File, allowMissing: Boolean): InputStream? {
        checkedPath(file)
        RootAccess.connect(120)?.let { access ->
            try {
                val stream = access.open(file, allowMissing, single = true)
                if (stream == null) access.close()
                return stream
            } catch (error: Throwable) {
                runCatching { access.close() }.onFailure(error::addSuppressed)
                throw error
            }
        }
        val onMissing = if (allowMissing) "printf '\n'; exit $?" else "exit 1"
        val command = RootCommand("read file", fileScript(file, $$"""
            if ! check_file "$file"; then
                $$onMissing
            fi
            /system/bin/stat -c %s "$file" || exit 1
            exec /system/bin/timeout -s KILL 110 /system/bin/cat "$file"
            """.trimIndent()), timeoutSeconds = 120)
        try {
            val size = command.readFileSize(command.input, allowMissing)
            if (size == null) {
                command.close()
                return null
            }
            return object : InputStream() {
                private var remaining = size
                private var finished = false

                override fun read(): Int = command.input.read().also { read -> record(if (read < 0) -1 else 1) }

                override fun read(buffer: ByteArray, offset: Int, count: Int): Int =
                    command.input.read(buffer, offset, count).also { record(it) }

                private fun record(count: Int) {
                    if (count < 0 && !finished) {
                        command.finish()
                        if (remaining != 0L) throw IOException()
                        finished = true
                    } else if (count >= 0) {
                        remaining = remaining?.minus(count)
                        remaining?.let { if (it < 0L) throw IOException() }
                    }
                }

                override fun close() = command.close()
            }
        } catch (exception: Exception) {
            command.close()
            throw exception
        }
    }

    fun openVideo(file: File): GalleryVideoFile {
        checkedPath(file)
        RootAccess.connect()?.let { access ->
            try {
                return access.video(file)
            } catch (error: Throwable) {
                runCatching { access.close() }.onFailure(error::addSuppressed)
                throw error
            }
        }
        val blockSize = 512 * 1024
        val command = RootCommand("read video", fileScript(file, $$"""
            check_file "$file" || exit 1
            /system/bin/stat -c %s "$file" || exit 1
            while IFS= read -r block; do
                /system/bin/toybox dd if="$file" bs=$${blockSize} skip="$block" count=1 || exit 1
            done
            """.trimIndent()))
        try {
            val input = DataInputStream(command.input)
            val length = command.readFileSize(input) ?: throw IOException()
            command.pauseDeadline()
            return object : BufferedGalleryVideoFile(length, blockSize) {
                override fun readBlock(index: Long, length: Int, reuse: ByteArray): ByteArray {
                    val window = if (reuse.size >= length) reuse else ByteArray(blockSize)
                    command.renewDeadline()
                    command.output.write("$index\n".encodeToByteArray())
                    command.output.flush()
                    input.readFully(window, 0, length)
                    command.pauseDeadline()
                    return window
                }

                override fun close() {
                    super.close()
                    command.close()
                }
            }
        } catch (error: Exception) {
            command.close()
            throw error
        }
    }

    fun readFiles(files: Collection<File>, consume: (File, InputStream) -> Unit) {
        if (files.isEmpty()) return
        RootAccess.connect(120)?.use { access ->
            for (chunk in files.asSequence().chunked(32)) {
                for (file in chunk) {
                    val source = access.open(file) ?: throw IOException()
                    source.use { consume(file, it) }
                    if (!source.complete) throw IOException("Incomplete gallery batch entry")
                    access.nextFile()
                }
            }
            return
        }
        for (chunk in files.chunked(32)) {
            RootCommand("read files", $$"""
                $$fileChecks
                for file in $${chunk.joinToString(" ") { "'${checkedPath(it).path}'" }}; do
                    [ ! -L "$file" ] && [ -f "$file" ] || exit 1
                    metadata="$(/system/bin/stat -c '%u:%g:%a:%h:%s' "$file")" || exit 1
                    case "$metadata" in
                        0:0:600:1:*) printf '%s\n' "${metadata##*:}" || exit 1 ;;
                        *) exit 1 ;;
                    esac
                    /system/bin/timeout -s KILL 110 /system/bin/cat "$file" || exit 1
                done
                """.trimIndent(), timeoutSeconds = 120).use { command ->
                command.output.close()
                val input = command.input.buffered(64 * 1024)
                for (file in chunk) {
                    var remaining = command.readFileSize(input) ?: throw IOException()
                    consume(file, object : InputStream() {
                        override fun read(): Int {
                            if (remaining == 0L) return -1
                            val byte = input.read()
                            if (byte == -1) {
                                command.finish()
                                throw IOException()
                            }
                            remaining--
                            return byte
                        }

                        override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
                            if (offset < 0 || count < 0 || offset > buffer.size - count) throw IndexOutOfBoundsException()
                            if (count == 0) return 0
                            if (remaining == 0L) return -1
                            val read = input.read(buffer, offset, minOf(count.toLong(), remaining).toInt())
                            if (read == -1) {
                                command.finish()
                                throw IOException()
                            }
                            remaining -= read
                            return read
                        }
                    })
                    if (remaining != 0L) throw IOException()
                    command.renewDeadline()
                }
                if (input.read() != -1) throw IOException()
                command.finish()
            }
        }
    }

    private fun RootCommand.readFileSize(input: InputStream, allowMissing: Boolean = false): Long? {
        val size = buildString {
            while (true) {
                val char = input.read()
                if (char == '\n'.code) break
                if (char == -1) finish()
                if (char !in '0'.code..'9'.code || length == 19) throw IOException()
                append(char.toChar())
            }
        }
        if (allowMissing && size.isEmpty()) {
            if (input.read() != -1) throw IOException()
            finish()
            return null
        }
        return size.toLongOrNull() ?: throw IOException()
    }

    fun writeAtomically(file: File, write: (OutputStream) -> Unit) {
        checkedPath(file)
        RootAccess.connect(120)?.use {
            it.write(file, write = write)
            return
        }
        val temporary = File(file.absoluteFile.parentFile, ".gallery-${UUID.randomUUID()}")
        val temp = "temporary='${temporary.path}'"
        var published = false
        try {
            RootCommand("write temporary file", fileScript(file, $$"""
                $$temp
                check_file "$file"
                umask 077
                set -C
                /system/bin/timeout -s KILL 110 /system/bin/toybox dd bs=65536 conv=fsync > "$temporary" || exit 1
                /system/bin/chown 0:0 "$temporary" || exit 1
                check_file "$temporary" || exit 1
                """.trimIndent()), discardOutput = true, timeoutSeconds = 120).use { command ->
                command.output.use(write)
                command.finish()
            }
            // 回调成功并且写入完成之后才发布文件
            RootCommand("publish temporary file", fileScript(file, $$"""
                $$temp
                check_file "$temporary" || exit 1
                check_file "$file"
                /system/bin/mv $${if (file.parentFile == imageDirectory) "-n" else "-f"} "$temporary" "$file" || exit 1
                [ ! -e "$temporary" ] && [ ! -L "$temporary" ] || exit 1
                """.trimIndent()), discardOutput = true).use { it.finish() }
            published = true
        } finally {
            if (!published) runCatching {
                RootCommand("remove temporary file", fileScript(file, $$"""
                    $$temp
                    if check_file "$temporary"; then exec /system/bin/rm -f "$temporary"; fi
                    """.trimIndent()), discardOutput = true).use { it.finish() }
            }
        }
    }

    fun copyFrom(
        files: Map<File, Pair<File, String>>, access: RootAccess?, onSealed: ((File, Long) -> Unit)?,
    ): Long {
        data class Copy(val source: File, val target: File, val digest: ByteArray, val size: Long) {
            fun transfer(output: OutputStream, buffer: ByteArray) {
                source.inputStream().use { input ->
                    var remaining = size
                    while (remaining > 0) {
                        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (read <= 0) throw IOException()
                        output.write(buffer, 0, read)
                        remaining -= read
                    }
                    if (input.read() != -1) throw IOException()
                }
            }
        }

        val copies = files.map { (source, destination) ->
            val (target, expectedChecksum) = destination
            val input = source.absoluteFile
            if (contains(input) || input.canonicalFile != input || !input.isFile) throw IOException()
            val checksum = Base64.decode(expectedChecksum, Base64.NO_WRAP)
            if (checksum.size != 32 || Base64.encodeToString(checksum, Base64.NO_WRAP) != expectedChecksum) throw IOException()
            val output = checkedPath(target)
            if (output.parentFile != imageDirectory) throw IOException()
            Copy(input, output, checksum, input.length())
        }
        val batchSupported = access != null || copies.size > 1 && RootCommand("check copy capabilities", """
            if /system/bin/toybox dd iflag=count_bytes count=0 status=none < /dev/null > /dev/null; then
                printf 1
            else
                printf 0
            fi
            """.trimIndent()).use { command ->
            val supported = command.input.read()
            command.finish()
            when (supported) {
                '1'.code -> true
                '0'.code -> false
                else -> throw IOException()
            }
        }

        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        var end = 0
        while (end < copies.size) {
            val start = end++
            var batchBytes = copies[start].size
            while (batchSupported && end < copies.size && end - start < 32 && copies[end].size <= 64L * 1024 * 1024 - batchBytes) {
                batchBytes += copies[end++].size
            }
            val batch = copies.subList(start, end)
            if (access != null) {
                val session = if (start == 0) access else RootAccess.connect(120) ?: throw IOException()
                session.use {
                    for (copy in batch) {
                        session.write(copy.target, copy.digest, onSealed) { output -> copy.transfer(output, buffer) }
                    }
                }
                copied += batchBytes
                continue
            }
            val commands = batch.joinToString("\n") { copy ->
                val limit = if (batchSupported) " iflag=count_bytes count=${copy.size}" else ""
                val temporary = File(imageDirectory, ".gallery-${UUID.randomUUID()}")
                "copy_file '${copy.target.path}' '${temporary.path}' '${copy.digest.toHexString()}' ${copy.size}$limit"
            }
            RootCommand("copy files into gallery", $$"""
                $$fileChecks
                root_group="$(/system/bin/id -g)" || exit 1
                umask 077
                set -C
                temporary=''
                trap '[ -z "$temporary" ] || /system/bin/rm -f "$temporary"' EXIT
                copy_file() {
                    file=$1
                    expected=$3
                    size=$4
                    [ ! -e "$file" ] && [ ! -L "$file" ] || exit 1
                    [ ! -e "$2" ] && [ ! -L "$2" ] || exit 1
                    exec 3>"$2" || exit 1
                    temporary=$2
                    shift 4
                    /system/bin/timeout -s KILL 110 /system/bin/toybox dd bs=65536 conv=fsync status=none "$@" >&3 || exit 1
                    exec 3>&-
                    if [ "$root_group" != 0 ]; then /system/bin/chown 0:0 "$temporary" || exit 1; fi
                    [ -f "$temporary" ] && [ ! -L "$temporary" ] &&
                        [ "$(/system/bin/stat -c '%u:%g:%a:%h:%s' "$temporary")" = "0:0:600:1:$size" ] || exit 1
                    digest="$(/system/bin/toybox sha256sum < "$temporary")" || exit 1
                    [ "${digest%% *}" = "$expected" ] || exit 1
                    [ ! -e "$file" ] && [ ! -L "$file" ] || exit 1
                    /system/bin/mv -n "$temporary" "$file" || exit 1
                    [ ! -e "$temporary" ] && [ ! -L "$temporary" ] || exit 1
                    temporary=''
                }
                $$commands
                """.trimIndent(), discardOutput = true, timeoutSeconds = 120,
            ).use { command ->
                try {
                    command.output.use { output ->
                        for (copy in batch) copy.transfer(output, buffer)
                    }
                } catch (exception: IOException) {
                    runCatching { command.finish() }
                    throw exception
                }
                command.finish()
            }
            copied += batchBytes
        }
        return copied
    }

    fun delete(file: File): Boolean {
        delete(listOf(file))
        return true
    }

    fun delete(files: Collection<File>, owners: Map<String, Long>? = null, session: RootAccess? = null) {
        if (files.isEmpty()) return
        val paths = files.map { checkedPath(it) }.distinct()
        if (session != null) return session.delete(paths, owners)
        RootAccess.connect()?.use {
            it.delete(paths, owners)
            return
        }
        if (owners != null) throw IOException()
        for (chunk in paths.chunked(32)) {
            RootCommand(
                "delete files",
                $$"""
                $$fileChecks
                set --
                for file in $${chunk.joinToString(" ") { "'$it'" }}; do
                    if check_file "$file"; then set -- "$@" "$file"; fi
                done
                if [ "$#" -ne 0 ]; then exec /system/bin/rm -f "$@"; fi
                """.trimIndent(), discardOutput = true,
            ).use { it.finish() }
        }
    }

    internal fun checkedPath(file: File): File {
        val path = file.absoluteFile
        if (path != File(directory, "albums.json") && (path.parentFile != imageDirectory || !imageName.matches(path.name))) {
            throw IOException()
        }
        return path
    }

    private fun fileScript(file: File, script: String): String =
        "$fileChecks\nfile='${checkedPath(file).path}'\n$script"

    private val fileChecks = $$"""
        check_directory '$${directory.path}'
        check_directory '$${imageDirectory.path}'
        check_file() {
            [ ! -L "$1" ] || exit 1
            [ -e "$1" ] || return 1
            [ -f "$1" ] && [ "$(/system/bin/stat -c '%u:%g:%a:%h' "$1")" = '0:0:600:1' ] || exit 1
        }
    """.trimIndent()

    internal class RootCommand(
        private val operation: String,
        script: String,
        discardOutput: Boolean = false,
        private val timeoutSeconds: Long = 25,
        native: Boolean = false,
    ) : Closeable {
        private val startedAt = System.nanoTime()
        private var exitReported = false
        private val process = ProcessBuilder("su", "-c", if (native) script else $$"""
            [ "$(/system/bin/id -u)" = 0 ] || exit 1
            check_directory() {
                [ ! -L "$1" ] && [ -d "$1" ] && [ -r "$1" ] && [ -w "$1" ] && [ -x "$1" ] &&
                    [ "$(/system/bin/stat -c '%u:%g:%a' "$1")" = '0:0:700' ] || exit 1
            }
            """.trimIndent() + "\n" + script).redirectError(File("/dev/null")).apply {
            if (discardOutput) redirectOutput(File("/dev/null"))
        }.start()
        private var timeout = scheduleDeadline()

        private fun scheduleDeadline() = deadline.schedule(Runnable {
            if (process.isAlive) {
                Log.w("RootGallery", "$operation reached the ${timeoutSeconds}s deadline, killing Root process")
                process.destroyForcibly()
            }
        }, timeoutSeconds, TimeUnit.SECONDS)

        fun pauseDeadline() {
            timeout.cancel(false)
        }

        fun renewDeadline() {
            if (timeout.cancel(false) || timeout.isCancelled) timeout = scheduleDeadline()
        }

        val input: InputStream get() = process.inputStream
        val output: OutputStream get() = process.outputStream

        fun finish() {
            if (awaitExit() != 0) throw IOException()
        }

        fun awaitExit(): Int {
            // 超时由独立定时器终止进程，直接等退出通知，避开 Android 带超时等待的 100 ms 轮询
            if (timeout.isCancelled) renewDeadline()
            process.waitFor()
            return reportExit()
        }

        private fun reportExit(): Int {
            val code = process.exitValue()
            if (!exitReported) {
                exitReported = true
                val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
                if (code != 0) Log.w("RootGallery", "$operation finished in $elapsed ms (exit $code)")
                else if (elapsed >= 1_000) Log.d("RootGallery", "$operation finished in $elapsed ms")
            }
            return code
        }

        override fun close() {
            timeout.cancel(false)
            if (process.isAlive) process.destroyForcibly() else reportExit()
            runCatching { output.close() }
            runCatching { input.close() }
        }
    }
}
