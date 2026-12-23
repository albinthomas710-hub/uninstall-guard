<p align="center">
  <img src="docs/banner.svg" alt="UninstallGuard banner" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/albinthomas710-hub/uninstall-guard/actions/workflows/build-apk.yml">
    <img src="https://github.com/albinthomas710-hub/uninstall-guard/actions/workflows/build-apk.yml/badge.svg" alt="CI Build" />
  </a>
  <a href="https://github.com/albinthomas710-hub/uninstall-guard/releases/latest">
    <img src="https://img.shields.io/github/v/release/albinthomas710-hub/uninstall-guard?color=10B981&label=release" alt="Latest Release" />
  </a>
  <img src="https://img.shields.io/badge/Android-8.0%20--%2016%20(API%2026--35)-3DDC84?logo=android&logoColor=white" alt="Android 8.0 to 16" />
  <img src="https://img.shields.io/badge/APK-~46%20KB-0F172A" alt="APK size ~46 KB" />
  <img src="https://img.shields.io/badge/permissions-NO%20INTERNET-10B981" alt="No Internet Permission" />
  <img src="https://img.shields.io/badge/unit%20tests-28%20passing-6366F1" alt="28 Unit Tests" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/license-MIT-blue" alt="MIT License" />
  </a>
</p>

<p align="center">
  <strong>Stop paying monthly subscriptions just to stop yourself from uninstalling your own blocker app.</strong><br/>
  UninstallGuard is a tiny, auditable, 100% offline Android app that protects <em>only</em> the apps you select during an active self-control lock — with <strong>zero internet permission</strong>, <strong>zero third-party SDKs</strong>, and <strong>no Google account sign-out required</strong>.
</p>

---

## Why UninstallGuard?

Most content-blocking and digital-wellbeing apps (BlockP, AppBlock, BlockerHero, etc.) give away core blocking for free, then lock **Uninstall Prevention** behind recurring subscriptions.

UninstallGuard solves that single job cleanly and transparently:
- Select the exact app(s) you want protected (e.g., **BlockP**, **AppBlock**, **StayFocused**).
- Start a **Timer** (minutes, hours, days, **months, or years**), an **Accountability PIN**, or **Timer + PIN**.
- While locked, trying to uninstall a protected app — or deactivate UninstallGuard itself — immediately sends you back to the Home screen.

| Feature | UninstallGuard | Typical Paid Blocker Add-on |
| :--- | :---: | :---: |
| **Price** | Free & Open Source (MIT) | Subscription / Paywall |
| **APK Size** | **~46 KB** | 20–100+ MB |
| **`INTERNET` Permission** | **None (offline by OS)** | Usually required |
| **Third-Party SDKs / Trackers** | **0** | Often multiple |
| **Google Account Logout Needed** | **No** | Sometimes (Device Owner) |
| **OS-Level Event Restriction** | **Yes (`android:packageNames`)** | Varies |
| **Local Block Audit Log** | **Yes (last 20 events)** | Rarely |
| **Android 15/16 Compose `SpaActivity`** | **Yes (live-tested)** | Varies |
| **Battery Impact** | **< 1% / day (event-driven)** | Higher |

---

## Architecture & Strict Isolation

UninstallGuard is designed around the **principle of least privilege**. Android itself enforces which packages can ever send an accessibility event to the service:

```mermaid
flowchart LR
    U["User Apps & SystemUI<br/>(WhatsApp, Chrome, Banking, AI apps,<br/>Notifications, Launchers)"] -- "Blocked by OS<br/>(android:packageNames)" --> X["Never Delivered"]
    S["com.android.settings<br/>com.android.packageinstaller<br/>com.google.android.packageinstaller"] --> A["GuardAccessibilityService<br/>(no getWindows())"]
    A --> E["GuardDecisionEngine<br/>(pure Java, 28 unit tests)"]
    E -- "Unprotected app /<br/>main lists / unlocked" --> ALLOW["ALLOW<br/>(do nothing)"]
    E -- "Exact header match or<br/>standalone uninstall dialog" --> HOME["GLOBAL_ACTION_HOME<br/>+ Local Block Log"]
```

### Engineering Highlights
- **OS-Enforced Isolation (`android:packageNames`):** Declares only `com.android.settings`, `com.android.packageinstaller`, and `com.google.android.packageinstaller` in [`accessibility_service_config.xml`](app/src/main/res/xml/accessibility_service_config.xml). `flagRetrieveInteractiveWindows` and `getWindows()` are **never** used — notifications, status bar, and background apps are unreadable.
- **Exact Matching (Zero Substring False Positives):** [`GuardDecisionEngine.java`](app/src/main/java/com/local/uninstallguard/GuardDecisionEngine.java) is a pure-Java, zero-Android-dependency engine using exact normalized title matching on App Info and standalone word-boundary matching on Uninstall dialogs (so protecting `BlockP` never interferes with `BlockPlayer`, `Notes`, or the main `All apps` list).
- **Android 15/16 Jetpack Compose Support:** Detects App Info screens rendered via `com.android.settings/.spa.SpaActivity` (where legacy `entity_header_title` view IDs no longer exist) alongside classic `InstalledAppDetails` views.
- **Anti-Clock-Tamper Timer:** Uses Android's monotonic hardware clock (`SystemClock.elapsedRealtime()`) + `BOOT_COUNT`, caps offline reboot clock credit to 24h per reboot, and blocks `Settings → Date & Time` while locked.
- **Cryptographic PIN Safety:** Optional 4–8 digit accountability PIN stored strictly as a random 16-byte salted **SHA-256** hash with constant-time comparison (`MessageDigest.isEqual`).
- **Full Transparency:** Built-in **Recent Block Log (Local Only)** shows the timestamp, system package, exact rule, and target app name for the last 20 blocked attempts.
- **Zero Runtime Bloat:** Zero external dependencies packaged in the APK (only test-scoped JUnit 4 for CI). `android:allowBackup="false"`. Proper Android 15 `WindowInsets` edge-to-edge support.

---

## Install (Quick Start)

1. Download **`app-debug.apk`** from the [latest release](https://github.com/albinthomas710-hub/uninstall-guard/releases/latest) (or build from source below).
2. Install it on your Android phone (Android 8.0 – 16).
   - *About Google Play Protect:* Google automatically flags **any** sideloaded app using `AccessibilityService`. You can verify our full manifest ([`AndroidManifest.xml`](app/src/main/AndroidManifest.xml)) has **zero `INTERNET`**, SMS, contacts, camera, mic, or storage permissions — only `RECEIVE_BOOT_COMPLETED`. Temporarily pause Play Protect to install, then turn Play Protect right back ON (or install via `adb install app-debug.apk`).
3. Open **UninstallGuard**:
   - Turn **Device Admin** **ON**.
   - Turn **Accessibility Guard** **ON** *(Android 13+: if grayed out, tap **Open UninstallGuard App Info → ⋮ → Allow restricted settings** first)*.
   - *(Recommended)* In **App Info → App battery usage**, set **Unrestricted** so Android doesn't pause the listener while sleeping.
4. Tick **only** the app(s) you want protected (confirm the green **Active list** line).
5. Run a **`1 min (Test)`** lock first! Verify:
   - **Must block:** Protected app App Info / Uninstall dialog, UninstallGuard App Info / Uninstall / Device Admin deactivate / Accessibility detail switch, Date & Time.
   - **Must allow:** All other apps, `Settings → Apps` list, `Accessibility` list, and uninstalling any unprotected app.
6. Set your real lock (**Timer Only**, **PIN Only**, or **Timer + PIN** — recommended for multi-month / multi-year locks so you always have a safe exit if you ever genuinely need one).

> **Security Tip:** Turn **Developer options / USB debugging / Wireless debugging** back **OFF** after installing via `adb`.

---

## Build From Source

Requires JDK 17 and Android SDK 35 (`platforms;android-35`, `build-tools;35.0.0`):

```bash
git clone https://github.com/albinthomas710-hub/uninstall-guard.git
cd uninstall-guard
gradle testDebugUnitTest assembleDebug --no-daemon
```

The compiled APK lands at `app/build/outputs/apk/debug/app-debug.apk`.
Every push to `main` also runs all **28 JUnit tests** and publishes the APK automatically in GitHub Actions.

---

## Honest Threat Model & Limitations

UninstallGuard intentionally uses **Easy Mode** (`Device Admin` + strictly isolated `AccessibilityService`) so you **never** have to remove your Google accounts or risk a factory reset.

- **Stops:** Casual and impulsive uninstalls, App Info / Archive / Force Stop / Clear Data on protected apps, deactivating Device Admin or Accessibility for UninstallGuard, shortening the timer, unchecking protected apps, and advancing the device clock.
- **Does not stop (OS design limit):** Android **Safe Mode** (temporarily disables third-party Accessibility services) or `adb` uninstall from a computer while debugging is enabled. If you want OS-hardened protection against Safe Mode/ADB, Android requires **Device Owner** provisioning (`DevicePolicyManager.setUninstallBlocked`), which is on the roadmap as an optional mode.

---

## Roadmap

- [ ] Optional **Device Owner (Strict Mode)** toggle for users who want Safe-Mode-proof OS locks
- [ ] Additional OEM `Settings` / `PackageInstaller` layout tests (Samsung One UI, Xiaomi HyperOS, ColorOS, Vivo)
- [ ] `GuardPrefs` unit tests for monotonic timer, reboot cap, and PIN verification
- [ ] Optional signed release APK with persistent keystore in GitHub Actions
- [ ] Localization (`strings.xml` translations)

---

## Contributing & Security

- Contributions are welcome! Read [`CONTRIBUTING.md`](CONTRIBUTING.md) before opening a PR (strict rule: **never** add `INTERNET` permission or `getWindows()`).
- Found a bypass or false positive? Open a [bug report](.github/ISSUE_TEMPLATE/bug_report.yml) with your Android version, phone model, and the relevant line from **Recent Block Log**.
- Security details live in [`SECURITY.md`](SECURITY.md).

## License

Released under the [MIT License](LICENSE).

<p align="center">
  If UninstallGuard saved you a subscription or helped you stay focused, consider giving it a ⭐ on GitHub!
</p>
