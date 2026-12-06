package cn.starlight.meowra.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.util.concurrent.TimeUnit

internal object SystemUtil {
    private val rootCheckMutex = Mutex()

    @Volatile
    private var rootResult: Boolean? = null

    suspend fun hasRoot(): Boolean = rootResult ?: rootCheckMutex.withLock {
        rootResult ?: runInterruptible(Dispatchers.IO) {
            val process = runCatching {
                ProcessBuilder("su", "-c", "exec /system/bin/id -u").redirectError(File("/dev/null")).start()
            }.getOrNull()
            if (process == null) {
                false
            } else {
                try {
                    process.waitFor(25, TimeUnit.SECONDS) && process.exitValue() == 0 &&
                        runCatching { process.inputStream.bufferedReader().use { it.readLine()?.trim() == "0" } }
                            .getOrDefault(false)
                } finally {
                    if (process.isAlive) process.destroyForcibly()
                }
            }
        }.also { rootResult = it }
    }
}
