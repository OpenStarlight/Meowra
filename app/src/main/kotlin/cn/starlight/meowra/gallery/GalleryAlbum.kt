package cn.starlight.meowra.gallery

import android.webkit.MimeTypeMap
import androidx.collection.MutableObjectIntMap
import cn.starlight.meowra.gallery.duplicate.GalleryDuplicateSearch
import cn.starlight.meowra.gallery.privacy.GalleryEncryption
import cn.starlight.meowra.gallery.storage.RootGalleryFiles
import java.io.File

internal data class GalleryAlbum(
    val id: String,
    val name: String,
    val imagesInStorageOrder: List<GalleryImage>,
    val coverImageId: String? = null,
    val customCover: GalleryImage? = null,
    val imageOrder: List<String> = emptyList(),
    val randomBrowse: Boolean = false,
    val randomAlbum: Boolean = false,
    val sensitive: Boolean = false,
    val isPrivate: Boolean = false,
) {
    @Volatile private var ordered: List<GalleryImage>? = null
    val images: List<GalleryImage> get() = ordered ?: prepareImages()

    fun prepareImages(previous: GalleryAlbum? = null): List<GalleryImage> {
        ordered?.let { return it }
        val source = imagesInStorageOrder
        val result = when {
            previous != null && previous.imagesInStorageOrder === source && previous.imageOrder === imageOrder -> previous.images
            source.size < 2 -> source
            imageOrder.isEmpty() -> {
                val firstNormal = source.indexOfFirst { !it.pinned }
                if (firstNormal < 0 || source.indexOfLast { it.pinned } < firstNormal) source else buildList(source.size) {
                    source.filterTo(this) { it.pinned }
                    source.filterNotTo(this) { it.pinned }
                }
            }
            else -> {
                val positions = MutableObjectIntMap<String>(imageOrder.size)
                imageOrder.forEachIndexed { index, id -> positions[id] = index + 1 }
                // 同一位置按存储顺序串起来，置顶与普通项各自从组首填入
                val heads = IntArray(imageOrder.size + 1)
                val next = IntArray(source.size)
                var pinned = 0
                var sorted = true
                var last = Int.MAX_VALUE
                for (i in source.indices.reversed()) {
                    val photo = source[i]
                    val rank = positions.getOrDefault(photo.id, 0)
                    next[i] = heads[rank]
                    heads[rank] = i + 1
                    if (photo.pinned) pinned++
                    val slot = if (photo.pinned) rank else rank + heads.size
                    if (slot > last) sorted = false
                    last = slot
                }
                if (sorted) source else source.toMutableList().apply {
                    var top = 0
                    var normal = pinned
                    for (head in heads) {
                        var i = head - 1
                        while (i >= 0) {
                            val photo = source[i]
                            this[if (photo.pinned) top++ else normal++] = photo
                            i = next[i] - 1
                        }
                    }
                }
            }
        }
        ordered = result
        return result
    }

    val coverSource = coverImageId?.let { id -> imagesInStorageOrder.find { it.id == id } }
    val cover = customCover ?: coverSource ?: imagesInStorageOrder.lastOrNull()

    fun browseOrder(initialImageId: String, duplicateSearch: GalleryDuplicateSearch?): ArrayList<String> {
        if (duplicateSearch != null) {
            val ids = ArrayList<String>()
            duplicateSearch.groups(images.associateBy { it.id }).forEach { group -> group.mapTo(ids) { it.id } }
            if (initialImageId !in ids) ids.add(initialImageId)
            return ids
        }
        val ids = images.mapTo(ArrayList(images.size)) { it.id }
        if (randomBrowse) {
            val anchor = ids.indexOf(initialImageId)
            if (anchor >= 0) {
                ids.subList(0, anchor).shuffle()
                ids.subList(anchor + 1, ids.size).shuffle()
            }
        }
        return ids
    }

    fun browseImages(order: List<String>, includeNew: Boolean, duplicateGroups: List<List<String>>? = null): List<GalleryImage> {
        if (duplicateGroups == null && images.size == order.size && images.indices.all { images[it].id == order[it] }) return images
        val remaining = images.associateByTo(LinkedHashMap(images.size)) { it.id }
        duplicateGroups?.forEach { group -> group.singleOrNull { it in remaining }?.let(remaining::remove) }
        val ordered = order.mapNotNullTo(ArrayList(order.size), remaining::remove)
        if (includeNew) ordered.addAll(remaining.values)
        return ordered
    }
}

internal class GalleryNameSearch(private val photos: List<GalleryImage>) {
    private var query = ""
    private var results = photos

    fun find(text: String): List<GalleryImage> {
        if (text == query) return results
        val source = if (text.startsWith(query) && query.lastOrNull()?.isHighSurrogate() != true) results else photos
        // 数字、标点和汉字等无大小写的查询直接走字符串查找
        val ignoreCase = text.any { it.isSurrogate() || it.isLowerCase() || it.isUpperCase() || it.isTitleCase() }
        results = if (text.isEmpty()) photos else source.filter { it.name.contains(text, ignoreCase) }
        query = text
        return results
    }
}

internal const val GalleryCoverAspect = 0.65f

internal fun albumName(name: String): String? =
    name.trim().takeIf { it.isNotEmpty() && it.none { char -> char.isISOControl() } }

internal data class GalleryImage(
    val id: String,
    val name: String,
    val mime: String,
    val file: File,
    val pinned: Boolean,
    val savedAtMillis: Long,
    val sensitive: Boolean = false,
    val durationMillis: Long = 0L,
    // 只影响快滑排队，不参与索引、查重和缓存有效性判断
    val previewBytes: Long = 0L,
) {
    val isVideo = mime.startsWith("video/", ignoreCase = true)
    val encrypted = file.extension == GalleryEncryption.extension
    val plainSize: Long? get() = if (encrypted || RootGalleryFiles.contains(file)) null else file.length().takeIf { it > 0 }
    val originalExtension: String get() = if (encrypted) {
        name.substringAfterLast('.', "").lowercase().takeIf { it != GalleryEncryption.extension && it.matches(Regex("[a-z0-9]{1,12}")) }
            ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9]{1,12}")) }
            ?: "img"
    } else file.extension
}
