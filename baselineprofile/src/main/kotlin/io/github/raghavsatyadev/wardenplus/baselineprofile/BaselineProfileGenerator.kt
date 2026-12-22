package io.github.raghavsatyadev.wardenplus.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Startup profile (also drives the DEX layout) plus the main screens of a fresh install. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
  @get:Rule val rule = BaselineProfileRule()

  @Test fun startup() = collect(startup = true) {}

  @Test fun tabs() = collect { tabsJourney() }

  @Test fun appPicker() = collect { appPickerJourney() }

  @Test fun settingsAndHelp() = collect { settingsAndHelpJourney() }

  private fun collect(startup: Boolean = false, journey: MacrobenchmarkScope.() -> Unit) =
    rule.collect(
      packageName = targetPackage,
      includeInStartupProfile = startup,
      maxIterations = 1,
      stableIterations = 1,
    ) {
      startOnHome()
      journey()
    }
}
