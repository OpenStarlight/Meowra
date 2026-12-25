package cn.starlight.meowra.ui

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
    val imageCount: Int = 1,
)

internal data class ConfigurationState(
    val items: List<ImageConfiguration> = emptyList(),
    val enabledIds: Set<String> = emptySet(),
) {
    val enabled = items.filter { it.id in enabledIds }
    val totalWeight = enabled.sumOf { it.weight.toLong() }

    fun setEnabled(id: String, enabled: Boolean): ConfigurationState =
        if (items.none { it.id == id }) this
        else copy(enabledIds = if (enabled) enabledIds + id else enabledIds - id)

    fun delete(id: String): ConfigurationState =
        copy(items = items.filterNot { it.id == id }, enabledIds = enabledIds - id)

    fun pickEnabled(): ImageConfiguration? {
        if (enabled.size <= 1) return enabled.firstOrNull()
        var draw = Random.nextLong(totalWeight)
        for (configuration in enabled) {
            if (draw < configuration.weight) return configuration
            draw -= configuration.weight
        }
        return null
    }
}
