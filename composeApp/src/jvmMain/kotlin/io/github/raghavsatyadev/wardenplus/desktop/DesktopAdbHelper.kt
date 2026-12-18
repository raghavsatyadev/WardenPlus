package io.github.raghavsatyadev.wardenplus.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The WardenPlus builds that can be on a phone, side by side. */
internal enum class WardenBuild(val label: String, val packageId: String) {
  RELEASE("WardenPlus", "io.github.raghavsatyadev.wardenplus"),
  DEBUG("WardenPlus [D]", "io.github.raghavsatyadev.wardenplus.debug"),
}

/** What adb sees right now: the phone, the WardenPlus builds on it and which have the grant. */
internal data class PhoneCheck(
  val adbAvailable: Boolean = true,
  val serial: String? = null,
  val unauthorized: Boolean = false,
  val installed: List<WardenBuild> = emptyList(),
  val granted: Set<WardenBuild> = emptySet(),
) {
  val allGranted: Boolean
    get() = installed.isNotEmpty() && granted.containsAll(installed)

  /** The build whose command to show when the user runs it by hand. */
  val commandBuild: WardenBuild
    get() =
      installed.firstOrNull { it !in granted } ?: installed.firstOrNull() ?: WardenBuild.RELEASE

  /** What stands in the way of the grant, or null when it can run. */
  val problem: String?
    get() =
      when {
        !adbAvailable -> "adb was not found. Install Android Platform-Tools and add it to PATH."
        serial == null && unauthorized ->
          "Unlock the phone and tap Allow on the USB debugging prompt."
        serial == null -> "No phone found. Turn on USB debugging and connect the cable."
        installed.isEmpty() -> "WardenPlus is not on this phone. Install it there first."
        else -> null
      }
}

/** Result of running `adb shell pm grant <pkg> android.permission.WRITE_SECURE_SETTINGS`. */
internal data class AdbGrantResult(val succeeded: Boolean, val message: String)

internal object DesktopAdbHelper {
  private const val PERMISSION = "android.permission.WRITE_SECURE_SETTINGS"
  private val whitespace = Regex("\\s+")

  fun commandFor(build: WardenBuild): String = "adb shell pm grant ${build.packageId} $PERMISSION"

  /** Reads the connected phones and settles on the first one that has WardenPlus. */
  suspend fun checkPhone(): PhoneCheck =
    withContext(Dispatchers.IO) {
      val run = runProcess("adb", "devices") ?: return@withContext PhoneCheck(adbAvailable = false)
      val rows = run.second.lines().map { it.trim().split(whitespace) }.filter { it.size >= 2 }
      val checks = rows.filter { it[1] == "device" }.map { checkDevice(it[0]) }
      checks.firstOrNull { it.installed.isNotEmpty() }
        ?: checks.firstOrNull()
        ?: PhoneCheck(unauthorized = rows.any { it[1] == "unauthorized" })
    }

  private fun checkDevice(serial: String): PhoneCheck {
    val packages =
      runProcess(
          "adb",
          "-s",
          serial,
          "shell",
          "pm",
          "list",
          "packages",
          WardenBuild.RELEASE.packageId,
        )
        ?.second
        .orEmpty()
        .lines()
        .map { it.trim().removePrefix("package:") }
    val installed = WardenBuild.entries.filter { it.packageId in packages }
    val granted = installed.filter { isGranted(serial, it) }.toSet()
    return PhoneCheck(serial = serial, installed = installed, granted = granted)
  }

  private fun isGranted(serial: String, build: WardenBuild): Boolean =
    runProcess("adb", "-s", serial, "shell", "dumpsys", "package", build.packageId)
      ?.second
      .orEmpty()
      .contains("$PERMISSION: granted=true")

  /** Grants every WardenPlus build found on the phone. */
  suspend fun grant(phone: PhoneCheck): AdbGrantResult =
    withContext(Dispatchers.IO) {
      val serial = phone.serial
      val problem = phone.problem
      if (serial == null || problem != null) {
        return@withContext AdbGrantResult(false, problem ?: "No phone found.")
      }
      val failures =
        phone.installed.mapNotNull { build ->
          val outcome =
            runProcess("adb", "-s", serial, "shell", "pm", "grant", build.packageId, PERMISSION)
          when {
            outcome == null -> "adb is not available on PATH."
            outcome.first == 0 -> null
            else ->
              "${build.label}: ${outcome.second.trim().ifEmpty { "exit code ${outcome.first}" }}"
          }
        }
      if (failures.isEmpty()) {
        AdbGrantResult(true, "Granted for ${phone.installed.joinToString(" and ") { it.label }}.")
      } else {
        AdbGrantResult(false, failures.joinToString("\n"))
      }
    }

  private fun runProcess(vararg argv: String): Pair<Int, String>? = runCatching {
    val process = ProcessBuilder(*argv).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    process.waitFor() to output
  }
    .getOrNull()
}
