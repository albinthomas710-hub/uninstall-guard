package com.local.uninstallguard;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.List;
import java.util.Set;

/**
 * Easy Mode protection service (v1.3.0 strictly isolated).
 *
 * Architectural guarantees:
 *  1) android:packageNames in accessibility_service_config.xml restricts event delivery
 *     at the OS level to Settings and Package Installer ONLY.
 *  2) Defense-in-depth check in Java also rejects any other package immediately.
 *  3) NEVER calls getWindows() — cannot read notifications, status bar, or background apps.
 *  4) Delegates every decision to pure, unit-tested GuardDecisionEngine using exact header
 *     title equality (App Info) or standalone word-boundary matching (Uninstall dialog).
 *  5) Fires a single clean GLOBAL_ACTION_HOME only when a ticked app (or UninstallGuard itself)
 *     matches while locked.
 *
 * Works 100% offline with zero network permissions.
 */
public class GuardAccessibilityService extends AccessibilityService {

    private static final int MAX_DIALOG_NODES = 60;
    private static final int MAX_SETTINGS_NODES = 220;
    private static final long ACTION_COOLDOWN_MS = 250L;
    private static final long TOAST_COOLDOWN_MS = 2500L;

    private long lastActionElapsedMs = 0L;
    private long lastToastElapsedMs = 0L;
    private String lastSettingsActivityClass = "";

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
        String pkg = pkgCs == null ? "" : pkgCs.toString();

        // Defense-in-depth: even though OS blocks other packages via android:packageNames, verify here too.
        if (!GuardDecisionEngine.isAllowedPackage(pkg)) {
            return;
        }

        AccessibilityNodeInfo root;
        try {
            root = getRootInActiveWindow();
        } catch (Exception e) {
            return;
        }
        if (root == null) {
            return;
        }

        // Verify the active window itself also belongs strictly to an allowed system package.
        CharSequence rootPkgCs = root.getPackageName();
        String rootPkg = rootPkgCs == null ? "" : rootPkgCs.toString();
        if (!GuardDecisionEngine.isAllowedPackage(rootPkg)) {
            return;
        }

        Set<String> protectedLabels = GuardPrefs.getProtectedLabels(this);
        Set<String> protectedPkgs = GuardPrefs.getProtectedPackages(this);

        GuardDecisionEngine.Decision decision;
        String detail = "";
        if (GuardDecisionEngine.isInstallerPackage(rootPkg)) {
            String alertTitle = firstTextByViewId(root, "android:id/alertTitle");
            String message = firstTextByViewId(root, "android:id/message");
            String fallback = "";
            if (alertTitle.isEmpty() && message.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                collectText(root, sb, new int[]{0}, MAX_DIALOG_NODES);
                fallback = sb.toString();
            }
            detail = !alertTitle.isEmpty() ? alertTitle : message;
            decision = GuardDecisionEngine.evaluatePackageInstaller(
                    rootPkg, alertTitle, message, fallback, protectedLabels, protectedPkgs
            );
        } else {
            String rawClass = event.getClassName() == null ? "" : event.getClassName().toString();
            if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    && rawClass.startsWith("com.android.settings.")) {
                lastSettingsActivityClass = rawClass;
            }
            String effectiveClass = rawClass.startsWith("com.android.settings.")
                    ? rawClass : lastSettingsActivityClass;

            String entityHeaderTitle = firstTextByViewId(root, "com.android.settings:id/entity_header_title");
            if (entityHeaderTitle.isEmpty()) {
                entityHeaderTitle = firstTextByViewId(root, "com.android.settingslib.widget:id/entity_header_title");
            }
            String headerFallback = "";
            if (entityHeaderTitle.isEmpty()) {
                headerFallback = firstHeaderTitleFallback(root);
            }
            StringBuilder sb = new StringBuilder();
            collectText(root, sb, new int[]{0}, MAX_SETTINGS_NODES);
            detail = !entityHeaderTitle.isEmpty() ? entityHeaderTitle : headerFallback;
            decision = GuardDecisionEngine.evaluateSettings(
                    rootPkg, effectiveClass, entityHeaderTitle, headerFallback, sb.toString(),
                    protectedLabels, protectedPkgs
            );
        }

        if (decision != GuardDecisionEngine.Decision.ALLOW) {
            blockAndGoHome(rootPkg, decision.name(), detail);
        }
    }

    @Override
    public void onInterrupt() {
        // Nothing to clean up.
    }

    private static String firstTextByViewId(AccessibilityNodeInfo root, String viewId) {
        try {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(viewId);
            if (nodes != null) {
                for (AccessibilityNodeInfo node : nodes) {
                    if (node != null && node.getText() != null) {
                        String s = node.getText().toString().trim();
                        if (!s.isEmpty()) {
                            return s;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    private static String firstHeaderTitleFallback(AccessibilityNodeInfo root) {
        try {
            List<AccessibilityNodeInfo> headers =
                    root.findAccessibilityNodeInfosByViewId("com.android.settings:id/entity_header");
            if (headers != null) {
                for (AccessibilityNodeInfo header : headers) {
                    String found = firstNonEmptyChildText(header, new int[]{0}, 10);
                    if (!found.isEmpty()) {
                        return found;
                    }
                }
            }
        } catch (Exception ignored) {}

        // Android 14/15/16 Jetpack Compose SpaActivity App Info has no view IDs:
        // the app's exact name is the first non-empty TextView inside the main ScrollView.
        return firstTextInFirstScrollView(root, new int[]{0}, 40);
    }

    private static String firstTextInFirstScrollView(AccessibilityNodeInfo node, int[] count, int limit) {
        if (node == null || count[0] >= limit) {
            return "";
        }
        count[0]++;
        CharSequence cls = node.getClassName();
        if (cls != null && "android.widget.ScrollView".contentEquals(cls)) {
            return firstNonEmptyChildText(node, new int[]{0}, 8);
        }
        int childCount = node.getChildCount();
        for (int i = 0; i < childCount && count[0] < limit; i++) {
            String found = firstTextInFirstScrollView(node.getChild(i), count, limit);
            if (!found.isEmpty()) {
                return found;
            }
        }
        return "";
    }

    private static String firstNonEmptyChildText(AccessibilityNodeInfo node, int[] count, int limit) {
        if (node == null || count[0] >= limit) {
            return "";
        }
        count[0]++;
        CharSequence t = node.getText();
        if (t != null) {
            String s = t.toString().trim();
            if (!s.isEmpty()) {
                return s;
            }
        }
        int childCount = node.getChildCount();
        for (int i = 0; i < childCount && count[0] < limit; i++) {
            String found = firstNonEmptyChildText(node.getChild(i), count, limit);
            if (!found.isEmpty()) {
                return found;
            }
        }
        return "";
    }

    private static void collectText(AccessibilityNodeInfo node, StringBuilder out, int[] count, int limit) {
        if (node == null || count[0] >= limit) {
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
        for (int i = 0; i < childCount && count[0] < limit; i++) {
            collectText(node.getChild(i), out, count, limit);
        }
    }

    private void blockAndGoHome(String pkg, String reason, String detail) {
        long now = SystemClock.elapsedRealtime();
        if (now >= lastActionElapsedMs && (now - lastActionElapsedMs) < ACTION_COOLDOWN_MS) {
            return;
        }
        lastActionElapsedMs = now;
        lastSettingsActivityClass = "";

        try {
            GuardPrefs.appendBlockLog(this, pkg, reason, detail);
        } catch (Exception ignored) {}

        try {
            performGlobalAction(GLOBAL_ACTION_HOME);
        } catch (Exception ignored) {}

        if (now < lastToastElapsedMs || (now - lastToastElapsedMs) >= TOAST_COOLDOWN_MS) {
            lastToastElapsedMs = now;
            try {
                String mode = GuardPrefs.getLockMode(this);
                String msg;
                if (GuardPrefs.MODE_PIN.equals(mode)) {
                    msg = "Protected by UninstallGuard (PIN lock active)";
                } else {
                    msg = "Protected by UninstallGuard • "
                            + GuardPrefs.formatRemaining(GuardPrefs.getRemainingMs(this)) + " left";
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {}
        }
    }
}
