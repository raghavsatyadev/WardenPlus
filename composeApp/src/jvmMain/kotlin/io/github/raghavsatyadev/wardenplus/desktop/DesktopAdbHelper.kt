package io.github.raghavsatyadev.wardenplus.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Build flavors the Desktop ADB Helper can grant WRITE_SECURE_SETTINGS to. */
internal enum class DesktopTargetBuild(
  val optionId: String,
  val label: String,
  val packageIds: List<String>,
) {
  RELEASE(
    optionId = "release",
    label = "WardenPlus (Play / GitHub Release)",
    packageIds = listOf("io.github.raghavsatyadev.wardenplus"),
  ),
  DEBUG(
    optionId = "debug",
    label = "WardenPlus [D] (Debug Build)",
    packageIds = listOf("io.github.raghavsatyadev.wardenplus.debug"),
  ),
  BOTH(
    optionId = "both",
    label = "Both Release & Debug",
    packageIds =
      listOf(
        "io.github.raghavsatyadev.wardenplus",
        "io.github.raghavsatyadev.wardenplus.debug",
      ),
  );

  companion object {
    fun fromOptionId(id: String?): DesktopTargetBuild =
      entries.firstOrNull { it.optionId == id } ?: RELEASE
  }
}

/** Snapshot of local ADB availability and connected authorized devices. */
internal data class AdbDeviceCheck(
  val adbAvailable: Boolean = false,
  val authorizedDevices: List<String> = emptyList(),
  val unauthorizedCount: Int = 0,
  val error: String? = null,
)

/** Result of running `adb shell pm grant <pkg> android.permission.WRITE_SECURE_SETTINGS`. */
internal data class AdbGrantResult(
  val succeeded: Boolean,
  val message: String,
)

internal object DesktopAdbHelper {
  private const val PERMISSION = "android.permission.WRITE_SECURE_SETTINGS"

  fun commandFor(packageId: String): String = "adb shell pm grant $packageId $PERMISSION"

  suspend fun checkDevices(): AdbDeviceCheck =
    withContext(Dispatchers.IO) {
      val run = runProcess("adb", "devices")
      if (run == null) {
        return@withContext AdbDeviceCheck(
          adbAvailable = false,
          error = "adb was not found on PATH. Install Android Platform-Tools or copy the command below.",
        )
      }
      val lines = run.second.lines().drop(1).map { it.trim() }.filter { it.isNotEmpty() }
      val authorized = mutableListOf<String>()
      var unauthorized = 0
      for (line in lines) {
        val parts = line.split(Regex("\\s+"))
        if (parts.size >= 2) {
          when (parts[1]) {
            "device" -> authorized.add(parts[0])
            "unauthorized" -> unauthorized++
          }
        }
      }
      AdbDeviceCheck(
        adbAvailable = true,
        authorizedDevices = authorized,
        unauthorizedCount = unauthorized,
        error =
          when {
            authorized.isNotEmpty() -> null
            unauthorized > 0 -> "Unlock your phone and tap Allow on the USB debugging prompt."
            else -> "No Android phone detected over USB. Turn on USB debugging and reconnect."
          },
      )
    }

  suspend fun grantPermission(build: DesktopTargetBuild, deviceSerial: String? = null): AdbGrantResult =
    withContext(Dispatchers.IO) {
      val results = mutableListOf<String>()
      var allOk = true
      for (pkg in build.packageIds) {
        val args = buildList {
          add("adb")
          if (!deviceSerial.isNullOrBlank()) {
            add("-s")
            add(deviceSerial)
          }
          addAll(listOf("shell", "pm", "grant", pkg, PERMISSION))
        }
        val outcome = runProcess(*args.toTypedArray())
        if (outcome == null) {
          return@withContext AdbGrantResult(
            succeeded = false,
            message = "adb is not available on PATH.",
          )
        }
        if (outcome.first == 0) {
          results.add("Granted for $pkg")
        } else {
          allOk = false
          val detail = outcome.second.trim().ifEmpty { "exit code ${outcome.first}" }
          results.add("$pkg: $detail")
        }
      }
      AdbGrantResult(succeeded = allOk, message = results.joinToString(" | "))
    }

  private fun runProcess(vararg argv: String): Pair<Int, String>? =
    runCatching {
      val process = ProcessBuilder(*argv).redirectErrorStream(true).start()
      val output = process.inputStream.bufferedReader().use { it.readText() }
      val exitCode = process.waitFor()
      exitCode to output
    }.getOrNull()
}
