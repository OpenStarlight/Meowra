package cn.starlight.meowra.gallery.duplicate

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.starlight.meowra.gallery.GalleryImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class GalleryDuplicates(val groups: List<List<String>>, val unreadable: Int)

internal class GalleryDuplicateSearch {
    var result by mutableStateOf<GalleryDuplicates?>(null)

    fun groups(photosById: Map<String, GalleryImage>) = result?.groups.orEmpty().mapNotNull { ids ->
        ids.mapNotNull(photosById::get).takeIf { it.size > 1 }
    }
}

internal class GalleryDuplicateCheck {
    class Request(val duplicates: Int, val total: Int) {
        val keepDuplicates = CompletableDeferred<Boolean>()
    }

    var pending by mutableStateOf<Request?>(null)
        private set

    suspend fun confirm(duplicates: Int, total: Int): Boolean = withContext(Dispatchers.Main.immediate) {
        val request = Request(duplicates, total)
        pending = request
        try {
            request.keepDuplicates.await()
        } finally {
            pending = null
        }
    }
}
