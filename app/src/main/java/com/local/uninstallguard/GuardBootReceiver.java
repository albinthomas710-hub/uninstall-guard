package com.local.uninstallguard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Keeps lock state initialized after device reboot or app update.
 * In Easy Mode, Android automatically rebinds AccessibilityService and DeviceAdminReceiver.
 */
public class GuardBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        // Calling isLocked() also cleanly expires any timer that finished while the phone was off.
        GuardPrefs.isLocked(context);
    }
}
