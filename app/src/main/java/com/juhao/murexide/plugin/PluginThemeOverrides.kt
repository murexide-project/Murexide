package com.juhao.murexide.plugin

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object PluginThemeOverrides {
    val SUPPORTED_FIELDS = setOf(
        "primary", "onPrimary", "primaryContainer", "onPrimaryContainer", "inversePrimary",
        "secondary", "onSecondary", "secondaryContainer", "onSecondaryContainer",
        "tertiary", "onTertiary", "tertiaryContainer", "onTertiaryContainer",
        "background", "onBackground", "surface", "onSurface", "surfaceVariant", "onSurfaceVariant",
        "surfaceTint", "inverseSurface", "inverseOnSurface",
        "error", "onError", "errorContainer", "onErrorContainer",
        "outline", "outlineVariant", "scrim",
        "surfaceBright", "surfaceDim", "surfaceContainer", "surfaceContainerHigh",
        "surfaceContainerHighest", "surfaceContainerLow", "surfaceContainerLowest",
        "primaryFixed", "primaryFixedDim", "onPrimaryFixed", "onPrimaryFixedVariant",
        "secondaryFixed", "secondaryFixedDim", "onSecondaryFixed", "onSecondaryFixedVariant",
        "tertiaryFixed", "tertiaryFixedDim", "onTertiaryFixed", "onTertiaryFixedVariant"
    )

    private val hexColor = Regex("^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$")
    private val order = LinkedHashMap<String, Map<String, Color>>()
    private val _colors = MutableStateFlow<Map<String, Color>>(emptyMap())
    val colors: StateFlow<Map<String, Color>> = _colors.asStateFlow()

    @Synchronized
    fun set(pluginId: String, colors: Map<String, Color>) {
        require(colors.keys.all { it in SUPPORTED_FIELDS }) {
            "不支持的主题字段: ${colors.keys - SUPPORTED_FIELDS}"
        }
        order.remove(pluginId)
        if (colors.isNotEmpty()) order[pluginId] = colors.toMap()
        publish()
    }

    @Synchronized
    fun clear(pluginId: String) {
        if (order.remove(pluginId) != null) publish()
    }

    @Synchronized
    fun retain(pluginIds: Set<String>) {
        val removed = order.keys.filterNot { it in pluginIds }
        if (removed.isEmpty()) return
        removed.forEach { order.remove(it) }
        publish()
    }

    fun parseColor(value: String): Color? {
        val text = value.trim()
        if (!hexColor.matches(text)) return null
        val argb = runCatching { android.graphics.Color.parseColor(text) }.getOrNull() ?: return null
        return Color(argb.toInt())
    }

    private fun publish() {
        val merged = linkedMapOf<String, Color>()
        order.values.forEach { merged.putAll(it) }
        _colors.value = merged
    }
}
