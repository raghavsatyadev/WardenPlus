package io.github.raghavsatyadev.wardenplus

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Caller-verified entry point for sibling apps (e.g. CashbackPicker) that may be signed with a
 * different release keystore than WardenPlus. Authenticates the caller via an OS-forged
 * [PendingIntent] token (`creatorPackage`) paired with a signing-certificate SHA-256 allowlist.
 *
 * WardenPlus's own widgets and pinned home-screen shortcuts continue to use
 * [ProtectedLaunchActivity] directly (signature-permission gated).
 */
class SiblingLaunchActivity : ProtectedLaunchActivity() {
    override fun verifyCaller(): Boolean = TrustedCallers.isTrusted(this, intent)
}

internal object TrustedCallers {
    const val EXTRA_CALLER_TOKEN = "io.github.raghavsatyadev.wardenplus.extra.CALLER_TOKEN"

    // Public signing-certificate SHA-256 fingerprints for trusted sibling release apps.
    private val ALLOWLIST: Map<String, Set<String>> = mapOf(
        "io.github.raghavsatyadev.cashbackpicker" to setOf(
            "2ad7f2f2959ccce368e08365a810dcb66cc295a70510e425aae2f9084dafe7eb",
        ),
    )

    fun isTrusted(context: Context, intent: Intent): Boolean {
        val token = extractCallerToken(intent) ?: return false
        val callerPkg = token.creatorPackage ?: return false
        val callerDigests = signingSha256Digests(context.packageManager, callerPkg)
        if (callerDigests.isEmpty()) return false

        // Same-key siblings (including DevDebug <-> DevDebug).
        val ownDigests = signingSha256Digests(context.packageManager, context.packageName)
        if (callerDigests.any { it in ownDigests }) return true

        // Explicitly allowlisted cross-keystore sibling release apps.
        val allowed = ALLOWLIST[callerPkg] ?: return false
        return callerDigests.any { it in allowed }
    }

    @Suppress("DEPRECATION")
    private fun extractCallerToken(intent: Intent): PendingIntent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_CALLER_TOKEN, PendingIntent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_CALLER_TOKEN)
        }

    @Suppress("DEPRECATION")
    private fun signingSha256Digests(pm: PackageManager, packageName: String): Set<String> {
        val signatures = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo ?: return emptySet()
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
            } else {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures
            }
        }.getOrNull() ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        return signatures.mapTo(HashSet()) { sig ->
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }
}
