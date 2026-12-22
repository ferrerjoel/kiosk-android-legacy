package com.kiosk.panel;

import android.annotation.TargetApi;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

public class KioskService extends Service {

    public static final String ACTION_PAGE_ERROR = "com.kiosk.panel.action.PAGE_ERROR";
    public static final String ACTION_PAGE_LOADING = "com.kiosk.panel.action.PAGE_LOADING";
    public static final String ACTION_PAGE_OK = "com.kiosk.panel.action.PAGE_OK";

    private static final String CHANNEL_ID = "kiosk_service";
    private static final int NOTIFICATION_ID = 1001;
    private static final long WATCH_INTERVAL_MS = 5000L;
    private static final long[] RETRY_DELAYS_MS = {5000L, 15000L, 30000L, 60000L, 120000L, 300000L};

    private Handler handler;
    private KioskHttpServer httpServer;
    private int retryAttempt;
    private boolean retryPending;
    private boolean retryInFlight;

    private final Runnable watchRunnable = new Runnable() {
        @Override
        public void run() {
            watchOnce();
            if (handler != null) {
                handler.postDelayed(this, WATCH_INTERVAL_MS);
            }
        }
    };

    private final Runnable retryRunnable = new Runnable() {
        @Override
        public void run() {
            retryPending = false;
            retryInFlight = true;
            if (KioskRuntime.isMainActivityCreated()) {
                KioskIntents.send(KioskService.this, KioskIntents.ACTION_RETRY);
            } else {
                KioskConfig config = new KioskConfig(KioskService.this);
                if (!config.isScreenOff() && !KioskConfig.isOffWindow(config, System.currentTimeMillis())) {
                    MainActivity.launch(KioskService.this);
                } else {
                    retryInFlight = false;
                }
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());
        KioskConfig config = new KioskConfig(this);
        KioskConfig.applyHomeMode(this, config.getHomeMode());
        KioskAlarms.scheduleDaily(this);
        KioskAlarms.scheduleWatchdog(this);
        restartHttpServer();
        handler.postDelayed(watchRunnable, WATCH_INTERVAL_MS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIFICATION_ID, buildNotification());
        String action = intent == null ? null : intent.getAction();
        if (ACTION_PAGE_ERROR.equals(action)) {
            scheduleRetry();
            return START_STICKY;
        }
        if (ACTION_PAGE_LOADING.equals(action)) {
            cancelRetry();
            return START_STICKY;
        }
        if (ACTION_PAGE_OK.equals(action)) {
            cancelRetry();
            retryAttempt = 0;
            return START_STICKY;
        }
        if (KioskIntents.ACTION_CONFIG_CHANGED.equals(action)) {
            KioskConfig config = new KioskConfig(this);
            KioskConfig.applyHomeMode(this, config.getHomeMode());
            KioskAlarms.scheduleDaily(this);
            KioskAlarms.scheduleWatchdog(this);
            restartHttpServer();
            return START_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        if (handler == null) {
            return;
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                KioskConfig config = new KioskConfig(KioskService.this);
                if (config.isKioskPaused() || config.isScreenOff() || KioskConfig.isOffWindow(config, System.currentTimeMillis())) {
                    return;
                }
                MainActivity.launch(KioskService.this);
            }
        }, 500L);
    }

    @Override
    public void onDestroy() {
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
        if (httpServer != null) {
            httpServer.stop();
            httpServer = null;
        }
        stopForeground(true);
        super.onDestroy();
    }

    private void watchOnce() {
        KioskConfig config = new KioskConfig(this);
        if (config.isKioskPaused() || config.isScreenOff() || KioskConfig.isOffWindow(config, System.currentTimeMillis())) {
            return;
        }
        if (!KioskRuntime.isKioskVisible()) {
            MainActivity.launch(this);
        }
        if (KioskRuntime.isPageError() && !retryPending && !retryInFlight && KioskRuntime.isMainActivityCreated()) {
            scheduleRetry();
        }
    }

    private void scheduleRetry() {
        if (handler == null || retryPending) {
            return;
        }
        retryInFlight = false;
        int index = Math.min(retryAttempt, RETRY_DELAYS_MS.length - 1);
        long delay = RETRY_DELAYS_MS[index];
        retryAttempt = Math.min(retryAttempt + 1, RETRY_DELAYS_MS.length);
        retryPending = true;
        handler.postDelayed(retryRunnable, delay);
    }

    private void cancelRetry() {
        if (handler != null) {
            handler.removeCallbacks(retryRunnable);
        }
        retryPending = false;
        retryInFlight = false;
    }

    private void restartHttpServer() {
        if (httpServer != null) {
            httpServer.stop();
            httpServer = null;
        }
        int port = new KioskConfig(this).getServerPort();
        if (port > 0) {
            httpServer = new KioskHttpServer(this, port);
            httpServer.start();
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            Api26.createChannel(this);
        }
    }

    @SuppressWarnings("deprecation")
    private Notification buildNotification() {
        Intent intent = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT);
        if (Build.VERSION.SDK_INT >= 26) {
            return Api26.buildNotification(this, contentIntent);
        }
        return new Notification.Builder(this)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.service_notification))
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    public static void start(Context context) {
        start(context, new Intent(context, KioskService.class));
    }

    public static void send(Context context, String action) {
        start(context, new Intent(context, KioskService.class).setAction(action));
    }

    public static void stop(Context context) {
        Context app = context.getApplicationContext();
        app.stopService(new Intent(app, KioskService.class));
    }

    private static void start(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        if (new KioskConfig(app).isKioskPaused()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            Api26.startForegroundService(app, intent);
        } else {
            app.startService(intent);
        }
    }

    @TargetApi(26)
    private static final class Api26 {

        private Api26() {
        }

        static void createChannel(Context context) {
            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) {
                return;
            }
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }

        static Notification buildNotification(Context context, PendingIntent contentIntent) {
            return new Notification.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_notify_sync)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(context.getString(R.string.service_notification))
                    .setContentIntent(contentIntent)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .build();
        }

        static void startForegroundService(Context context, Intent intent) {
            context.startForegroundService(intent);
        }
    }
}
