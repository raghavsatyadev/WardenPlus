package io.github.raghavsatyadev.wardenplus.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raghavsatyadev.wardenplus.WardenPlusApplication
import io.github.raghavsatyadev.wardenplus.shell.WardenPlusTheme

/**
 * The app theme for screens outside the main shell (the launch widget picker). Dark or Light as
 * chosen in the app; it never follows the system setting. Colors come from the shared brand
 * palette in [WardenPlusTheme].
 */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val mode by WardenPlusApplication.themeStore.mode.collectAsStateWithLifecycle()
    WardenPlusTheme(mode, content)
}
