package io.github.raghavsatyadev.wardenplus.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.russhwolf.settings.Settings
import io.github.raghavsatyadev.appkit.energy.EnergyHue
import io.github.raghavsatyadev.appkit.energy.LocalAppEnergyHue
import io.github.raghavsatyadev.appkit.energy.energyDarkColorScheme
import io.github.raghavsatyadev.appkit.energy.energyLightColorScheme
import io.github.raghavsatyadev.appkit.theme.AppThemeMode
import io.github.raghavsatyadev.appkit.theme.ui.BrandPalette
import io.github.raghavsatyadev.appkit.theme.ui.ExpressiveAppTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val WardenHue = EnergyHue.Emerald

private val WardenDarkScheme =
  energyDarkColorScheme(
    hue = WardenHue,
    secondary = EnergyHue.Cobalt,
    tertiary = EnergyHue.Gold,
  )

private val WardenLightScheme =
  energyLightColorScheme(
    hue = WardenHue,
    secondary = EnergyHue.Cobalt,
    tertiary = EnergyHue.Gold,
  )

/** Kept for compatibility with any caller referencing WardenPlusPalette. */
val WardenPlusPalette =
  BrandPalette(
    primaryLight = EnergyHue.Emerald.ink,
    primaryDark = EnergyHue.Emerald.darkInk,
    secondaryLight = EnergyHue.Cobalt.ink,
    secondaryDark = EnergyHue.Cobalt.darkInk,
    tertiaryLight = EnergyHue.Gold.ink,
    tertiaryDark = EnergyHue.Gold.darkInk,
  )

/**
 * Google AI-Era Borealis theme for WardenPlus: pure `#000000`/`#FFFFFF` canvas with Emerald shield
 * signature hue, Cobalt owl secondary, Gold pause/setup accents, Google Sans Flex typography, and
 * 3-leg circular theme reveal.
 */
@Composable
fun WardenPlusTheme(mode: AppThemeMode, content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalAppEnergyHue provides WardenHue) {
    ExpressiveAppTheme(
      mode = mode,
      palette = WardenPlusPalette,
      colorScheme = if (mode.isDark) WardenDarkScheme else WardenLightScheme,
      content = content,
    )
  }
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
