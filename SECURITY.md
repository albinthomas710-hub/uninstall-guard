# Security Policy

## Privacy & Permission Model

UninstallGuard is intentionally minimal and **100% offline**:

- **No `INTERNET` permission:** Android physically blocks the app from sending or receiving network traffic.
- **Only declared permission:** `android.permission.RECEIVE_BOOT_COMPLETED` (to re-evaluate lock state after reboot).
- **OS-restricted Accessibility scope:** `android:packageNames` restricts event delivery strictly to:
  - `com.android.settings`
  - `com.android.packageinstaller`
  - `com.google.android.packageinstaller`
- **No background window access:** `flagRetrieveInteractiveWindows` and `getWindows()` are prohibited.
- **No backup extraction:** `android:allowBackup="false"`.
- **PIN storage:** Random 16-byte salt + SHA-256 hash verified with constant-time `MessageDigest.isEqual`.

## Reporting a Vulnerability or Bypass

Because UninstallGuard is a self-control tool, please report:
- **False positives** (any unprotected app or non-target Settings screen being redirected)
- **Easy Mode bypasses** inside Settings or Package Installer
- **Clock-tampering edge cases**

Please open a GitHub issue with:
1. Phone model & Android version
2. Relevant line from **Recent Block Log (Local Only)** (do not include personal app data)
3. Exact steps to reproduce

For private security reports, use GitHub's **Security → Report a vulnerability** tab if enabled on the repository.
