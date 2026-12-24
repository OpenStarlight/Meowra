package cn.starlight.meowra.util

import android.content.SharedPreferences
import androidx.core.content.edit
import cn.starlight.meowra.ui.ConfigurationReturnType
import cn.starlight.meowra.ui.ConfigurationState
import cn.starlight.meowra.ui.ImageConfiguration
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.UUID

private val explicitScheme = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
private val httpAuthorityPrefix = Regex("^(?:https?:)?//[^/?#]*", RegexOption.IGNORE_CASE)
private val escapedUrlSlash = Regex("""(?<!\\)\\+/""")

internal fun String.unescapeUrlSlashes(): String = if ('\\' in this) replace(escapedUrlSlash, "/") else this

internal fun String.encodeUrlPipes(): String {
    if ('|' !in this) return this
    val start = httpAuthorityPrefix.find(this)?.value?.length ?: 0
    return substring(0, start) + substring(start).replace("|", "%7C")
}

internal fun isDuplicateConfigurationName(name: String, configurations: List<ImageConfiguration>, excludingId: String? = null): Boolean {
    val normalizedName = name.trim().lowercase(Locale.ROOT)
    return normalizedName.isNotEmpty() && configurations.any {
        it.id != excludingId && it.name.trim().lowercase(Locale.ROOT) == normalizedName
    }
}

internal fun normalizeConfigurationUrl(input: String): String? = runCatching {
    val value = input.trim().unescapeUrlSlashes()
    if (value.isBlank()) return@runCatching null
    val normalized = (if (explicitScheme.containsMatchIn(value)) value else "https://$value").encodeUrlPipes()
    val uri = URI(normalized)
    if (!uri.scheme.equals("https", ignoreCase = true) && !uri.scheme.equals("http", ignoreCase = true)) return@runCatching null
    val address = uri.toURL()
    if (address.host.isNullOrBlank() || address.port !in -1..65535) return@runCatching null
    normalized
}.getOrNull()

internal fun ConfigurationState.save(
    id: String?, name: String, description: String, url: String, weight: Int,
    returnType: ConfigurationReturnType, imageLinkKey: String, disableCache: Boolean, imageCount: Int,
): ConfigurationState {
    val cleanName = name.trim()
    val cleanUrl = normalizeConfigurationUrl(url) ?: return this
    if (cleanName.isBlank() || weight !in 1..100 || isDuplicateConfigurationName(cleanName, items, id)) return this
    val configuration = ImageConfiguration(
        id ?: UUID.randomUUID().toString(), cleanName, description.trim(), cleanUrl, weight,
        returnType, imageLinkKey.trim(), disableCache, imageCount.coerceAtLeast(1),
    )
    if (id == null) {
        return copy(items = items + configuration, enabledIds = if (items.isEmpty()) setOf(configuration.id) else enabledIds)
    }
    return copy(items = items.map { if (it.id == id) configuration else it })
}

internal fun SharedPreferences.readConfigurations(): ConfigurationState = runCatching {
    val data = JSONObject(getString("image_configurations", "{}") ?: "{}")
    val array = data.optJSONArray("items") ?: JSONArray()
    val items = buildList<ImageConfiguration> {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id")
            val name = item.optString("name").trim()
            val url = normalizeConfigurationUrl(item.optString("url"))
            if (id.isNotBlank() && name.isNotBlank() && url != null && none { it.id == id }) {
                val returnType = item.optString("returnType")
                add(ImageConfiguration(
                    id, name, item.optString("description"), url, item.optInt("weight", 100).coerceIn(1, 100),
                    ConfigurationReturnType.entries.firstOrNull { it.name == returnType } ?: ConfigurationReturnType.Image,
                    item.optString("imageLinkKey"), item.optBoolean("disableCache"), item.optInt("imageCount", 1).coerceAtLeast(1),
                ))
            }
        }
    }
    val savedEnabled = data.optJSONArray("enabledIds")
    val enabledIds = if (savedEnabled != null) {
        val itemIds = items.mapTo(mutableSetOf()) { it.id }
        buildSet {
            for (index in 0 until savedEnabled.length()) {
                val id = savedEnabled.optString(index)
                if (id in itemIds) add(id)
            }
        }
    } else {
        val oldActive = data.optString("activeId")
        setOfNotNull(items.firstOrNull { it.id == oldActive }?.id ?: items.firstOrNull()?.id)
    }
    ConfigurationState(items, enabledIds)
}.getOrDefault(ConfigurationState())

internal fun SharedPreferences.writeConfigurations(state: ConfigurationState) {
    val items = JSONArray()
    state.items.forEach {
        items.put(JSONObject().put("id", it.id).put("name", it.name).put("description", it.description)
            .put("url", it.url).put("weight", it.weight).put("returnType", it.returnType.name)
            .put("imageLinkKey", it.imageLinkKey).put("disableCache", it.disableCache).put("imageCount", it.imageCount))
    }
    val enabledIds = JSONArray()
    state.enabledIds.forEach { enabledIds.put(it) }
    edit { putString("image_configurations", JSONObject().put("items", items).put("enabledIds", enabledIds).toString()) }
}
