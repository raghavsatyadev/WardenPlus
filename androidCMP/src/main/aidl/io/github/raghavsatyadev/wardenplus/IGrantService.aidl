package io.github.raghavsatyadev.wardenplus;

/** Runs inside Shizuku's shell-privileged process. See GrantUserService. */
interface IGrantService {
    /** Reserved transaction code Shizuku uses to stop a user service. */
    void destroy() = 16777114;

    /** Grants WRITE_SECURE_SETTINGS to packageName. Returns "" on success, otherwise pm's output. */
    String grantWriteSecureSettings(String packageName) = 1;

    /**
     * Hides/freezes packages for user 0.
     * mode: 0 = DEEP_HIDE (pm uninstall -k --user 0), 1 = DISABLE (pm disable-user), 2 = SUSPEND (pm suspend).
     * Returns "" on full success, or newline-separated "pkg: error" lines.
     */
    String hidePackages(in String[] packages, int mode) = 2;

    /**
     * Restores packages for user 0.
     * mode: 0 = DEEP_HIDE (pm install-existing --user 0), 1 = DISABLE (pm enable), 2 = SUSPEND (pm unsuspend).
     * Returns "" on full success, or newline-separated "pkg: error" lines.
     */
    String restorePackages(in String[] packages, int mode) = 3;
}
