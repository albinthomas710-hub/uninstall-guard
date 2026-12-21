package com.local.uninstallguard;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Easy Mode protection service (v1.2.0 hardened).
 *
 * Strictly active ONLY while GuardPrefs.isLocked(this) is true.
 * Fixes from v1.1.0:
 *  - Separates Home-kick cooldown (120ms) from Toast cooldown (2000ms) so rapid retries can't beat it.
 *  - Scans event.getText(), event.getSource(), getRootInActiveWindow(), AND all interactive windows
 *    so floating uninstall / device-admin dialogs are caught across launchers and OEM skins.
 *  - Raises node scan cap from 160 to 350 so bottom buttons on Settings/App Info aren't clipped.
 *  - Dismisses dialogs with BACK + delayed HOME so popups can't linger on top of the Home screen.
 *  - Catches "uninstall" confirmation dialogs regardless of which package hosts the popup.
 *
 * Works 100% offline with zero network permissions.
 */
public class GuardAccessibilityService extends AccessibilityService {

    private static final int MAX_NODES_SCANNED = 350;
    private static final long ACTION_COOLDOWN_MS = 120L;
    private static final long TOAST_COOLDOWN_MS = 2000L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private long lastActionElapsedMs = 0L;
    private long lastToastElapsedMs = 0L;

    public static boolean isEnabled(Context ctx) {
        int enabled = 0;
        try {
            enabled = Settings.Secure.getInt(
                    ctx.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED
            );
        } catch (Settings.SettingNotFoundException ignored) {
            return false;
        }
        if (enabled != 1) {
            return false;
        }
        String services = Settings.Secure.getString(
                ctx.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        );
        if (services == null || services.isEmpty()) {
            return false;
        }
        String expected = new ComponentName(ctx, GuardAccessibilityService.class).flattenToString();
        String expectedShort = new ComponentName(ctx, GuardAccessibilityService.class).flattenToShortString();
        TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
        splitter.setString(services);
        while (splitter.hasNext()) {
            String component = splitter.next();
            if (component.equalsIgnoreCase(expected) || component.equalsIgnoreCase(expectedShort)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || !GuardPrefs.isLocked(this)) {
            return;
        }

        CharSequence pkgCs = event.getPackageName();
        String pkg = pkgCs == null ? "" : pkgCs.toString().toLowerCase(Locale.US);

        // Never interfere with our own app UI.
        if (pkg.equals(getPackageName().toLowerCase(Locale.US))) {
            return;
        }

        boolean isInstaller = pkg.contains("packageinstaller")
                || pkg.contains("installer")
                || pkg.contains("uninstall")
                || pkg.contains("permissioncontroller");
        boolean isSettings = pkg.equals("com.android.settings")
                || pkg.endsWith(".settings")
                || pkg.contains("securitycenter")
                || pkg.contains("safecenter")
                || pkg.contains("appmanager")
                || pkg.contains("devicemgmt");

        // Gather text from event, active root, and all visible windows (catches floating dialogs!).
        StringBuilder collected = new StringBuilder();
        List<CharSequence> eventTexts = event.getText();
        if (eventTexts != null) {
            for (CharSequence cs : eventTexts) {
                if (cs != null && cs.length() > 0) {
                    collected.append(cs).append(' ');
                }
            }
        }
        CharSequence contentDesc = event.getContentDescription();
        if (contentDesc != null && contentDesc.length() > 0) {
            collected.append(contentDesc).append(' ');
        }

        int[] count = new int[]{0};
        if (isInstaller || isSettings) {
            collectFromAllWindows(event, collected, count);
        } else {
            // For launchers / other packages, do a fast lightweight scan only when there's a hint of uninstall.
            String quick = collected.toString().toLowerCase(Locale.US);
            boolean looksLikeUninstallEvent = containsAny(quick,
                    "uninstall", "do you want to uninstall", "remove app", "delete app",
                    "deactivate", "app info");
            if (looksLikeUninstallEvent) {
                collectFromAllWindows(event, collected, count);
            } else {
                // Check just event source & active root cheaply for launcher popups that omit event.getText().
                try {
                    AccessibilityNodeInfo root = getRootInActiveWindow();
                    if (root != null) {
                        collectVisibleText(root, collected, count);
                    }
                } catch (Exception ignored) {}
            }
        }

        String screenText = collected.toString().toLowerCase(Locale.US);
        if (screenText.isEmpty()) {
            return;
        }

        // Universal uninstall-confirmation dialog guard (works across Package Installer, Launchers, Play Store).
        boolean hasTarget = matchesAnyProtectedApp(screenText) || matchesSelf(screenText);
        if (hasTarget && (containsAny(screenText,
                "do you want to uninstall",
                "want to uninstall",
                "uninstall this app",
                "uninstall app",
                "uninstall?",
                "remove this app",
                "delete this app")
                || (screenText.contains("uninstall") && containsAny(screenText, "cancel", "delete")))) {
            blockAndGoHome();
            return;
        }

        if (isInstaller && hasTarget) {
            if (containsAny(screenText,
                    "uninstall", "remove", "delete", "disable", "app info", "ok")) {
                blockAndGoHome();
            }
            return;
        }

        if (!isSettings) {
            return;
        }

        // Inside Settings / Security Center:
        // 1) Protect our own UninstallGuard App Info, Device Admin deactivation, and Accessibility toggle.
        if (matchesSelf(screenText)) {
            if (containsAny(screenText,
                    "uninstall", "force stop", "clear storage", "clear data", "app info",
                    "deactivate", "remove active admin", "device admin", "admin app",
                    "use uninstallguard", "use service", "stop", "turn off", "disable")) {
                blockAndGoHome();
                return;
            }
        }

        // 2) Protect selected target apps (e.g., BlockP) App Info / Uninstall / Force Stop / Clear Data.
        if (matchesAnyProtectedApp(screenText)) {
            if (containsAny(screenText,
                    "uninstall", "force stop", "clear storage", "clear data",
                    "disable", "app info")) {
                blockAndGoHome();
                return;
            }
        }

        // 3) Block changing Date & Time settings while locked (belt-and-suspenders with monotonic timer).
        if (containsAny(screenText,
                "set time automatically",
                "automatic date & time",
                "automatic date and time",
                "use network-provided time",
                "automatic time zone",
                "use network-provided time zone",
                "select time zone")) {
            blockAndGoHome();
        }
    }

    private void collectFromAllWindows(AccessibilityEvent event, StringBuilder out, int[] count) {
        try {
            AccessibilityNodeInfo source = event.getSource();
            if (source != null) {
                collectVisibleText(source, out, count);
            }
        } catch (Exception ignored) {}

        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                collectVisibleText(root, out, count);
            }
        } catch (Exception ignored) {}

        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo win : windows) {
                    if (count[0] >= MAX_NODES_SCANNED) break;
                    if (win == null) continue;
                    AccessibilityNodeInfo winRoot = win.getRoot();
                    if (winRoot != null) {
                        collectVisibleText(winRoot, out, count);
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onInterrupt() {
        // No continuous state to clean up.
    }

    private void collectVisibleText(AccessibilityNodeInfo node, StringBuilder out, int[] count) {
        if (node == null || count[0] >= MAX_NODES_SCANNED) {
            return;
        }
        count[0]++;

        CharSequence text = node.getText();
        if (text != null && text.length() > 0) {
            out.append(text).append(' ');
        }
        CharSequence desc = node.getContentDescription();
        if (desc != null && desc.length() > 0) {
            out.append(desc).append(' ');
        }

        int childCount = node.getChildCount();
        for (int i = 0; i < childCount && count[0] < MAX_NODES_SCANNED; i++) {
            collectVisibleText(node.getChild(i), out, count);
        }
    }

    private boolean matchesSelf(String screenText) {
        return screenText.contains("uninstallguard")
                || screenText.contains("uninstall guard")
                || screenText.contains("com.local.uninstallguard");
    }

    private boolean matchesAnyProtectedApp(String screenText) {
        Set<String> pkgs = GuardPrefs.getProtectedPackages(this);
        for (String p : pkgs) {
            if (p != null && p.length() >= 3 && screenText.contains(p.toLowerCase(Locale.US))) {
                return true;
            }
        }
        Set<String> labels = GuardPrefs.getProtectedLabels(this);
        for (String label : labels) {
            if (label != null && label.length() >= 2 && screenText.contains(label)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private void blockAndGoHome() {
        long now = SystemClock.elapsedRealtime();
        if (now >= lastActionElapsedMs && (now - lastActionElapsedMs) < ACTION_COOLDOWN_MS) {
            return;
        }
        lastActionElapsedMs = now;

        // Dismiss popup dialog immediately, then return to Home right after.
        try {
            performGlobalAction(GLOBAL_ACTION_BACK);
            mainHandler.postDelayed(() -> {
                try {
                    performGlobalAction(GLOBAL_ACTION_HOME);
                } catch (Exception ignored) {}
            }, 40L);
        } catch (Exception ignored) {}

        // Show toast at most once every 2 seconds so rapid attempts never lag or get throttled.
        if (now < lastToastElapsedMs || (now - lastToastElapsedMs) >= TOAST_COOLDOWN_MS) {
            lastToastElapsedMs = now;
            try {
                String mode = GuardPrefs.getLockMode(this);
                String msg;
                if (GuardPrefs.MODE_PIN.equals(mode)) {
                    msg = "Blocked by UninstallGuard (PIN lock active)";
                } else {
                    msg = "Blocked by UninstallGuard • "
                            + GuardPrefs.formatRemaining(GuardPrefs.getRemainingMs(this)) + " left";
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {}
        }
    }
}
