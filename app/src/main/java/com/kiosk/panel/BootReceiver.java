package com.kiosk.panel;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            KioskConfig config = new KioskConfig(context);
            if (config.isKioskPaused()) {
                return;
            }
            KioskConfig.applyHomeMode(context, config.getHomeMode());
            KioskAlarms.scheduleDaily(context);
            KioskAlarms.scheduleBootLaunch(context, config.getBootDelaySeconds());
        } else if (KioskIntents.ACTION_BOOT_LAUNCH.equals(action)) {
            KioskConfig config = new KioskConfig(context);
            if (config.isKioskPaused()) {
                return;
            }
            KioskAlarms.scheduleDaily(context);
            boolean off = KioskConfig.isOffWindow(config, System.currentTimeMillis());
            config.setScreenOff(off);
            KioskService.start(context);
            if (off) {
                MainActivity.launchScreenOff(context);
            } else {
                PowerManager.WakeLock wakeLock = KioskScreen.acquireWakeForScreenOn(context);
                KioskScreen.disableKeyguard(context);
                MainActivity.launchScreenOn(context);
                KioskScreen.releaseWake(wakeLock);
            }
        }
    }
}
