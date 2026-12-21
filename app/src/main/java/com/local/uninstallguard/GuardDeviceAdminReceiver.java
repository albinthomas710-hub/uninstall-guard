package com.local.uninstallguard;

import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/**
 * Prevents casual uninstallation of UninstallGuard itself.
 * In Easy Mode, Device Admin must be deactivated before Android lets you uninstall the guard app,
 * and GuardAccessibilityService blocks the deactivation screen while your lock is active.
 */
public class GuardDeviceAdminReceiver extends DeviceAdminReceiver {

    public static ComponentName getComponentName(Context ctx) {
        return new ComponentName(ctx.getApplicationContext(), GuardDeviceAdminReceiver.class);
    }

    public static boolean isAdminActive(Context ctx) {
        DevicePolicyManager dpm = (DevicePolicyManager) ctx.getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isAdminActive(getComponentName(ctx));
    }

    @Override
    public CharSequence onDisableRequested(Context context, Intent intent) {
        if (GuardPrefs.isLocked(context)) {
            return "UninstallGuard lock is currently active. Unlock it inside UninstallGuard first.";
        }
        return "Disabling Device Admin reduces uninstall protection for your selected apps.";
    }
}
