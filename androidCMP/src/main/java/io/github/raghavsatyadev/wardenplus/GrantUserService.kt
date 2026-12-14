package io.github.raghavsatyadev.wardenplus

import java.io.File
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
        return runPmCmd("/system/bin/pm", "grant", packageName, "android.permission.WRITE_SECURE_SETTINGS")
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
                    runRaw("/system/bin/am", "force-stop", "--user", "0", pkg)
                    runPmCmd("/system/bin/pm", "disable-user", "--user", "0", pkg)
                }
                MODE_SUSPEND -> {
                    runRaw("/system/bin/am", "force-stop", "--user", "0", pkg)
                    runSuspendCmd(pkg, suspend = true)
                }
                else -> "unknown mode $mode"
            }
            if (err.isNotEmpty()) failures += "$pkg: $err"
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
                MODE_DISABLE -> runPmCmd("/system/bin/pm", "enable", "--user", "0", pkg)
                MODE_SUSPEND -> runSuspendCmd(pkg, suspend = false)
                else -> "unknown mode $mode"
            }
            if (err.isNotEmpty()) failures += "$pkg: $err"
        }
        return failures.joinToString("\n")
    }

    private fun deepHidePackage(pkg: String): String {
        val (pathCode, pathOut) = runRaw("/system/bin/pm", "path", "--user", "0", pkg)
        val apkPaths = pathOut.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (pathCode != 0 || apkPaths.isEmpty()) {
            return "could not locate APKs for backup"
        }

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
        } catch (e: Exception) {
            backupDir.deleteRecursively()
            return "APK backup failed: ${e.message}"
        }

        runRaw("/system/bin/am", "force-stop", "--user", "0", pkg)
        val err = runPmCmd("/system/bin/pm", "uninstall", "-k", "--user", "0", pkg)
        if (err.isNotEmpty()) {
            backupDir.deleteRecursively()
            return err
        }
        return ""
    }

    private fun restoreDeepHiddenPackage(pkg: String): String {
        val backupDir = File(APK_BACKUP_ROOT, pkg)
        // Fast path: system apps or apps installed in another profile restore instantly.
        val existingErr = runPmCmd("/system/bin/pm", "install-existing", "--user", "0", pkg)
        if (existingErr.isEmpty()) {
            runCatching { backupDir.deleteRecursively() }
            return ""
        }

        val apks = backupDir.listFiles { f -> f.isFile && f.name.endsWith(".apk") && f.length() > 0L }
            ?.sortedBy { it.name }
            .orEmpty()
        if (apks.isEmpty()) {
            return "no APK backup found ($existingErr)"
        }

        val (createCode, createOut) = runRaw("/system/bin/pm", "install-create", "-r", "--user", "0")
        val sessionId = SESSION_ID_REGEX.find(createOut)?.groupValues?.get(1)
        if (createCode != 0 || sessionId == null) {
            return createOut.ifEmpty { "pm install-create failed ($createCode)" }
        }

        for (apk in apks) {
            val writeErr = runPmCmd(
                "/system/bin/pm",
                "install-write",
                "-S",
                apk.length().toString(),
                sessionId,
                apk.name,
                apk.absolutePath,
            )
            if (writeErr.isNotEmpty()) {
                runRaw("/system/bin/pm", "install-abandon", sessionId)
                return writeErr
            }
        }

        val commitErr = runPmCmd("/system/bin/pm", "install-commit", sessionId)
        if (commitErr.isNotEmpty()) {
            runRaw("/system/bin/pm", "install-abandon", sessionId)
            return commitErr
        }

        runCatching { backupDir.deleteRecursively() }
        return ""
    }

    private fun runSuspendCmd(pkg: String, suspend: Boolean): String {
        val verb = if (suspend) "suspend" else "unsuspend"
        val (code, output) = runRaw("/system/bin/pm", verb, "--user", "0", pkg)
        if (code != 0) return output.ifEmpty { "pm $verb exited with $code" }
        val lower = output.lowercase()
        if (hasErrorToken(lower)) return output
        val expected = if (suspend) "new suspended state: true" else "new suspended state: false"
        if (lower.contains("new suspended state:") && !lower.contains(expected)) {
            return output
        }
        return ""
    }

    private fun runPmCmd(vararg argv: String): String {
        val (code, output) = runRaw(*argv)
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

    private fun runRaw(vararg argv: String): Pair<Int, String> = try {
        val process = ProcessBuilder(*argv).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
        process.waitFor() to output
    } catch (e: Exception) {
        1 to (e.message ?: "command failed")
    }

    companion object {
        const val MODE_DEEP_HIDE = 0
        const val MODE_DISABLE = 1
        const val MODE_SUSPEND = 2

        private const val APK_BACKUP_ROOT = "/data/local/tmp/wardenplus_apks"
        private val SESSION_ID_REGEX = Regex("\\[(\\d+)]")
        private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")

        /** Never allow hiding core Android, Shizuku, or WardenPlus itself. */
        val PROTECTED_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.shell",
            "moe.shizuku.privileged.api",
            "io.github.raghavsatyadev.wardenplus",
            "io.github.raghavsatyadev.wardenplus.debug",
        )
    }
}
