package com.kiosk.panel;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.os.SystemClock;

public final class KioskAlarms {

    public static final long WATCHDOG_INTERVAL_MS = 60L * 1000L;
    public static final long WATCHDOG_OFF_INTERVAL_MS = 5L * 60L * 1000L;

    private static final int RC_BOOT_LAUNCH = 100;
    private static final int RC_SCHEDULE_OFF = 101;
    private static final int RC_SCHEDULE_ON = 102;
    private static final int RC_WATCHDOG = 103;

    private KioskAlarms() {
    }

    public static void scheduleDaily(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        KioskConfig config = new KioskConfig(context);
        int offMinutes = config.getOffMinutes();
        int onMinutes = config.getOnMinutes();
        PendingIntent offIntent = dailyIntent(context, RC_SCHEDULE_OFF, KioskIntents.ACTION_SCHEDULE_OFF, ScheduleReceiver.class);
        PendingIntent onIntent = dailyIntent(context, RC_SCHEDULE_ON, KioskIntents.ACTION_SCHEDULE_ON, ScheduleReceiver.class);
        if (config.isKioskPaused() || offMinutes == onMinutes) {
            alarmManager.cancel(offIntent);
            alarmManager.cancel(onIntent);
            return;
        }
        long now = System.currentTimeMillis();
        alarmManager.setExact(AlarmManager.RTC_WAKEUP, KioskConfig.nextOccurrence(offMinutes, now), offIntent);
        alarmManager.setExact(AlarmManager.RTC_WAKEUP, KioskConfig.nextOccurrence(onMinutes, now), onIntent);
    }

    public static void scheduleBootLaunch(Context context, int delaySeconds) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        int safeDelay = Math.max(0, Math.min(KioskConfig.MAX_BOOT_DELAY, delaySeconds));
        long triggerAt = SystemClock.elapsedRealtime() + safeDelay * 1000L;
        Intent intent = new Intent(context, BootReceiver.class).setAction(KioskIntents.ACTION_BOOT_LAUNCH);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, RC_BOOT_LAUNCH, intent, PendingIntent.FLAG_UPDATE_CURRENT);
        if (new KioskConfig(context).isKioskPaused()) {
            alarmManager.cancel(pendingIntent);
            return;
        }
        alarmManager.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent);
    }

    public static void scheduleWatchdog(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        KioskConfig config = new KioskConfig(context);
        long now = System.currentTimeMillis();
        boolean screenOff = isScreenOffForWatchdog(context, config, now);
        Intent intent = new Intent(context, WatchdogReceiver.class).setAction(KioskIntents.ACTION_WATCHDOG);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, RC_WATCHDOG, intent, PendingIntent.FLAG_UPDATE_CURRENT);
        if (config.isKioskPaused()) {
            alarmManager.cancel(pendingIntent);
            return;
        }
        if (screenOff) {
            alarmManager.setExact(AlarmManager.RTC, now + WATCHDOG_OFF_INTERVAL_MS, pendingIntent);
        } else {
            alarmManager.setExact(AlarmManager.RTC_WAKEUP, now + WATCHDOG_INTERVAL_MS, pendingIntent);
        }
    }

    public static void cancelAll(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        alarmManager.cancel(dailyIntent(context, RC_SCHEDULE_OFF, KioskIntents.ACTION_SCHEDULE_OFF, ScheduleReceiver.class));
        alarmManager.cancel(dailyIntent(context, RC_SCHEDULE_ON, KioskIntents.ACTION_SCHEDULE_ON, ScheduleReceiver.class));
        Intent bootIntent = new Intent(context, BootReceiver.class).setAction(KioskIntents.ACTION_BOOT_LAUNCH);
        alarmManager.cancel(PendingIntent.getBroadcast(context, RC_BOOT_LAUNCH, bootIntent, PendingIntent.FLAG_UPDATE_CURRENT));
        Intent watchdogIntent = new Intent(context, WatchdogReceiver.class).setAction(KioskIntents.ACTION_WATCHDOG);
        alarmManager.cancel(PendingIntent.getBroadcast(context, RC_WATCHDOG, watchdogIntent, PendingIntent.FLAG_UPDATE_CURRENT));
    }

    @SuppressWarnings("deprecation")
    private static boolean isScreenOffForWatchdog(Context context, KioskConfig config, long now) {
        if (config.isScreenOff() || KioskConfig.isOffWindow(config, now)) {
            return true;
        }
        PowerManager powerManager = (PowerManager) context.getApplicationContext().getSystemService(Context.POWER_SERVICE);
        return powerManager != null && !powerManager.isScreenOn();
    }

    private static PendingIntent dailyIntent(Context context, int requestCode, String action, Class<?> receiver) {
        Intent intent = new Intent(context, receiver).setAction(action);
        return PendingIntent.getBroadcast(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
