package cn.starlight.meowra.ui

import cn.starlight.meowra.browser.BrowserSource
import kotlin.random.Random

internal enum class ConfigurationReturnType { Image, Json }

internal data class ImageConfiguration(
    val id: String,
    val name: String,
    val description: String,
    val url: String,
    val weight: Int = 100,
    val returnType: ConfigurationReturnType = ConfigurationReturnType.Image,
    val imageLinkKey: String = "",
    val disableCache: Boolean = false,
) {
    val browserSource: BrowserSource.Configuration
        get() = BrowserSource.Configuration(url, imageLinkKey.takeIf { returnType == ConfigurationReturnType.Json }, disableCache)
}

internal data class ConfigurationState(
    val items: List<ImageConfiguration> = emptyList(),
    val enabledIds: Set<String> = emptySet(),
) {
    val enabled: List<ImageConfiguration>
        get() = items.filter { it.id in enabledIds }

    fun setEnabled(id: String, enabled: Boolean): ConfigurationState =
        if (items.none { it.id == id }) this
        else copy(enabledIds = if (enabled) enabledIds + id else enabledIds - id)

    fun delete(id: String): ConfigurationState =
        copy(items = items.filterNot { it.id == id }, enabledIds = enabledIds - id)

    fun pickEnabled(): ImageConfiguration? {
        val candidates = enabled
        if (candidates.size <= 1) return candidates.firstOrNull()
        var draw = Random.nextLong(candidates.sumOf { it.weight.toLong() })
        for (configuration in candidates) {
            if (draw < configuration.weight) return configuration
            draw -= configuration.weight
        }
        return null
    }
}
