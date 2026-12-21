# UninstallGuard (Easy Mode)

A tiny, **100% offline**, zero-dependency Android self-control app built for your own phone.
It protects **BlockP** (and any other app you select) from impulsive uninstallation during urges — **without signing out of Google accounts** and **without any factory-reset risk**.

## Features
- **Easy Mode (Device Admin + Accessibility Guard):** No Google account logout, no Device Owner provisioning.
- **Protects Target Apps & Itself:** While locked, if you try to open **App Info**, **Uninstall**, **Force Stop**, **Clear Data**, **Device Admin deactivation**, or **UninstallGuard's Accessibility toggle**, it immediately sends you back to the Home screen.
- **Flexible Lock Styles:**
  - **Timer Only:** Minutes, hours, days, **months, or years** (includes a `1 min (Test)` preset).
  - **PIN Only:** Locked until your 4–8 digit accountability PIN is entered.
  - **Timer + PIN:** Wait until the timer ends **or** unlock early with your PIN (great safety net for multi-month / multi-year locks so you're never stuck!).
- **Extend-only while locked:** You can add more time (`+1 Day`, `+1 Month`) or add more protected apps while locked, but you cannot shorten the timer or uncheck protected apps.
- **100% Private:** Does not even declare `INTERNET` permission.

---

## Step 1: Build the APK

Your PC already has `adb` and Java, but no Android SDK yet. The easiest way to compile the APK for free is **GitHub Actions** (no heavy downloads on your PC):

### Option A: Free Cloud Build (GitHub Actions — Easiest)
1. Create a free GitHub repository (private is fine).
2. Upload all files inside this `UninstallGuard` folder (including `.github/workflows/build-apk.yml`).
3. Open the **Actions** tab → click **Build UninstallGuard APK** → click **Run workflow**.
4. After ~1–2 minutes, open the finished run and download **`UninstallGuard-debug-apk`**.
5. Extract `app-debug.apk`.

### Option B: Build Locally with Android Studio
1. Open this `UninstallGuard` folder in Android Studio.
2. Wait for Gradle sync to finish.
3. Click **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Find the APK at `app/build/outputs/apk/debug/app-debug.apk`.

---

## Step 2: Install on Your Phone

Copy `app-debug.apk` to your phone and tap to install, **or** install from your PC with `adb`:

```powershell
adb install app-debug.apk
```

*(If you used Wireless debugging to install, turn **Wireless debugging** back OFF right afterward.)*

---

## Step 3: Turn On Easy Mode (1 minute)

1. Open **UninstallGuard**.
2. Under **1. Easy Mode Setup**:
   - Tap **Enable** next to **Device Admin** → confirm **Activate**.
   - Tap **Enable** next to **Accessibility Guard** → turn on **UninstallGuard Protection**.
     - *Android 13 / 14 / 15 note:* If the toggle is grayed out, tap **Open UninstallGuard App Info** → top-right **⋮** menu → **Allow restricted settings** → then go back and enable Accessibility.
3. Under **2. Protected Apps**:
   - Search and check **BlockP** (plus any other app you want protected).

---

## Step 4: Test First, Then Lock

1. Choose **Timer Only** or **Timer + PIN**.
2. Tap **`1 min (Test)`** and tap **Start Protection Lock**.
3. Try to uninstall **BlockP** or open its App Info — you should immediately be sent back to your Home screen.
4. Wait 1 minute (or enter your PIN) and verify it unlocks cleanly.
5. Now set your real lock (for example: **1 year** with a **Timer + PIN** you store safely or give to a trusted person).

---

## Honest Limits of Easy Mode
- Easy Mode stops normal impulsive uninstalls, App Info, Force Stop, Clear Data, and turning off the guard in Settings.
- Unlike Android **Device Owner (Strict Mode)**, Easy Mode can theoretically be bypassed by booting Android into **Safe Mode** or removing the app via `adb` from a PC.
- For most people fighting urges, Easy Mode gives ~95% of the same friction with zero account sign-out and zero factory-reset risk.
