package io.github.raghavsatyadev.wardenplus

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Started by Shizuku in a separate process running as the shell user (uid 2000) or root.
 * Handles the one-time WRITE_SECURE_SETTINGS grant plus unrooted package hiding:
 * - MODE_DEEP_HIDE: backs up all base+split APKs to /data/local/tmp/wardenplus_apks/<pkg>,
 *   verifies byte counts, runs `pm uninstall -k --user 0` (makes app 100% invisible to banking
 *   PackageManager scans while keeping app data), and restores via `pm install-existing` or
 *   multi-APK `pm install-create/write/commit` from the verified backup.
 * - MODE_DISABLE: `pm disable-user --user 0` / `pm enable --user 0`.
 * - MODE_SUSPEND: `pm suspend --user 0` / `pm unsuspend --user 0`.
 */
class GrantUserService : IGrantService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun grantWriteSecureSettings(packageName: String): String {
        if (!PACKAGE_NAME.matches(packageName)) return "invalid package name"
        return runPmCmd(CMD_TIMEOUT_MS, "/system/bin/pm", "grant", packageName, "android.permission.WRITE_SECURE_SETTINGS")
    }

    override fun hidePackages(packages: Array<out String>?, mode: Int): String {
        if (packages.isNullOrEmpty()) return ""
        val failures = mutableListOf<String>()
        for (pkg in packages) {
            if (!PACKAGE_NAME.matches(pkg) || pkg in PROTECTED_PACKAGES) {
                failures += "$pkg: refused"
                continue
            }
            val err = when (mode) {
                MODE_DEEP_HIDE -> deepHidePackage(pkg)
                MODE_DISABLE -> {
                    runRaw(CMD_TIMEOUT_MS, "/system/bin/am", "force-stop", "--user", "0", pkg)
                    runPmCmd(CMD_TIMEOUT_MS, "/system/bin/pm", "disable-user", "--user", "0", pkg)
                }
                MODE_SUSPEND -> {
                    runRaw(CMD_TIMEOUT_MS, "/system/bin/am", "force-stop", "--user", "0", pkg)
                    runSuspendCmd(pkg, suspend = true)
                }
                else -> "unknown mode $mode"
            }
            if (err.isNotEmpty()) {
                val singleLine = err.replace(NEWLINES, " ").trim()
                failures += "$pkg: $singleLine"
            }
        }
        return failures.joinToString("\n")
    }

    override fun restorePackages(packages: Array<out String>?, mode: Int): String {
        if (packages.isNullOrEmpty()) return ""
        val failures = mutableListOf<String>()
        for (pkg in packages) {
            if (!PACKAGE_NAME.matches(pkg)) {
                failures += "$pkg: invalid"
                continue
            }
            val err = when (mode) {
                MODE_DEEP_HIDE -> restoreDeepHiddenPackage(pkg)
                MODE_DISABLE -> runPmCmd(CMD_TIMEOUT_MS, "/system/bin/pm", "enable", "--user", "0", pkg)
                MODE_SUSPEND -> runSuspendCmd(pkg, suspend = false)
                else -> "unknown mode $mode"
            }
            if (err.isNotEmpty()) {
                val singleLine = err.replace(NEWLINES, " ").trim()
                failures += "$pkg: $singleLine"
            }
        }
        return failures.joinToString("\n")
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        val (code, out) = runRaw(CMD_TIMEOUT_MS, "/system/bin/pm", "path", "--user", "0", pkg)
        return code == 0 && out.lineSequence().any { it.trim().startsWith("package:") }
    }

    private fun readInstaller(pkg: String): String? {
        val (code, out) = runRaw(CMD_TIMEOUT_MS, "/system/bin/pm", "list", "packages", "-i", "--user", "0", pkg)
        if (code != 0) return null
        val prefix = "package:$pkg"
        for (line in out.lineSequence()) {
            val trimmed = line.trim()
            if (!trimmed.startsWith(prefix)) continue
            val rest = trimmed.removePrefix(prefix)
            if (rest.isNotEmpty() && !rest[0].isWhitespace()) continue
            val idx = rest.indexOf("installer=")
            if (idx < 0) continue
            val installer = rest.substring(idx + "installer=".length).trim().split(Regex("\\s+")).firstOrNull()
            if (!installer.isNullOrEmpty() && installer != "null" && PACKAGE_NAME.matches(installer)) {
                return installer
            }
        }
        return null
    }

    private fun deepHidePackage(pkg: String): String {
        val (pathCode, pathOut) = runRaw(CMD_TIMEOUT_MS, "/system/bin/pm", "path", "--user", "0", pkg)
        val apkPaths = pathOut.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (pathCode != 0 || apkPaths.isEmpty()) {
            return "could not locate APKs for backup"
        }

        val installer = readInstaller(pkg)
        val backupDir = File(APK_BACKUP_ROOT, pkg)
        try {
            if (backupDir.exists()) backupDir.deleteRecursively()
            if (!backupDir.mkdirs()) return "failed to create APK backup dir"
            apkPaths.forEachIndexed { idx, srcPath ->
                val src = File(srcPath)
                if (!src.isFile || src.length() <= 0L) {
                    backupDir.deleteRecursively()
                    return "unreadable APK: $srcPath"
                }
                val dst = File(backupDir, "split_$idx.apk")
                src.copyTo(dst, overwrite = true)
                if (!dst.isFile || dst.length() != src.length()) {
                    backupDir.deleteRecursively()
                    return "incomplete APK backup for $srcPath"
                }
            }
            if (installer != null) {
                runCatching { File(backupDir, INSTALLER_FILE).writeText(installer) }
            }
        } catch (e: Exception) {
            backupDir.deleteRecursively()
            return "APK backup failed: ${e.message}"
        }

        runRaw(CMD_TIMEOUT_MS, "/system/bin/am", "force-stop", "--user", "0", pkg)
        val err = runPmCmd(CMD_TIMEOUT_MS, "/system/bin/pm", "uninstall", "-k", "--user", "0", pkg)
        // Verify actual state with `pm path` rather than trusting pm's output alone:
        // never delete the backup if the package is already gone.
        val stillInstalled = isPackageInstalled(pkg)
        if (!stillInstalled) {
            return ""
        }
        backupDir.deleteRecursively()
        return err.ifEmpty { "package still installed after uninstall" }
    }

    private fun restoreDeepHiddenPackage(pkg: String): String {
        val backupDir = File(APK_BACKUP_ROOT, pkg)
        // Fast path: system apps or apps installed in another profile restore instantly.
        val existingErr = runPmCmd(INSTALL_TIMEOUT_MS, "/system/bin/pm", "install-existing", "--user", "0", pkg)
        if (existingErr.isEmpty() && isPackageInstalled(pkg)) {
            runCatching { backupDir.deleteRecursively() }
            return ""
        }

        val apks = backupDir.listFiles { f -> f.isFile && f.name.endsWith(".apk") && f.length() > 0L }
            ?.sortedBy { it.name }
            .orEmpty()
        if (apks.isEmpty()) {
            return "no APK backup found ($existingErr)"
        }

        val installer = runCatching {
            File(backupDir, INSTALLER_FILE).takeIf { it.isFile }?.readText()?.trim()
                ?.takeIf { PACKAGE_NAME.matches(it) }
        }.getOrNull()
        val createArgs = buildList {
            add("/system/bin/pm")
            add("install-create")
            add("-r")
            if (installer != null) {
                add("-i")
                add(installer)
            }
            add("--user")
            add("0")
        }
        val (createCode, createOut) = runRaw(INSTALL_TIMEOUT_MS, *createArgs.toTypedArray())
        val sessionId = SESSION_ID_REGEX.find(createOut)?.groupValues?.get(1)
        if (createCode != 0 || sessionId == null) {
            return createOut.ifEmpty { "pm install-create failed ($createCode)" }
        }

        for (apk in apks) {
            val writeErr = runPmCmd(
                INSTALL_TIMEOUT_MS,
                "/system/bin/pm",
                "install-write",
                "-S",
                apk.length().toString(),
                sessionId,
                apk.name,
                apk.absolutePath,
            )
            if (writeErr.isNotEmpty()) {
                runRaw(CMD_TIMEOUT_MS, "/system/bin/pm", "install-abandon", sessionId)
                return writeErr
            }
        }

        val commitErr = runPmCmd(INSTALL_TIMEOUT_MS, "/system/bin/pm", "install-commit", sessionId)
        if (commitErr.isNotEmpty() || !isPackageInstalled(pkg)) {
            if (commitErr.isNotEmpty()) {
                runRaw(CMD_TIMEOUT_MS, "/system/bin/pm", "install-abandon", sessionId)
            }
            return commitErr.ifEmpty { "package not installed after install-commit" }
        }

        runCatching { backupDir.deleteRecursively() }
        return ""
    }

    private fun runSuspendCmd(pkg: String, suspend: Boolean): String {
        val verb = if (suspend) "suspend" else "unsuspend"
        val (code, output) = runRaw(CMD_TIMEOUT_MS, "/system/bin/pm", verb, "--user", "0", pkg)
        if (code != 0) return output.ifEmpty { "pm $verb exited with $code" }
        val lower = output.lowercase()
        if (hasErrorToken(lower)) return output
        val expected = if (suspend) "new suspended state: true" else "new suspended state: false"
        if (lower.contains("new suspended state:") && !lower.contains(expected)) {
            return output
        }
        return ""
    }

    private fun runPmCmd(timeoutMs: Long, vararg argv: String): String {
        val (code, output) = runRaw(timeoutMs, *argv)
        if (code != 0) return output.ifEmpty { "${argv[0]} exited with $code" }
        if (hasErrorToken(output.lowercase())) return output
        return ""
    }

    private fun hasErrorToken(lower: String): Boolean =
        lower.contains("failure") ||
            lower.contains("exception") ||
            lower.contains("error:") ||
            lower.contains("unknown package") ||
            lower.contains("cannot be disabled")

    private fun runRaw(timeoutMs: Long, vararg argv: String): Pair<Int, String> = try {
        val process = ProcessBuilder(*argv).redirectErrorStream(true).start()
        val outputBuf = StringBuilder()
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().use { r ->
                    outputBuf.append(r.readText())
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
            runCatching { reader.join(1_000L) }
            1 to "command timed out after ${timeoutMs / 1000}s"
        } else {
            runCatching { reader.join(1_000L) }
            process.exitValue() to outputBuf.toString().trim()
        }
    } catch (e: Exception) {
        1 to (e.message ?: "command failed")
    }

    companion object {
        const val MODE_DEEP_HIDE = 0
        const val MODE_DISABLE = 1
        const val MODE_SUSPEND = 2

        private const val CMD_TIMEOUT_MS = 15_000L
        private const val INSTALL_TIMEOUT_MS = 60_000L
        private const val APK_BACKUP_ROOT = "/data/local/tmp/wardenplus_apks"
        private const val INSTALLER_FILE = "installer.txt"
        private val SESSION_ID_REGEX = Regex("\\[(\\d+)]")
        private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
        private val NEWLINES = Regex("[\\r\\n]+")

        /** Never allow hiding core Android, Play services, installers, Shizuku, or WardenPlus itself. */
        val PROTECTED_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.shell",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.google.android.gms",
            "com.google.android.gsf",
            "moe.shizuku.privileged.api",
            "io.github.raghavsatyadev.wardenplus",
            "io.github.raghavsatyadev.wardenplus.debug",
        )
    }
}
