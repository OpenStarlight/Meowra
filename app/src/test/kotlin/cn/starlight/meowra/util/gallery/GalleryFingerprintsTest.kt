package cn.starlight.meowra.util.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import kotlin.coroutines.EmptyCoroutineContext

class GalleryFingerprintsTest {
    private val reader = GalleryFingerprints(EmptyCoroutineContext)

    @Test
    fun consecutiveSavesOnlyIndexNewFiles() {
        var visits = 0
        val sizes = GallerySizeIndex<File> {
            visits++
            it
        }
        val album = List(420) { number ->
            object : File("$number.jpg") {
                override fun length(): Long = error("不应重复查询文件大小")
            }.also { sizes.remember(it, number + 1L) }
        }
        val index = sizes.index(album, reader.caller)
        val result = reader.match(listOf(421L), index.keys, { it }, { error("不应读取新图") }) { error("不应读取相册") }
        assertTrue(result.duplicates.isEmpty())
        assertEquals(album.size, visits)

        val saved = File("new.jpg")
        sizes.remember(saved, 421L)
        val updated = listOf(saved) + album
        sizes.append(album, updated, listOf(saved))
        assertEquals(listOf(saved), sizes.index(updated, reader.caller)[421L])
        assertEquals(album.size + 1, visits)
        assertTrue(421L !in sizes.index(album, reader.caller))
    }

    @Test
    fun imageSavesExcludeEvenSameSizeAndUnknownSizeVideos() {
        val photo = File("photo.jpg")
        val video = File("video.mp4")
        val hidden = File("private.meowraenc")
        val album = listOf(photo, video, hidden)
        val visited = mutableListOf<File>()
        val sizes = GallerySizeIndex<File> { visited.add(it); it }
        sizes.remember(photo, 42)
        sizes.remember(video, 42)
        val videos = setOf(video, hidden)
        val images = sizes.index(album, reader.caller, readFileSize = false, exclude = videos::contains)
        assertEquals(listOf(photo), visited)
        assertEquals(mapOf(42L to listOf(photo)), images)
        val all = sizes.index(album, reader.caller, readFileSize = false)
        assertEquals(listOf(photo, video), all[42L])
        assertEquals(listOf(hidden), all[null])
        assertEquals(images, sizes.index(album, reader.caller, readFileSize = false, exclude = videos::contains))
        val added = File("new.jpg")
        sizes.remember(added, 45)
        val next = listOf(added) + album
        sizes.append(album, next, listOf(added))
        visited.clear()
        assertEquals(listOf(added), sizes.index(next, reader.caller, false, videos::contains)[45L])
        assertTrue(visited.isEmpty())
    }

    @Test
    fun sharedFileChangesRefreshOnlyTheAffectedSize() {
        var length = 3L
        var reads = 0
        val changed = object : File("changed.jpg") {
            override fun length(): Long {
                reads++
                return length
            }
        }
        val other = object : File("other.jpg") {
            override fun length(): Long = error("不应重新读取其他文件")
        }
        val sizes = GallerySizeIndex<File> { it }
        sizes.remember(other, 3L)
        val album = listOf(changed, other)
        assertEquals(album, sizes.index(album, reader.caller)[3L])
        length = 5L
        sizes.refresh(changed)
        val refreshed = sizes.index(album, reader.caller)
        assertEquals(listOf(changed), refreshed[5L])
        assertEquals(listOf(other), refreshed[3L])
        assertEquals(2, reads)
        assertEquals(setOf(5L), sizes.index(listOf(changed), reader.caller).keys)
    }

    @Test
    fun protectedFilesUseOnlyKnownPlaintextSizes() {
        val protected = object : File("photo.meowraenc") {
            override fun length(): Long = error("不能用密文大小筛选")
        }
        val album = listOf(protected)
        val sizes = GallerySizeIndex<File> { it }
        val cold = sizes.index(album, reader.caller, readFileSize = false)
        val result = reader.match(listOf(3L), cold.keys, { it }, { readImages(it) { "abc".byteInputStream() } }) {
            assertEquals(album, cold[null])
            listOf(reader.read("abc".byteInputStream()).also { hash -> sizes.remember(protected, hash.size) })
        }
        assertEquals(setOf(3L), result.duplicates)
        val warm = sizes.index(album, reader.caller, readFileSize = false)
        assertEquals(album, warm[3L])
        reader.match(listOf(4L), warm.keys, { it }, { error("不应读取新图") }) { error("不应解密旧图") }
        sizes.refresh(protected, encrypted = true)
        assertEquals(album, sizes.index(album, reader.caller, readFileSize = false)[null])
    }

    @Test
    fun skipsFilesWithUniqueSizes() {
        val result = reader.match(listOf(1L, 2L), listOf(3L), { it }, { error("不应读取新图片") }) {
            error("不应读取相册")
        }
        assertEquals(listOf(1L, 2L), result.available)
        assertTrue(result.duplicates.isEmpty())
    }

    @Test
    fun matchesContentAcrossNamesAndKeepsFirstNewCopy() {
        val photos = linkedMapOf("new" to "abc", "renamed" to "xyz", "second" to "abc", "other" to "aaa", "third" to "abc")
        val result = reader.match(photos.keys.toList(), listOf(3L), { 3L }, { items ->
            readImages(items) { photos.getValue(it).byteInputStream() }
        }) {
            assertEquals(3, it.size)
            assertEquals(setOf(3L), it.map { hash -> hash.size }.toSet())
            listOf(reader.read("xyz".byteInputStream()))
        }
        assertEquals(photos.keys.toList(), result.available)
        assertEquals(setOf("renamed", "second", "third"), result.duplicates)
        assertEquals(listOf("new", "other"), result.available.filterNot { it in result.duplicates })
    }

    @Test
    fun checksBatchEvenWhenAlbumIsEmptyAndOneSizeIsUnknown() {
        val result = reader.match(listOf(1, 2), emptyList(), { if (it == 1) null else 3L }, {
            readImages(it) { "abc".byteInputStream() }
        }) { emptyList() }
        assertEquals(setOf(2), result.duplicates)
    }

    @Test
    fun movingProtectedPhotosKeepsDestinationAndUsesSelectionOrder() {
        val sizes = GallerySizeIndex<File> { it }
        val destination = File("existing.meowraenc")
        val index = sizes.index(listOf(destination), reader.caller, readFileSize = false)
        val selected = listOf(File("a"), File("b"), File("c"))
        val result = reader.match(selected, index.keys, sizes::knownSize, { items ->
            items.reversed().associateWith { file ->
                read((if (file.name == "b") "old" else "new").byteInputStream()).also { sizes.remember(file, it.size) }
            }
        }) {
            assertEquals(listOf(destination), index[null])
            listOf(reader.read("old".byteInputStream()))
        }
        assertEquals(selected, result.available)
        assertEquals(setOf(File("b"), File("c")), result.duplicates)
    }

    @Test
    fun comparesPlaintextAcrossBufferBoundariesAndSkipsUnreadableFiles() {
        val bytes = ByteArray(128 * 1024 + 1) { it.toByte() }
        val result = reader.match(listOf(1, 2, 3, 4), null, { error("无法预知明文大小") }, {
            readImages(it) { item ->
                when (item) {
                    1 -> throw IOException()
                    2 -> bytes.copyOf().apply { this[lastIndex] = 1 }.inputStream()
                    3 -> null
                    else -> bytes.inputStream()
                }
            }
        }) { listOf(reader.read(bytes.inputStream())) }
        assertEquals(listOf(2, 4), result.available)
        assertEquals(setOf(4), result.duplicates)
    }

    @Test(expected = CancellationException::class)
    fun cancellationAbortsTheBatch() {
        reader.match(listOf(1), null, { null }, { readImages(it) { throw CancellationException() } }) { emptyList() }
    }
}
