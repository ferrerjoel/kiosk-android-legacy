package com.kiosk.panel;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.Uri;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Calendar;
import java.util.Locale;

public final class KioskConfig {

    private static final String PREFS_NAME = "kiosk_prefs";
    private static final String KEY_URL = "url";
    private static final String KEY_REFRESH_SECONDS = "refresh_seconds";
    private static final String KEY_DAILY_REFRESH = "daily_refresh";
    private static final String KEY_BRIGHTNESS = "brightness";
    private static final String KEY_OFF_TIME = "off_time";
    private static final String KEY_ON_TIME = "on_time";
    private static final String KEY_ORIENTATION = "orientation";
    private static final String KEY_BOOT_DELAY = "boot_delay_seconds";
    private static final String KEY_HOME_MODE = "home_mode";
    private static final String KEY_SERVER_ENABLED = "server_enabled";
    private static final String KEY_SERVER_PORT = "server_port";
    private static final String KEY_SERVER_TOKEN = "server_token";
    private static final String KEY_PIN_SALT = "pin_salt";
    private static final String KEY_PIN_HASH = "pin_hash";
    private static final String KEY_SCREEN_OFF = "state_screen_off";
    private static final String KEY_KIOSK_PAUSED = "state_kiosk_paused";

    public static final String DEFAULT_OFF_TIME = "23:30";
    public static final String DEFAULT_ON_TIME = "07:00";
    public static final String DEFAULT_PIN = "1234";
    public static final int DEFAULT_BRIGHTNESS = 200;
    public static final int DEFAULT_PORT = 8080;
    public static final int DEFAULT_BOOT_DELAY = 20;
    public static final int MAX_BOOT_DELAY = 300;
    public static final int MAX_REFRESH_SECONDS = 86400;

    private static final Charset UTF_8 = Charset.forName("UTF-8");
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final SharedPreferences prefs;

    public KioskConfig(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.contains(KEY_PIN_SALT) || !prefs.contains(KEY_PIN_HASH)) {
            setPin(DEFAULT_PIN);
        }
    }

    public String getUrl() {
        return prefs.getString(KEY_URL, "").trim();
    }

    public void setUrl(String url) {
        prefs.edit().putString(KEY_URL, url == null ? "" : url.trim()).apply();
    }

    public int getRefreshSeconds() {
        int value = prefs.getInt(KEY_REFRESH_SECONDS, 0);
        return Math.max(0, Math.min(MAX_REFRESH_SECONDS, value));
    }

    public void setRefreshSeconds(int seconds) {
        prefs.edit().putInt(KEY_REFRESH_SECONDS, Math.max(0, Math.min(MAX_REFRESH_SECONDS, seconds))).apply();
    }

    public boolean isDailyRefresh() {
        return prefs.getBoolean(KEY_DAILY_REFRESH, false);
    }

    public void setDailyRefresh(boolean enabled) {
        prefs.edit().putBoolean(KEY_DAILY_REFRESH, enabled).apply();
    }

    public int getBrightness() {
        int value = prefs.getInt(KEY_BRIGHTNESS, DEFAULT_BRIGHTNESS);
        return Math.max(0, Math.min(255, value));
    }

    public void setBrightness(int brightness) {
        prefs.edit().putInt(KEY_BRIGHTNESS, Math.max(0, Math.min(255, brightness))).apply();
    }

    public String getOffTime() {
        return readTime(KEY_OFF_TIME, DEFAULT_OFF_TIME);
    }

    public void setOffTime(String value) {
        if (parseMinutes(value) >= 0) {
            prefs.edit().putString(KEY_OFF_TIME, formatMinutes(parseMinutes(value))).apply();
        }
    }

    public String getOnTime() {
        return readTime(KEY_ON_TIME, DEFAULT_ON_TIME);
    }

    public void setOnTime(String value) {
        if (parseMinutes(value) >= 0) {
            prefs.edit().putString(KEY_ON_TIME, formatMinutes(parseMinutes(value))).apply();
        }
    }

    public int getOffMinutes() {
        return parseMinutes(getOffTime());
    }

    public int getOnMinutes() {
        return parseMinutes(getOnTime());
    }

    public String getOrientation() {
        return normalizeOrientation(prefs.getString(KEY_ORIENTATION, "landscape"));
    }

    public void setOrientation(String orientation) {
        prefs.edit().putString(KEY_ORIENTATION, normalizeOrientation(orientation)).apply();
    }

    public int getActivityOrientation() {
        String orientation = getOrientation();
        if ("landscape_reverse".equals(orientation)) {
            return ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE;
        }
        if ("landscape_sensor".equals(orientation)) {
            return ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        }
        if ("portrait".equals(orientation)) {
            return ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        }
        if ("portrait_reverse".equals(orientation)) {
            return ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT;
        }
        if ("portrait_sensor".equals(orientation)) {
            return ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT;
        }
        if ("sensor".equals(orientation)) {
            return ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR;
        }
        return ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
    }

    private static String normalizeOrientation(String orientation) {
        if ("landscape_reverse".equals(orientation)
                || "landscape_sensor".equals(orientation)
                || "portrait".equals(orientation)
                || "portrait_reverse".equals(orientation)
                || "portrait_sensor".equals(orientation)
                || "sensor".equals(orientation)) {
            return orientation;
        }
        return "landscape";
    }

    public int getBootDelaySeconds() {
        int value = prefs.getInt(KEY_BOOT_DELAY, DEFAULT_BOOT_DELAY);
        return Math.max(0, Math.min(MAX_BOOT_DELAY, value));
    }

    public void setBootDelaySeconds(int seconds) {
        prefs.edit().putInt(KEY_BOOT_DELAY, Math.max(0, Math.min(MAX_BOOT_DELAY, seconds))).apply();
    }

    public boolean getHomeMode() {
        return prefs.getBoolean(KEY_HOME_MODE, false);
    }

    public void setHomeMode(boolean enabled) {
        prefs.edit().putBoolean(KEY_HOME_MODE, enabled).apply();
    }

    public boolean isServerEnabled() {
        return prefs.getBoolean(KEY_SERVER_ENABLED, true);
    }

    public void setServerEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SERVER_ENABLED, enabled).apply();
    }

    public int getPort() {
        int value = prefs.getInt(KEY_SERVER_PORT, DEFAULT_PORT);
        return value < 0 || value > 65535 ? DEFAULT_PORT : value;
    }

    public void setPort(int port) {
        prefs.edit().putInt(KEY_SERVER_PORT, Math.max(0, Math.min(65535, port))).apply();
    }

    public int getServerPort() {
        if (!isServerEnabled()) {
            return 0;
        }
        int port = getPort();
        return port >= 1 && port <= 65535 ? port : 0;
    }

    public String getToken() {
        return prefs.getString(KEY_SERVER_TOKEN, "").trim();
    }

    public void setToken(String token) {
        prefs.edit().putString(KEY_SERVER_TOKEN, token == null ? "" : token.trim()).apply();
    }

    public boolean isScreenOff() {
        return prefs.getBoolean(KEY_SCREEN_OFF, false);
    }

    public void setScreenOff(boolean off) {
        prefs.edit().putBoolean(KEY_SCREEN_OFF, off).apply();
    }

    public boolean isKioskPaused() {
        return prefs.getBoolean(KEY_KIOSK_PAUSED, false);
    }

    public void setKioskPaused(boolean paused) {
        prefs.edit().putBoolean(KEY_KIOSK_PAUSED, paused).apply();
    }

    public boolean isDefaultPinActive() {
        return verifyPin(DEFAULT_PIN);
    }

    public boolean verifyPin(String pin) {
        if (pin == null) {
            return false;
        }
        String salt = prefs.getString(KEY_PIN_SALT, null);
        String expected = prefs.getString(KEY_PIN_HASH, null);
        if (salt == null || expected == null) {
            return false;
        }
        String actual = hashPin(salt, pin);
        return MessageDigest.isEqual(expected.getBytes(UTF_8), actual.getBytes(UTF_8));
    }

    public void setPin(String pin) {
        byte[] saltBytes = new byte[16];
        new SecureRandom().nextBytes(saltBytes);
        String salt = toHex(saltBytes);
        String hash = hashPin(salt, pin);
        prefs.edit().putString(KEY_PIN_SALT, salt).putString(KEY_PIN_HASH, hash).apply();
    }

    public static boolean isValidPin(String pin) {
        if (pin == null) {
            return false;
        }
        int length = pin.length();
        if (length < 4 || length > 12) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            char c = pin.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    public static boolean isValidUrl(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        if (trimmed.length() == 0) {
            return false;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isWhitespace(c) || c < 0x20 || c == 0x7f) {
                return false;
            }
        }
        Uri uri = Uri.parse(trimmed);
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            return false;
        }
        String host = uri.getHost();
        return host != null && host.length() > 0;
    }

    public static boolean isHttpScheme(String url) {
        if (url == null) {
            return false;
        }
        String scheme = Uri.parse(url).getScheme();
        return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
    }

    public static int parseMinutes(String value) {
        if (value == null || value.length() != 5 || value.charAt(2) != ':') {
            return -1;
        }
        char h1 = value.charAt(0);
        char h2 = value.charAt(1);
        char m1 = value.charAt(3);
        char m2 = value.charAt(4);
        if (!isDigit(h1) || !isDigit(h2) || !isDigit(m1) || !isDigit(m2)) {
            return -1;
        }
        int hours = (h1 - '0') * 10 + (h2 - '0');
        int minutes = (m1 - '0') * 10 + (m2 - '0');
        if (hours > 23 || minutes > 59) {
            return -1;
        }
        return hours * 60 + minutes;
    }

    public static String formatMinutes(int totalMinutes) {
        return String.format(Locale.US, "%02d:%02d", totalMinutes / 60, totalMinutes % 60);
    }

    public static boolean isOffWindow(KioskConfig config, long nowMillis) {
        int off = config.getOffMinutes();
        int on = config.getOnMinutes();
        if (off == on) {
            return false;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(nowMillis);
        int current = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE);
        if (off > on) {
            return current >= off || current < on;
        }
        return current >= off && current < on;
    }

    public static long nextOccurrence(int minutesOfDay, long nowMillis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(nowMillis);
        calendar.set(Calendar.HOUR_OF_DAY, minutesOfDay / 60);
        calendar.set(Calendar.MINUTE, minutesOfDay % 60);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        if (calendar.getTimeInMillis() <= nowMillis) {
            calendar.add(Calendar.DAY_OF_YEAR, 1);
        }
        return calendar.getTimeInMillis();
    }

    public static void applyHomeMode(Context context, boolean enabled) {
        int state = enabled
                ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        ComponentName alias = new ComponentName(context.getPackageName(), context.getPackageName() + ".HomeAlias");
        context.getPackageManager().setComponentEnabledSetting(alias, state, PackageManager.DONT_KILL_APP);
    }

    private String readTime(String key, String fallback) {
        String value = prefs.getString(key, fallback);
        return parseMinutes(value) >= 0 ? value : fallback;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static String hashPin(String salt, String pin) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt.getBytes(UTF_8));
            return toHex(digest.digest(pin.getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String toHex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xff;
            out[i * 2] = HEX[value >>> 4];
            out[i * 2 + 1] = HEX[value & 0x0f];
        }
        return new String(out);
    }
}
