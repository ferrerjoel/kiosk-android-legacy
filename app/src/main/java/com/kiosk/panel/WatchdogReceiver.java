package com.kiosk.panel;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class WatchdogReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !KioskIntents.ACTION_WATCHDOG.equals(intent.getAction())) {
            return;
        }
        KioskConfig config = new KioskConfig(context);
        if (config.isKioskPaused()) {
            return;
        }
        KioskAlarms.scheduleWatchdog(context);
        if (config.isScreenOff() || KioskConfig.isOffWindow(config, System.currentTimeMillis())) {
            return;
        }
        KioskService.start(context);
        if (!KioskRuntime.isKioskVisible()) {
            MainActivity.launch(context);
        }
    }
}
