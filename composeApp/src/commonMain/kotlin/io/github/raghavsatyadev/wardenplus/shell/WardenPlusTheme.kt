package io.github.raghavsatyadev.wardenplus.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.russhwolf.settings.Settings
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.theme.ui.BrandPalette
import io.github.raghavsatyadev.appkit.theme.ui.ExpressiveAppTheme
import io.github.raghavsatyadev.appkit.theme.ui.brandColorScheme
import io.github.raghavsatyadev.appkit.theme.ui.withContrastFloor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** WardenPlus colours: the shield blue from the icon, a calm slate and the "protected" green. */
val WardenPlusPalette =
  BrandPalette(
    primaryLight = Color(0xFF1A51DC),
    primaryDark = Color(0xFFB4C4FF),
    secondaryLight = Color(0xFF4A5A8C),
    secondaryDark = Color(0xFFBFC8F0),
    tertiaryLight = Color(0xFF2E7D5B),
    tertiaryDark = Color(0xFF93D5AE),
  )

/**
 * The app theme. Only Dark and Light: the user picks one and it sticks, whatever the phone uses.
 * [ExpressiveAppTheme] also follows the system bars and plays the circular reveal on a switch.
 */
@Composable
fun WardenPlusTheme(mode: AppThemeMode, content: @Composable () -> Unit) {
  val scheme =
    remember(mode) { brandColorScheme(WardenPlusPalette, mode.isDark).withContrastFloor() }
  ExpressiveAppTheme(mode = mode, palette = WardenPlusPalette, colorScheme = scheme, content = content)
}

/**
 * Dark/Light choice, kept apart from the engine's config so a theme switch never wakes the monitor.
 * Read synchronously, so the first frame already has the right colours. Default: Dark.
 */
class ThemeModeStore(private val settings: Settings = Settings()) {
  private val _mode = MutableStateFlow(AppThemeMode.fromStorage(settings.getStringOrNull(KEY)))
  val mode: StateFlow<AppThemeMode> = _mode.asStateFlow()

  fun set(mode: AppThemeMode) {
    settings.putString(KEY, mode.toStorage())
    _mode.value = mode
  }

  private companion object {
    const val KEY = "theme_mode"
  }
}
