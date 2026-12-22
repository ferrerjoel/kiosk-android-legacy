package com.kiosk.panel;

import android.content.Context;
import android.content.Intent;

public final class KioskIntents {

    public static final String ACTION_SCREEN_OFF = "com.kiosk.panel.action.SCREEN_OFF";
    public static final String ACTION_SCREEN_ON = "com.kiosk.panel.action.SCREEN_ON";
    public static final String ACTION_RELOAD = "com.kiosk.panel.action.RELOAD";
    public static final String ACTION_LOAD_URL = "com.kiosk.panel.action.LOAD_URL";
    public static final String ACTION_CONFIG_CHANGED = "com.kiosk.panel.action.CONFIG_CHANGED";
    public static final String ACTION_RETRY = "com.kiosk.panel.action.RETRY";

    public static final String ACTION_BOOT_LAUNCH = "com.kiosk.panel.action.BOOT_LAUNCH";
    public static final String ACTION_SCHEDULE_OFF = "com.kiosk.panel.action.SCHEDULE_OFF";
    public static final String ACTION_SCHEDULE_ON = "com.kiosk.panel.action.SCHEDULE_ON";
    public static final String ACTION_WATCHDOG = "com.kiosk.panel.action.WATCHDOG";

    public static final String EXTRA_URL = "com.kiosk.panel.extra.URL";
    public static final String EXTRA_SCREEN_OFF = "com.kiosk.panel.extra.SCREEN_OFF";
    public static final String EXTRA_SCREEN_ON = "com.kiosk.panel.extra.SCREEN_ON";
    public static final String EXTRA_RELOAD = "com.kiosk.panel.extra.RELOAD";

    private KioskIntents() {
    }

    public static void send(Context context, String action) {
        Intent intent = new Intent(action).setPackage(context.getPackageName());
        context.sendBroadcast(intent);
    }

    public static void sendLoadUrl(Context context, String url) {
        Intent intent = new Intent(ACTION_LOAD_URL)
                .setPackage(context.getPackageName())
                .putExtra(EXTRA_URL, url);
        context.sendBroadcast(intent);
    }
}
