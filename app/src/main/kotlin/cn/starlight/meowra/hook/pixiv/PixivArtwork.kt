package cn.starlight.meowra.hook.pixiv

import java.lang.reflect.Modifier

internal data class PixivArtwork(val pid: Long, val page: Int, val original: String?)

private val imagePath = Regex(
    """^https://i\.pximg\.net(?::443)?/(?:c/[^/]+/)?img-(original|master)/[^?#]+/([0-9]+)_(?:p|ugoira)([0-9]+)(?=[._?#]|$)""",
)

// 只读取宿主对象的实例字段，不遍历系统对象和静态引用
internal fun Any.pixivFields(loader: ClassLoader): List<Any> {
    if (javaClass.classLoader !== loader) return emptyList()
    return javaClass.declaredFields.mapNotNull { field ->
        if (Modifier.isStatic(field.modifiers)) return@mapNotNull null
        field.isAccessible = true
        field.get(this)
    }
}

internal fun pixivArtwork(callback: Any, loader: ClassLoader): PixivArtwork? {
    val captures = callback.pixivFields(loader)
    val events = captures.map { it.pixivFields(loader) }
    // 若事件和回调引用同一作品，只读事件的页码，避免误用编译器生成的回调编号
    val shared = events.filter { fields ->
        fields.any { it is Int } && fields.any { value ->
            value.javaClass.classLoader === loader && captures.any { it === value }
        }
    }
    val matches = mutableSetOf<PixivArtwork>()
    for (request in shared.ifEmpty { events + listOf(captures) }) {
        val page = request.filterIsInstance<Int>().singleOrNull()?.takeIf { it >= 0 } ?: continue
        for (work in request) {
            val fields = work.pixivFields(loader)
            val ids = fields.filterIsInstance<Long>().filter { it > 0 }
            if (ids.isEmpty()) continue
            // 单图的原图信息在作品上，多图只读取长按页对应的元素
            val images = buildList {
                for (field in fields) {
                    if (field is List<*>) {
                        val item = field.getOrNull(page) ?: continue
                        add(item)
                        addAll(item.pixivFields(loader))
                    } else if (page == 0) add(field)
                }
            }
            for (image in images) {
                val urls = if (image is String) listOf(image) else image.pixivFields(loader).filterIsInstance<String>()
                for (url in urls) {
                    val match = imagePath.find(url) ?: continue
                    val pid = match.groupValues[2].toLongOrNull() ?: continue
                    if (pid !in ids || match.groupValues[3].toIntOrNull() != page) continue
                    matches += PixivArtwork(pid, page, url.takeIf { match.groupValues[1] == "original" })
                }
            }
        }
    }
    if (matches.map { it.pid to it.page }.distinct().size != 1) return null
    return matches.singleOrNull() ?: matches.singleOrNull { it.original != null }
}
