# UninstallGuard (`v1.4.0` — Strictly Isolated Easy Mode)

A tiny, **100% offline**, zero-dependency Android self-control app built for your own phone.
Protects **only the exact apps you tick** (e.g., **BlockP**) + `UninstallGuard` itself from impulsive uninstallation — **without signing out of Google accounts** and **without any factory-reset risk**.

## Security & Isolation Guarantees
- **OS-Enforced Package Restriction (`android:packageNames`):** Android itself only delivers events from `com.android.settings`, `com.android.packageinstaller`, and `com.google.android.packageinstaller`. Zero access to Meta Muse, WhatsApp, Chrome, YouTube, banking apps, games, launchers, or SystemUI notifications.
- **No `getWindows()` & No `flagRetrieveInteractiveWindows`:** Cannot read background windows, status bars, or notification shades.
- **Exact Header & Standalone-Name Matching:** Pure, unit-tested `GuardDecisionEngine` (26 JUnit tests run in CI before every APK build).
- **Zero `INTERNET` Permission & Zero External Libraries Packaged.**
- **Local Block Log:** Shows the last 20 blocked attempts right inside the app (exact time, package, rule, and target name) — stored only on your device.
- **Anti-Clock-Tamper Timer:** Uses Android's monotonic hardware clock (`SystemClock.elapsedRealtime()`) + `BOOT_COUNT` and blocks `Settings → Date & Time` while locked.
- **Android 15 Edge-to-Edge Ready:** Proper `WindowInsets` handling so nothing overlaps the status bar or gesture bar.

## Build & Install
Every push to `main` runs `gradle testDebugUnitTest assembleDebug --no-daemon` in GitHub Actions and publishes `UninstallGuard-debug-apk` (`app-debug.apk`).

1. Copy `app-debug.apk` to your phone and install *(if updating from an older GitHub-built APK with a different ephemeral debug key, uninstall the old one while unlocked first)*.
2. Enable **Device Admin**, **Accessibility Guard** *(Android 13+: `App Info → ⋮ → Allow restricted settings` if grayed out)*, and **App battery usage → Unrestricted**.
3. Turn **Google Play Protect** back **ON** and turn **Developer options** **OFF**.
4. Tick **only BlockP** (verify the green **Active list** line shows `BlockP + UninstallGuard`).
5. Run a **`1 min (Test)`** lock first and check **both**:
   - **Must allow:** Meta Muse, Settings → Apps list, Accessibility list, uninstalling an unprotected app (e.g., MiniMisha).
   - **Must block:** BlockP App Info / Uninstall, UninstallGuard App Info / Uninstall / Device Admin deactivate / Accessibility detail toggle, Settings → Date & Time.
6. Check **Recent Block Log (Local Only)** inside the app to inspect the exact reason for every block.

## Honest Limits of Easy Mode
- Unlike Android **Device Owner (Strict Mode)**, Easy Mode can theoretically be bypassed via Android **Safe Mode** or `adb` from a PC (keep USB/Wireless debugging & Developer options turned OFF).
- For long locks (months/years), **Timer + PIN** gives you a safe exit anytime you genuinely need to uninstall.
