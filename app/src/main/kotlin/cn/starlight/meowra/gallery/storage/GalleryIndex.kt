package cn.starlight.meowra.gallery.storage

import cn.starlight.meowra.gallery.GalleryAlbum
import cn.starlight.meowra.gallery.GalleryImage
import com.fasterxml.jackson.core.JsonFactory
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.JsonToken
import com.fasterxml.jackson.core.StreamReadFeature
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okio.BufferedSink

internal object GalleryIndex {
    private val json = JsonFactory.builder()
        .disable(StreamReadFeature.AUTO_CLOSE_SOURCE)
        .disable(JsonFactory.Feature.INTERN_FIELD_NAMES)
        .build()

    // 封面延迟到相册读完再校验，旧字段与新字段并存时只使用新字段
    class Image(reader: JsonParser) {
        var id: String? = null
        var name: String? = null
        var mime: String? = null
        var file: String? = null
        var pinned = false
        var savedAtMillis = 0L
        var sensitive = false
        var durationMillis = 0L

        init {
            if (!reader.isExpectedStartObjectToken) throw IOException()
            while (reader.nextValue() != JsonToken.END_OBJECT) when (reader.currentName()) {
                "id" -> id = reader.string()
                "name" -> name = reader.string()
                "mime" -> mime = reader.string()
                "file" -> file = reader.string()
                "pinned" -> pinned = reader.flag()
                "savedAtMillis" -> savedAtMillis = reader.millis()
                "sensitive" -> sensitive = reader.flag()
                "durationMillis" -> durationMillis = reader.millis().coerceAtLeast(0)
                else -> reader.skipChildren()
            }
        }
    }

    private fun JsonParser.string(): String = valueAsString ?: throw IOException()

    private fun JsonParser.flag() = when (currentToken()) {
        JsonToken.VALUE_TRUE -> true
        JsonToken.VALUE_STRING -> text.equals("true", ignoreCase = true)
        else -> {
            skipChildren()
            false
        }
    }

    private fun JsonParser.millis(): Long = when (currentToken()) {
        JsonToken.VALUE_NUMBER_INT -> longValue
        JsonToken.VALUE_NUMBER_FLOAT -> doubleValue.toLong()
        JsonToken.VALUE_STRING -> text.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() ?: 0L }
        else -> {
            skipChildren()
            0L
        }
    }

    suspend fun read(
        input: InputStream, parallel: Boolean = false, resolve: (Image) -> GalleryImage?,
    ): List<GalleryAlbum> = json.createParser(input).use { reader ->
        val albums = ArrayList<GalleryAlbum>()
        if (reader.nextToken() != JsonToken.START_ARRAY) throw IOException()
        while (reader.nextToken() != JsonToken.END_ARRAY) {
            if (!reader.isExpectedStartObjectToken) throw IOException()
            var id: String? = null
            var name: String? = null
            var images: List<GalleryImage>? = null
            var coverId: String? = null
            var custom: Image? = null
            var imported: Image? = null
            var order = emptyList<String>()
            var randomBrowse = false
            var randomAlbum = false
            var sensitive = false
            var privateAlbum = false
            while (reader.nextValue() != JsonToken.END_OBJECT) when (val key = reader.currentName()) {
                "id" -> id = reader.string()
                "name" -> name = reader.string()
                "images" -> {
                    if (!reader.isExpectedStartArrayToken) throw IOException()
                    val entries = ArrayList<GalleryImage>()
                    // 解析器只由当前协程访问，按原始顺序合并两路文件校验结果
                    val batch = ArrayList<Image>()
                    var token = reader.nextToken()
                    while (token != JsonToken.END_ARRAY) {
                        batch.add(Image(reader))
                        token = reader.nextToken()
                        if (batch.size < 256 && token != JsonToken.END_ARRAY) continue
                        if (parallel && batch.size >= 128) coroutineScope {
                            val middle = batch.size / 2
                            val tail = async(Dispatchers.IO) { batch.subList(middle, batch.size).mapNotNull(resolve) }
                            batch.subList(0, middle).mapNotNullTo(entries, resolve)
                            entries.addAll(tail.await())
                        } else batch.mapNotNullTo(entries, resolve)
                        batch.clear()
                    }
                    images = entries
                }
                "customCover", "importedCover" -> {
                    val cover = if (reader.isExpectedStartObjectToken) Image(reader) else {
                        reader.skipChildren()
                        null
                    }
                    if (key == "customCover") custom = cover else imported = cover
                }
                "coverImageId" -> coverId = if (reader.currentToken() == JsonToken.VALUE_NULL) null
                    else reader.string().takeIf { it.isNotEmpty() }
                "randomBrowse" -> randomBrowse = reader.flag()
                "randomAlbum" -> randomAlbum = reader.flag()
                "sensitive" -> sensitive = reader.flag()
                "private" -> privateAlbum = reader.flag()
                "imageOrder" -> if (reader.isExpectedStartArrayToken) {
                    val ids = ArrayList<String>()
                    while (reader.nextToken() != JsonToken.END_ARRAY) ids.add(reader.string())
                    order = ids
                } else reader.skipChildren()
                else -> reader.skipChildren()
            }
            val photos = images ?: throw IOException()
            val cover = (custom ?: imported)?.let(resolve)
            albums.add(GalleryAlbum(
                id ?: throw IOException(), name ?: throw IOException(), photos, coverId, cover, order,
                randomBrowse, randomAlbum, sensitive, privateAlbum || cover?.encrypted == true || photos.any { it.encrypted },
            ))
        }
        if (reader.nextToken() != null) throw IOException()
        albums
    }

    // 沿用 Android JSONStringer 的斜杠、控制字符和 UTF-8 转义，保持旧索引的字节顺序
    private fun BufferedSink.quoted(value: String) {
        writeByte('"'.code)
        var start = 0
        for (i in value.indices) {
            val c = value[i]
            if (c > '\u001f' && c != '"' && c != '\\' && c != '/') continue
            if (start < i) writeUtf8(value, start, i)
            writeByte('\\'.code)
            when (c) {
                '"', '\\', '/' -> writeByte(c.code)
                '\t' -> writeByte('t'.code)
                '\b' -> writeByte('b'.code)
                '\n' -> writeByte('n'.code)
                '\r' -> writeByte('r'.code)
                '\u000c' -> writeByte('f'.code)
                else -> writeUtf8("u00").writeByte((c.code shr 4) + '0'.code)
                    .writeByte("0123456789abcdef"[c.code and 15].code)
            }
            start = i + 1
        }
        if (start < value.length) writeUtf8(value, start, value.length)
        writeByte('"'.code)
    }

    private fun BufferedSink.image(photo: GalleryImage) {
        writeUtf8("{\"id\":").quoted(photo.id)
        writeUtf8(",\"name\":").quoted(photo.name)
        writeUtf8(",\"mime\":").quoted(photo.mime)
        writeUtf8(",\"file\":").quoted(photo.file.name)
        writeUtf8(",\"pinned\":").writeUtf8(photo.pinned.toString())
        writeUtf8(",\"savedAtMillis\":").writeDecimalLong(photo.savedAtMillis)
        writeUtf8(",\"sensitive\":").writeUtf8(photo.sensitive.toString())
        if (photo.isVideo) writeUtf8(",\"durationMillis\":").writeDecimalLong(photo.durationMillis)
        writeByte('}'.code)
    }

    fun write(albums: List<GalleryAlbum>, sink: BufferedSink) = with(sink) {
        writeByte('['.code)
        albums.forEachIndexed { i, album ->
            if (i != 0) writeByte(','.code)
            writeUtf8("{\"id\":").quoted(album.id)
            writeUtf8(",\"name\":").quoted(album.name)
            writeUtf8(",\"images\":[")
            album.imagesInStorageOrder.forEachIndexed { j, photo ->
                if (j != 0) writeByte(','.code)
                image(photo)
            }
            writeByte(']'.code)
            album.coverImageId?.let { writeUtf8(",\"coverImageId\":").quoted(it) }
            album.customCover?.let { writeUtf8(",\"customCover\":").image(it) }
            writeUtf8(",\"randomBrowse\":").writeUtf8(album.randomBrowse.toString())
            writeUtf8(",\"randomAlbum\":").writeUtf8(album.randomAlbum.toString())
            writeUtf8(",\"sensitive\":").writeUtf8(album.sensitive.toString())
            writeUtf8(",\"private\":").writeUtf8(album.isPrivate.toString())
            if (album.imageOrder.isNotEmpty()) {
                writeUtf8(",\"imageOrder\":[")
                album.imageOrder.forEachIndexed { j, id ->
                    if (j != 0) writeByte(','.code)
                    quoted(id)
                }
                writeByte(']'.code)
            }
            writeByte('}'.code)
        }
        writeByte(']'.code)
        flush()
    }
}
