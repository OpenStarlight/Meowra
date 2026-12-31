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
    val images: List<GalleryImage> = if (imageOrder.isEmpty()) {
        if (imagesInStorageOrder.none { it.pinned }) imagesInStorageOrder else buildList(imagesInStorageOrder.size) {
            imagesInStorageOrder.filterTo(this) { it.pinned }
            imagesInStorageOrder.filterNotTo(this) { it.pinned }
        }
    } else {
        // 置顶和普通项分别按已有顺序计数排列，未列入顺序的新图排在各组最前面
        val positions = MutableObjectIntMap<String>(imageOrder.size)
        imageOrder.forEachIndexed { index, id -> positions[id] = index + 1 }
        val groupSize = imageOrder.size + 1
        val ends = IntArray(groupSize * 2)
        fun slot(image: GalleryImage) = (if (image.pinned) 0 else groupSize) + positions.getOrDefault(image.id, 0)
        for (image in imagesInStorageOrder) ends[slot(image)]++
        for (i in 1 until ends.size) ends[i] += ends[i - 1]
        imagesInStorageOrder.toMutableList().apply {
            for (image in imagesInStorageOrder.asReversed()) this[--ends[slot(image)]] = image
        }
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

    fun browseImages(order: List<String>, includeNew: Boolean): List<GalleryImage> {
        if (images.size == order.size && images.indices.all { images[it].id == order[it] }) return images
        val remaining = images.associateByTo(LinkedHashMap(images.size)) { it.id }
        val ordered = order.mapNotNullTo(ArrayList(order.size), remaining::remove)
        if (includeNew) ordered.addAll(remaining.values)
        return ordered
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
