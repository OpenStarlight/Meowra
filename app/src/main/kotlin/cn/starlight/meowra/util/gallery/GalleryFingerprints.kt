package cn.starlight.meowra.util.gallery

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.CoroutineContext

internal class GalleryFingerprints(val caller: CoroutineContext) {
    data class Fingerprint(val size: Long, val sha256: String)
    data class Match<T>(val available: List<T>, val duplicates: Set<T>)

    private val buffer = ByteArray(64 * 1024)
    private val digest = MessageDigest.getInstance("SHA-256")

    fun <T> match(
        items: List<T>, albumSizes: Collection<Long>?, size: (T) -> Long?, open: (T) -> InputStream?,
        existing: (Set<Fingerprint>) -> Collection<Fingerprint>,
    ): Match<T> {
        val candidates = albumSizes?.let { sizes ->
            val lengths = items.associateWith { size(it) ?: return@let items }
            val seen = sizes.toHashSet()
            val shared = lengths.values.filterTo(hashSetOf()) { !seen.add(it) }
            items.filter { lengths.getValue(it) in shared }
        } ?: items
        if (candidates.isEmpty()) return Match(items, emptySet())

        val incoming = linkedMapOf<T, Fingerprint>()
        val unreadable = hashSetOf<T>()
        for (item in candidates) {
            caller.ensureActive()
            try {
                incoming[item] = open(item)?.use(::read) ?: throw IOException()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                unreadable.add(item)
            }
        }
        val available = if (unreadable.isEmpty()) items else items.filterNot { it in unreadable }
        if (incoming.isEmpty()) return Match(available, emptySet())
        val seen = existing(incoming.values.toSet()).toHashSet()
        val duplicates = incoming.keys.filterTo(hashSetOf()) { !seen.add(incoming.getValue(it)) }
        return Match(available, duplicates)
    }

    fun read(input: InputStream): Fingerprint {
        digest.reset()
        var size = 0L
        while (true) {
            caller.ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
            size += count
        }
        if (size == 0L) throw IOException()
        return Fingerprint(size, digest.digest().toHexString())
    }
}
