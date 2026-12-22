package com.kiosk.panel;

import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

public final class KioskScreen {

    @SuppressWarnings("deprecation")
    private static KeyguardManager.KeyguardLock keyguardLock;

    private KioskScreen() {
    }

    public static ComponentName deviceAdminComponent(Context context) {
        return new ComponentName(context.getApplicationContext(), KioskDeviceAdminReceiver.class);
    }

    public static boolean isDeviceAdminActive(Context context) {
        DevicePolicyManager manager = (DevicePolicyManager) context.getApplicationContext()
                .getSystemService(Context.DEVICE_POLICY_SERVICE);
        return manager != null && manager.isAdminActive(deviceAdminComponent(context));
    }

    public static boolean lockNowIfAdmin(Context context) {
        Context app = context.getApplicationContext();
        DevicePolicyManager manager = (DevicePolicyManager) app.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (manager == null) {
            return false;
        }
        try {
            if (manager.isAdminActive(deviceAdminComponent(app))) {
                manager.lockNow();
                return true;
            }
        } catch (SecurityException e) {
        }
        return false;
    }

    public static void requestOff(Context context) {
        final Context app = context.getApplicationContext();
        new KioskConfig(app).setScreenOff(true);
        KioskAlarms.scheduleWatchdog(app);
        runOnMain(new Runnable() {
            @Override
            public void run() {
                KioskIntents.send(app, KioskIntents.ACTION_SCREEN_OFF);
                MainActivity.launchScreenOff(app);
            }
        });
    }

    public static void requestOn(Context context) {
        final Context app = context.getApplicationContext();
        new KioskConfig(app).setScreenOff(false);
        KioskAlarms.scheduleWatchdog(app);
        runOnMain(new Runnable() {
            @Override
            public void run() {
                PowerManager.WakeLock wakeLock = acquireWakeForScreenOn(app);
                disableKeyguard(app);
                KioskIntents.send(app, KioskIntents.ACTION_SCREEN_ON);
                MainActivity.launchScreenOn(app);
                releaseWake(wakeLock);
            }
        });
    }

    @SuppressWarnings("deprecation")
    public static PowerManager.WakeLock acquireWakeForScreenOn(Context context) {
        PowerManager powerManager = (PowerManager) context.getApplicationContext()
                .getSystemService(Context.POWER_SERVICE);
        if (powerManager == null) {
            return null;
        }
        PowerManager.WakeLock wakeLock = powerManager.newWakeLock(
                PowerManager.FULL_WAKE_LOCK
                        | PowerManager.ACQUIRE_CAUSES_WAKEUP
                        | PowerManager.ON_AFTER_RELEASE,
                "kiosk:wake");
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire(10000L);
        return wakeLock;
    }

    public static void releaseWake(PowerManager.WakeLock wakeLock) {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
    }

    @SuppressWarnings("deprecation")
    public static void disableKeyguard(Context context) {
        if (keyguardLock == null) {
            KeyguardManager keyguardManager = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
            if (keyguardManager == null) {
                return;
            }
            keyguardLock = keyguardManager.newKeyguardLock("kiosk");
        }
        keyguardLock.disableKeyguard();
    }

    private static void runOnMain(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            new Handler(Looper.getMainLooper()).post(runnable);
        }
    }
}
