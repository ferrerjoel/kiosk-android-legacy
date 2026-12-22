package com.kiosk.panel;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ScheduleReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (new KioskConfig(context).isKioskPaused()) {
            return;
        }
        if (KioskIntents.ACTION_SCHEDULE_OFF.equals(action)) {
            KioskAlarms.scheduleDaily(context);
            KioskService.start(context);
            KioskScreen.requestOff(context);
        } else if (KioskIntents.ACTION_SCHEDULE_ON.equals(action)) {
            KioskAlarms.scheduleDaily(context);
            KioskService.start(context);
            KioskScreen.requestOn(context);
        }
    }
}
