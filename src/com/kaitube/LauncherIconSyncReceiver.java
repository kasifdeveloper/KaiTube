package com.kaitube;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Automatically restores the theme-matched launcher icon after an APK update
 * (ACTION_MY_PACKAGE_REPLACED) or device reboot, without interrupting an active launch.
 */
public class LauncherIconSyncReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            ThemeManager.syncLauncherIcon(context.getApplicationContext());
        }
    }
}
