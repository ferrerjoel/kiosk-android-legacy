package com.kiosk.panel;

import android.os.SystemClock;

public final class KioskRuntime {

    private static volatile boolean mainActivityCreated;
    private static volatile boolean mainActivityResumed;
    private static volatile boolean settingsResumed;
    private static volatile boolean pageError;
    private static volatile long settingsExternalUntilUptime;

    private KioskRuntime() {
    }

    public static boolean isMainActivityCreated() {
        return mainActivityCreated;
    }

    public static void setMainActivityCreated(boolean created) {
        mainActivityCreated = created;
    }

    public static boolean isMainActivityResumed() {
        return mainActivityResumed;
    }

    public static void setMainActivityResumed(boolean resumed) {
        mainActivityResumed = resumed;
    }

    public static boolean isSettingsResumed() {
        return settingsResumed;
    }

    public static void setSettingsResumed(boolean resumed) {
        settingsResumed = resumed;
    }

    public static boolean isPageError() {
        return pageError;
    }

    public static void setPageError(boolean error) {
        pageError = error;
    }

    public static void beginSettingsExternalFlow(long durationMs) {
        settingsExternalUntilUptime = SystemClock.uptimeMillis() + durationMs;
    }

    public static void endSettingsExternalFlow() {
        settingsExternalUntilUptime = 0L;
    }

    public static boolean isKioskVisible() {
        return mainActivityResumed
                || settingsResumed
                || (settingsExternalUntilUptime != 0L && SystemClock.uptimeMillis() < settingsExternalUntilUptime);
    }
}
