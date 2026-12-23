package com.local.uninstallguard;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure Java, zero-Android-dependency decision engine for UninstallGuard v1.3.0.
 *
 * Guarantees strict isolation:
 *  - Only evaluates events from com.android.settings, com.android.packageinstaller,
 *    or com.google.android.packageinstaller.
 *  - Matches protected apps ONLY by exact normalized header title (App Info) or
 *    standalone word-bounded name (Uninstall dialog) — never loose substring matching
 *    and never reading background windows or notification shades.
 */
public final class GuardDecisionEngine {

    public enum Decision {
        ALLOW,
        BLOCK_UNINSTALL_DIALOG,
        BLOCK_APP_INFO,
        BLOCK_SELF_DEVICE_ADMIN,
        BLOCK_SELF_ACCESSIBILITY,
        BLOCK_DATE_TIME
    }

    public static final String PKG_SETTINGS = "com.android.settings";
    public static final String PKG_INSTALLER_AOSP = "com.android.packageinstaller";
    public static final String PKG_INSTALLER_GOOGLE = "com.google.android.packageinstaller";

    private static final Set<String> ALLOWED_PACKAGES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    PKG_SETTINGS,
                    PKG_INSTALLER_AOSP,
                    PKG_INSTALLER_GOOGLE
            ))
    );

    private static final String[] SELF_TARGETS = new String[]{
            "uninstallguard",
            "uninstall guard",
            "com.local.uninstallguard"
    };

    private GuardDecisionEngine() {}

    public static boolean isAllowedPackage(String pkg) {
        if (pkg == null) {
            return false;
        }
        return ALLOWED_PACKAGES.contains(normalize(pkg));
    }

    public static boolean isInstallerPackage(String pkg) {
        String n = normalize(pkg);
        return PKG_INSTALLER_AOSP.equals(n) || PKG_INSTALLER_GOOGLE.equals(n);
    }

    public static Decision evaluatePackageInstaller(
            String pkg,
            String alertTitle,
            String message,
            String fallbackDialogText,
            Collection<String> protectedLabels,
            Collection<String> protectedPackages
    ) {
        if (!isInstallerPackage(pkg)) {
            return Decision.ALLOW;
        }

        String title = normalize(alertTitle);
        String msg = normalize(message);
        String fallback = normalize(fallbackDialogText);

        boolean hasStructured = !title.isEmpty() || !msg.isEmpty();
        if (hasStructured) {
            String promptContext = msg.isEmpty() ? title : (title + " " + msg);
            if (!containsUninstallPrompt(promptContext)) {
                return Decision.ALLOW;
            }
            if (!title.isEmpty()) {
                if (matchesAnyTargetExact(title, protectedLabels, protectedPackages)) {
                    return Decision.BLOCK_UNINSTALL_DIALOG;
                }
                if (title.contains("uninstall")
                        && matchesAnyTargetStandalone(title, protectedLabels, protectedPackages)) {
                    return Decision.BLOCK_UNINSTALL_DIALOG;
                }
                if (matchesAnyTargetStandalone(msg, protectedLabels, protectedPackages)) {
                    return Decision.BLOCK_UNINSTALL_DIALOG;
                }
                return Decision.ALLOW;
            }
            // Title empty, structured message present.
            if (matchesAnyTargetStandalone(msg, protectedLabels, protectedPackages)) {
                return Decision.BLOCK_UNINSTALL_DIALOG;
            }
            return Decision.ALLOW;
        }

        // Only used when an OEM installer omits android:id/alertTitle and android:id/message.
        if (!fallback.isEmpty()
                && containsUninstallPrompt(fallback)
                && matchesAnyTargetStandalone(fallback, protectedLabels, protectedPackages)) {
            return Decision.BLOCK_UNINSTALL_DIALOG;
        }
        return Decision.ALLOW;
    }

    public static Decision evaluateSettings(
            String pkg,
            String className,
            String entityHeaderTitle,
            String headerFallbackTitle,
            String screenText,
            Collection<String> protectedLabels,
            Collection<String> protectedPackages
    ) {
        if (!PKG_SETTINGS.equals(normalize(pkg))) {
            return Decision.ALLOW;
        }

        String cls = normalize(className);
        String header = normalize(entityHeaderTitle);
        String fallbackHeader = normalize(headerFallbackTitle);
        String text = normalize(screenText);

        // 1. Protect UninstallGuard's own Device Admin deactivation screen.
        if (isSelfDeviceAdminDeactivation(cls, text)) {
            return Decision.BLOCK_SELF_DEVICE_ADMIN;
        }

        // 2. Protect UninstallGuard's own Accessibility detail toggle screen (never the main list).
        if (isSelfAccessibilityDetailScreen(text)) {
            return Decision.BLOCK_SELF_ACCESSIBILITY;
        }

        // 3. Protect Date & Time sub-page (belt-and-suspenders alongside monotonic clock).
        if (isDateAndTimeScreen(text)) {
            return Decision.BLOCK_DATE_TIME;
        }

        // 4. Protect App Info & Storage sub-page ONLY when the exact header title matches a ticked app (or self).
        boolean hasAppInfoControls = containsAny(text,
                "uninstall", "force stop", "clear storage", "clear data", "disable", "archive");
        if (hasAppInfoControls) {
            if (!header.isEmpty()) {
                if (matchesAnyTargetExact(header, protectedLabels, protectedPackages)) {
                    return Decision.BLOCK_APP_INFO;
                }
                return Decision.ALLOW;
            }
            // Fallback for Android 14/15/16 Jetpack Compose SpaActivity App Info (no entity_header_title view ID).
            boolean isAppInfoScreen = cls.contains("installedappdetails")
                    || cls.contains("appinfodashboard")
                    || cls.contains("spaactivity")
                    || text.contains("app info");
            if (isAppInfoScreen && !fallbackHeader.isEmpty()
                    && matchesAnyTargetExact(fallbackHeader, protectedLabels, protectedPackages)) {
                return Decision.BLOCK_APP_INFO;
            }
        }

        return Decision.ALLOW;
    }

    private static boolean isSelfDeviceAdminDeactivation(String cls, String text) {
        if (!matchesSelfStandalone(text)) {
            return false;
        }
        if (cls.contains("deviceadminadd")) {
            return containsAny(text, "deactivate", "remove active admin", "uninstall");
        }
        return containsAny(text,
                "deactivate this device admin",
                "remove active admin",
                "deactivate device admin");
    }

    private static boolean isSelfAccessibilityDetailScreen(String text) {
        if (!matchesSelfStandalone(text)) {
            return false;
        }
        // Explicitly allow the main Accessibility overview/list screen.
        if (containsAny(text,
                "downloaded apps", "downloaded services", "installed apps",
                "interaction controls", "screen readers")) {
            return false;
        }
        return containsAny(text,
                "use uninstallguard",
                "use uninstall guard",
                "uninstallguard protection shortcut",
                "uninstallguard shortcut",
                "turn off uninstallguard",
                "disable uninstallguard",
                "use service",
                "stop uninstallguard");
    }

    private static boolean isDateAndTimeScreen(String text) {
        boolean hasAutoTimeSetting = containsAny(text,
                "set time automatically",
                "automatic date & time",
                "automatic date and time",
                "use network-provided time");
        boolean hasDateOrZone = containsAny(text, "time zone", "set date", "24-hour", "use locale default");
        return hasAutoTimeSetting && hasDateOrZone;
    }

    static boolean containsUninstallPrompt(String normalizedText) {
        return containsAny(normalizedText,
                "do you want to uninstall",
                "want to uninstall",
                "uninstall this app",
                "uninstall app",
                "uninstall",
                "remove this app",
                "delete this app");
    }

    static boolean matchesAnyTargetExact(
            String normalizedCandidate,
            Collection<String> protectedLabels,
            Collection<String> protectedPackages
    ) {
        if (normalizedCandidate.isEmpty()) {
            return false;
        }
        for (String self : SELF_TARGETS) {
            if (normalizedCandidate.equals(self)) {
                return true;
            }
        }
        if (protectedLabels != null) {
            for (String label : protectedLabels) {
                String n = normalize(label);
                if (n.length() >= 2 && normalizedCandidate.equals(n)) {
                    return true;
                }
            }
        }
        if (protectedPackages != null) {
            for (String pkg : protectedPackages) {
                String n = normalize(pkg);
                if (n.length() >= 3 && normalizedCandidate.equals(n)) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean matchesAnyTargetStandalone(
            String normalizedText,
            Collection<String> protectedLabels,
            Collection<String> protectedPackages
    ) {
        if (normalizedText.isEmpty()) {
            return false;
        }
        if (matchesSelfStandalone(normalizedText)) {
            return true;
        }
        if (protectedLabels != null) {
            for (String label : protectedLabels) {
                if (containsStandalone(normalizedText, label)) {
                    return true;
                }
            }
        }
        if (protectedPackages != null) {
            for (String pkg : protectedPackages) {
                if (containsStandalone(normalizedText, pkg)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean matchesSelfStandalone(String normalizedText) {
        for (String self : SELF_TARGETS) {
            if (containsStandalone(normalizedText, self)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether target appears as a standalone token bounded by non-alphanumeric chars.
     * Example: "BlockP" matches "Uninstall BlockP?" and "BlockP", NOT "BlockPlayer".
     */
    static boolean containsStandalone(String normalizedText, String rawTarget) {
        String target = normalize(rawTarget);
        if (target.length() < 2) {
            return false;
        }
        String pattern = "(^|[^a-z0-9])" + Pattern.quote(target) + "([^a-z0-9]|$)";
        return Pattern.compile(pattern).matcher(normalizedText).find();
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    static String normalize(String input) {
        if (input == null) {
            return "";
        }
        return input.trim().toLowerCase(Locale.US).replaceAll("\\s+", " ");
    }
}
