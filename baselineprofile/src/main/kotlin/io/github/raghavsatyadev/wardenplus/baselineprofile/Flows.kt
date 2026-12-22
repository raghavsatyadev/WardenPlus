package io.github.raghavsatyadev.wardenplus.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until

/** Caps every wait for the UI to settle. */
private const val IDLE_MS = 2_000L

/** The app under test, passed in by the Gradle plugin. */
val targetPackage: String
  get() =
    InstrumentationRegistry.getArguments().getString("targetAppId")
      ?: error("targetAppId missing; run :androidCMP:generateBaselineProfile")

/**
 * Cold start, then past the guide and the logs prompt that a fresh install shows. No permission is
 * granted, so the monitor never runs and no device setting changes.
 */
fun MacrobenchmarkScope.startOnHome() {
  pressHome()
  startActivityAndWait()
  // The guide shows on the first launch, the logs prompt on the one after it.
  tapIfShown(By.text("Skip"), 4_000)
  tapIfShown(By.text("Not now"), 4_000)
  check(device.wait(Until.hasObject(By.desc("More options")), 8_000)) { "Home never appeared" }
}

/** Every tab, scrolled. */
fun MacrobenchmarkScope.tabsJourney() {
  scrollScreen()
  listOf("Apps", "Rules", "Activity", "Protect").forEach { name ->
    openTab(name)
    scrollScreen(repeats = 1)
  }
}

/** The picker for the apps to watch. Nothing is ticked. */
fun MacrobenchmarkScope.appPickerJourney() {
  openTab("Apps")
  tap(By.text("Choose apps"))
  check(device.wait(Until.hasObject(By.text("Done")), 8_000)) { "The app picker never opened" }
  goBack()
}

/** Settings and Help, both behind the top bar's menu. */
fun MacrobenchmarkScope.settingsAndHelpJourney() {
  tap(By.desc("More options"))
  tap(By.text("Settings"))
  scrollScreen()
  goBack()
  tap(By.desc("More options"))
  tap(By.text("Help"))
  scrollScreen()
  goBack()
}

/** Only the open tab shows its name; the others are icons that carry it as their description. */
private fun MacrobenchmarkScope.openTab(name: String) = tap(By.desc(name))

/**
 * Taps [selector] once it shows up, finding it afresh for every try: a transition between the find
 * and the tap leaves a held object stale. Fails when it never appears, so a blocked run doesn't
 * ship a profile without the main screens.
 */
fun MacrobenchmarkScope.tap(selector: BySelector) {
  check(tapIfShown(selector, 8_000)) { "Not on screen: $selector" }
}

/** Taps [selector] if it appears within [timeoutMs]; returns whether it did. */
fun MacrobenchmarkScope.tapIfShown(selector: BySelector, timeoutMs: Long): Boolean {
  if (!device.wait(Until.hasObject(selector), timeoutMs)) return false
  repeat(3) {
    val target = device.findObject(selector) ?: return false
    try {
      target.click()
      device.waitForIdle(IDLE_MS)
      return true
    } catch (_: StaleObjectException) {
      device.waitForIdle(IDLE_MS)
    }
  }
  return false
}

/** Swipes the middle of the screen up and back down. */
fun MacrobenchmarkScope.scrollScreen(repeats: Int = 2) {
  val x = device.displayWidth / 2
  val top = device.displayHeight / 3
  val bottom = device.displayHeight * 2 / 3
  repeat(repeats) {
    device.swipe(x, bottom, x, top, 15)
    device.waitForIdle(IDLE_MS)
  }
  repeat(repeats) {
    device.swipe(x, top, x, bottom, 15)
    device.waitForIdle(IDLE_MS)
  }
}

fun MacrobenchmarkScope.goBack() {
  device.pressBack()
  device.waitForIdle(IDLE_MS)
}
