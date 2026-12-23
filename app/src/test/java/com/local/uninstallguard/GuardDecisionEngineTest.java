package com.local.uninstallguard;

import org.junit.Test;

import java.util.Collections;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Exhaustive unit tests proving strict isolation (zero false positives)
 * and reliable protection of ONLY ticked apps (+ UninstallGuard itself).
 */
public class GuardDecisionEngineTest {

    private static final Set<String> LABELS = Collections.singleton("blockp");
    private static final Set<String> PKGS = Collections.singleton("com.blockp.app");

    // ---- 1. Package-level isolation ----

    @Test
    public void rejectsUserAppsAndSystemUi() {
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.example.chat"));
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.facebook.katana"));
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.whatsapp"));
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.instagram.android"));
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.android.chrome"));
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.google.android.youtube"));
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.android.systemui"));
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.android.vending"));
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.motorola.launcher3"));
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.hmd.launcher"));
        assertFalse(GuardDecisionEngine.isAllowedPackage("com.blockp.app"));
        assertFalse(GuardDecisionEngine.isAllowedPackage(null));
    }

    @Test
    public void allowsOnlySettingsAndPackageInstallers() {
        assertTrue(GuardDecisionEngine.isAllowedPackage("com.android.settings"));
        assertTrue(GuardDecisionEngine.isAllowedPackage("com.android.packageinstaller"));
        assertTrue(GuardDecisionEngine.isAllowedPackage("com.google.android.packageinstaller"));
    }

    // ---- 2. PackageInstaller: MUST ALLOW non-ticked apps ----

    @Test
    public void allowsUninstallingOtherAppEvenWithSimilarName() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.google.android.packageinstaller",
                        "WhatsApp",
                        "Do you want to uninstall this app?",
                        "",
                        LABELS,
                        PKGS
                )
        );
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.android.packageinstaller",
                        "BlockPlayer",
                        "Do you want to uninstall this app?",
                        "",
                        LABELS,
                        PKGS
                )
        );
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.google.android.packageinstaller",
                        "Uninstall BlockPuzzle?",
                        "Cancel OK",
                        "",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void allowsInstallingAppDialog() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.google.android.packageinstaller",
                        "BlockP",
                        "Do you want to install this app?",
                        "",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void allowsFallbackUninstallOfUnrelatedApp() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.android.packageinstaller",
                        "",
                        "",
                        "Notes App Do you want to uninstall this app? Cancel Uninstall",
                        LABELS,
                        PKGS
                )
        );
    }

    // ---- 3. PackageInstaller: MUST BLOCK ticked apps & UninstallGuard ----

    @Test
    public void blocksUninstallDialogForTickedApp() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_UNINSTALL_DIALOG,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.google.android.packageinstaller",
                        "BlockP",
                        "Do you want to uninstall this app?",
                        "",
                        LABELS,
                        PKGS
                )
        );
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_UNINSTALL_DIALOG,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.android.packageinstaller",
                        "Uninstall BlockP?",
                        "Cancel Uninstall",
                        "",
                        LABELS,
                        PKGS
                )
        );
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_UNINSTALL_DIALOG,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.android.packageinstaller",
                        "Uninstall",
                        "Do you want to uninstall \"BlockP\"?",
                        "",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void blocksUninstallDialogForSelf() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_UNINSTALL_DIALOG,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.google.android.packageinstaller",
                        "UninstallGuard",
                        "Do you want to uninstall this app?",
                        "",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void blocksFallbackUninstallForTickedApp() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_UNINSTALL_DIALOG,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.android.packageinstaller",
                        "",
                        "",
                        "Do you want to uninstall BlockP? Cancel OK",
                        LABELS,
                        PKGS
                )
        );
    }

    // ---- 4. Settings: MUST ALLOW normal Settings & other apps ----

    @Test
    public void allowsAllAppsListEvenWhenBlockPIsListed() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "",
                        "",
                        "All apps Search BlockP 42 MB Notes 180 MB UninstallGuard 1 MB WhatsApp 210 MB",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void allowsAppInfoForOtherApps() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.applications.InstalledAppDetailsTop",
                        "Notes",
                        "",
                        "App info Notes Open Uninstall Force stop Storage & cache Clear storage",
                        LABELS,
                        PKGS
                )
        );
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.applications.InstalledAppDetailsTop",
                        "BlockPlayer",
                        "",
                        "App info BlockPlayer Open Uninstall Force stop Storage & cache",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void allowsMainAccessibilityListScreen() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "",
                        "",
                        "Accessibility Downloaded apps UninstallGuard Protection On BlockP On Screen readers TalkBack Off",
                        LABELS,
                        PKGS
                )
        );
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "",
                        "",
                        "Accessibility Installed apps UninstallGuard Protection On TalkBack Off",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void allowsOtherAppAccessibilityToggle() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "",
                        "",
                        "TalkBack Use TalkBack TalkBack shortcut On",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void allowsDeviceAdminListAndOtherAdmins() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "",
                        "",
                        "Device admin apps Find My Device UninstallGuard",
                        LABELS,
                        PKGS
                )
        );
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.DeviceAdminAdd",
                        "",
                        "",
                        "Find My Device Deactivate this device admin app Cancel",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void allowsMainSettingsAndDisplayAndBattery() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.Settings",
                        "",
                        "",
                        "Network & internet Connected devices Apps Notifications Battery Display Sound System",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void allowsBlockPNotificationsSubpageWithoutAppInfoControls() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "BlockP",
                        "",
                        "Notifications All BlockP notifications Show notification dot",
                        LABELS,
                        PKGS
                )
        );
    }

    // ---- 5. Settings: MUST BLOCK ticked apps & self protections ----

    @Test
    public void blocksBlockPAppInfoAndStorage() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_APP_INFO,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.applications.InstalledAppDetailsTop",
                        "BlockP",
                        "",
                        "App info BlockP Open Uninstall Force stop Storage & cache",
                        LABELS,
                        PKGS
                )
        );
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_APP_INFO,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "BlockP",
                        "",
                        "Storage & cache BlockP Clear storage Clear cache",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void blocksSelfAppInfo() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_APP_INFO,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.applications.InstalledAppDetailsTop",
                        "UninstallGuard",
                        "",
                        "App info UninstallGuard Open Uninstall Force stop Storage & cache",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void blocksAppInfoFallbackWhenHeaderIdDiffers() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_APP_INFO,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.applications.InstalledAppDetailsTop",
                        "",
                        "BlockP",
                        "Uninstall Force stop Storage & cache",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void blocksSelfDeviceAdminDeactivation() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_SELF_DEVICE_ADMIN,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.DeviceAdminAdd",
                        "",
                        "",
                        "UninstallGuard Deactivate this device admin app Cancel",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void blocksSelfAccessibilityDetailPage() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_SELF_ACCESSIBILITY,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "",
                        "",
                        "UninstallGuard Protection Use UninstallGuard Protection On UninstallGuard Protection shortcut",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void blocksDateAndTimeSettingsPage() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_DATE_TIME,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "",
                        "",
                        "Date & time Set time automatically Set time zone automatically Use 24-hour format",
                        LABELS,
                        PKGS
                )
        );
    }

    // ---- 6. Extra regression tests (unprotected app, Disable phrasing, normalization) ----

    @Test
    public void allowsUnprotectedAppInfoAndUninstall() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.google.android.packageinstaller",
                        "SampleNotes",
                        "Do you want to uninstall this app?",
                        "",
                        LABELS,
                        PKGS
                )
        );
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.applications.InstalledAppDetailsTop",
                        "SampleNotes",
                        "",
                        "App info SampleNotes Open Uninstall Force stop Storage & cache",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void blocksDisableUninstallGuardAccessibilityDetail() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_SELF_ACCESSIBILITY,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "",
                        "",
                        "UninstallGuard Protection Disable UninstallGuard On",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void blocksUninstallTitleWithAppNameOnlyInMessage() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_UNINSTALL_DIALOG,
                GuardDecisionEngine.evaluatePackageInstaller(
                        "com.google.android.packageinstaller",
                        "Uninstall this app?",
                        "BlockP",
                        "",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void handlesWhitespaceAndMixedCaseInHeaderAndTitle() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_APP_INFO,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.SubSettings",
                        "  BLOCKP  ",
                        "",
                        "App info   FORCE STOP   UNINSTALL",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void blocksDeviceAdminAddWithDeactivateButton() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_SELF_DEVICE_ADMIN,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.DeviceAdminAdd",
                        "",
                        "",
                        "UninstallGuard  Deactivate  Cancel",
                        LABELS,
                        PKGS
                )
        );
    }

    // ---- 7. Real-device regression: Android 15/16 Jetpack Compose SpaActivity App Info ----

    @Test
    public void blocksComposeSpaActivityAppInfoForBlockP() {
        assertEquals(
                GuardDecisionEngine.Decision.BLOCK_APP_INFO,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.spa.SpaActivity",
                        "",
                        "BlockP",
                        "App info BlockP Archive Uninstall Force stop Open",
                        LABELS,
                        PKGS
                )
        );
    }

    @Test
    public void allowsComposeSpaActivityAppInfoForOtherApps() {
        assertEquals(
                GuardDecisionEngine.Decision.ALLOW,
                GuardDecisionEngine.evaluateSettings(
                        "com.android.settings",
                        "com.android.settings.spa.SpaActivity",
                        "",
                        "SampleNotes",
                        "App info SampleNotes Archive Uninstall Force stop Open",
                        LABELS,
                        PKGS
                )
        );
    }
}
