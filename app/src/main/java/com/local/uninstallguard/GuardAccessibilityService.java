package com.local.uninstallguard;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.Locale;
import java.util.Set;

/**
 * Easy Mode protection service.
 *
 * Strictly active ONLY while GuardPrefs.isLocked(this) is true.
 * When locked, watches Settings and Package Installer screens for:
 *  - Uninstall / App Info / Force Stop / Clear Data screens for any protected app (e.g., BlockP)
 *  - Uninstall / App Info / Device Admin deactivation / Accessibility toggle for UninstallGuard
 *
 * On match, immediately navigates back to the Home screen and displays a brief status toast.
 * Works 100% offline with zero network permissions.
 */
public class GuardAccessibilityService extends AccessibilityService {

    private static final int MAX_NODES_SCANNED = 160;
    private static final long BLOCK_COOLDOWN_MS = 700L;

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
        if (pkgCs == null) {
            return;
        }
        String pkg = pkgCs.toString().toLowerCase(Locale.US);

        // Never interfere with our own app UI.
        if (pkg.equals(getPackageName().toLowerCase(Locale.US))) {
            return;
        }

        boolean isInstaller = pkg.contains("packageinstaller")
                || pkg.contains("installer")
                || pkg.contains("uninstall");
        boolean isSettings = pkg.equals("com.android.settings")
                || pkg.endsWith(".settings")
                || pkg.contains("securitycenter")
                || pkg.contains("safecenter")
                || pkg.contains("appmanager")
                || pkg.contains("permissioncontroller");

        if (!isInstaller && !isSettings) {
            return;
        }

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return;
        }

        StringBuilder collected = new StringBuilder();
        int[] count = new int[]{0};
        collectVisibleText(root, collected, count);
        String screenText = collected.toString().toLowerCase(Locale.US);
        if (screenText.isEmpty()) {
            return;
        }

        if (isInstaller) {
            if (matchesAnyProtectedApp(screenText) || matchesSelf(screenText)) {
                if (containsAny(screenText,
                        "uninstall", "remove", "delete", "do you want to uninstall",
                        "disable", "app info")) {
                    blockAndGoHome();
                }
            }
            return;
        }

        // Inside Settings / Security Center:
        // 1) Protect our own UninstallGuard App Info, Device Admin deactivation, and Accessibility toggle.
        if (matchesSelf(screenText)) {
            if (containsAny(screenText,
                    "uninstall", "force stop", "clear storage", "clear data", "app info",
                    "deactivate", "remove active admin", "device admin",
                    "use uninstallguard", "use service", "stop", "turn off")) {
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
        if (GuardPrefs.shouldThrottleBlock(this, BLOCK_COOLDOWN_MS)) {
            return;
        }
        performGlobalAction(GLOBAL_ACTION_HOME);

        String mode = GuardPrefs.getLockMode(this);
        String msg;
        if (GuardPrefs.MODE_PIN.equals(mode)) {
            msg = "Blocked by UninstallGuard (PIN lock active)";
        } else {
            msg = "Blocked by UninstallGuard • "
                    + GuardPrefs.formatRemaining(GuardPrefs.getRemainingMs(this)) + " left";
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
