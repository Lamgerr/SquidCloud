package live.squidcloud.app.components.icons

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import live.squidcloud.app.data.AppPrefs

data class PebblePalette(val key: String, val label: String, val base: Color)

/** The nine Pebble folder colours. File artwork always keeps its own finish. */
object PebbleIconStyle {
    val palettes = listOf(
        PebblePalette("slate", "Pebble Slate", Color(0xFFBCBFC0)),
        PebblePalette("blue", "Pebble Blue", Color(0xFF3584E4)),
        PebblePalette("green", "Pebble Green", Color(0xFF2EC27E)),
        PebblePalette("orange", "Pebble Orange", Color(0xFFFF7800)),
        PebblePalette("pink", "Pebble Pink", Color(0xFFCB619F)),
        PebblePalette("purple", "Pebble Purple", Color(0xFFC061CB)),
        PebblePalette("red", "Pebble Red", Color(0xFFE01B24)),
        PebblePalette("teal", "Pebble Teal", Color(0xFF17AFAF)),
        PebblePalette("yellow", "Pebble Yellow", Color(0xFFF6C42D)),
    )

    var key by mutableStateOf(
        runCatching { AppPrefs.getString("pebble_icon_colour") }.getOrNull()
            ?.takeIf { saved -> saved == "natural" || palettes.any { it.key == saved } }
            ?: "green"
    )
        private set

    val current: PebblePalette?
        get() = palettes.firstOrNull { it.key == key }

    val label: String
        get() = current?.label ?: "Natural artwork"

    val folderColor: String
        get() = current?.key ?: "green"

    fun set(next: String) {
        key = next.takeIf { it == "natural" || palettes.any { p -> p.key == it } } ?: "green"
        runCatching { AppPrefs.setString("pebble_icon_colour", key) }
    }
}
