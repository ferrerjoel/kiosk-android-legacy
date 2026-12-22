package com.kiosk.panel;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.Calendar;

public class MainActivity extends Activity {

    private static final int IMMERSIVE_FLAGS =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;

    private static final long IMMERSIVE_INTERVAL_MS = 2000L;
    private static final long CORNER_WINDOW_MS = 2000L;
    private static final int CORNER_SIZE_DP = 100;
    private static final String ASSET_BASE_URL = "file:///android_asset/";
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private static final String FALLBACK_ERROR_HTML =
            "<!DOCTYPE html><html lang=\"es\"><head><meta charset=\"utf-8\">"
                    + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                    + "<title>Sin conexion</title></head>"
                    + "<body style=\"margin:0;background:#000;color:#fff;font-family:sans-serif;text-align:center\">"
                    + "<div style=\"padding-top:18vh\"><div id=\"clock\" style=\"font-size:84px\">--:--:--</div>"
                    + "<div id=\"date\" style=\"font-size:22px;color:#bbb;margin-top:8px\"></div>"
                    + "<h1 style=\"font-size:28px;margin-top:36px;color:#ffb74d\">Sin conexion con la pagina</h1>"
                    + "<p style=\"font-size:22px\">Codigo: __ERROR_CODE__</p>"
                    + "<p style=\"font-size:18px;color:#bbb\">__ERROR_DESC__</p>"
                    + "<p style=\"font-size:15px;color:#777\">__URL__</p></div>"
                    + "<script>function p(n){return n<10?\"0\"+n:\"\"+n}"
                    + "function t(){var d=new Date();"
                    + "document.getElementById(\"clock\").textContent=p(d.getHours())+\":\"+p(d.getMinutes())+\":\"+p(d.getSeconds());"
                    + "document.getElementById(\"date\").textContent=d.getDate()+\"/\"+(d.getMonth()+1)+\"/\"+d.getFullYear()}"
                    + "t();setInterval(t,1000);</script></body></html>";

    private KioskConfig config;
    private FrameLayout root;
    private WebView webView;
    private View blackoutView;
    private Handler handler;
    private PowerManager.WakeLock wakeLock;
    private BroadcastReceiver commandReceiver;
    private AlertDialog pinDialog;

    private String targetUrl = "";
    private String lastStartedUrl = "";
    private boolean showingError;
    private boolean resumed;
    private boolean hasFocus;
    private boolean dialogShowing;
    private boolean autoSettingsOpened;

    private int cornerSizePx;
    private int touchSlop;
    private final long[] cornerTaps = new long[4];
    private int cornerTapCount;
    private boolean cornerDownValid;
    private float cornerDownX;
    private float cornerDownY;

    private final Runnable immersiveRunnable = new Runnable() {
        @Override
        public void run() {
            applyImmersive();
            if (handler != null) {
                handler.postDelayed(this, IMMERSIVE_INTERVAL_MS);
            }
        }
    };

    private final Runnable regainFocusRunnable = new Runnable() {
        @Override
        public void run() {
            if (!hasFocus && resumed && !dialogShowing && !config.isScreenOff()) {
                MainActivity.launch(MainActivity.this);
            }
        }
    };

    private final Runnable periodicReloadRunnable = new Runnable() {
        @Override
        public void run() {
            if (handler == null || !resumed || config.isScreenOff() || showingError || targetUrl.length() == 0) {
                return;
            }
            int seconds = config.getRefreshSeconds();
            if (seconds <= 0) {
                return;
            }
            webView.reload();
            handler.postDelayed(this, seconds * 1000L);
        }
    };

    private final Runnable dailyReloadRunnable = new Runnable() {
        @Override
        public void run() {
            if (handler == null || !resumed || config.isScreenOff() || showingError || targetUrl.length() == 0) {
                return;
            }
            if (!config.isDailyRefresh()) {
                return;
            }
            webView.reload();
            handler.postDelayed(this, millisToNextMidnight());
        }
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) {
                return;
            }
            String action = intent.getAction();
            if (KioskIntents.ACTION_SCREEN_OFF.equals(action)) {
                setScreenOff(true);
            } else if (KioskIntents.ACTION_SCREEN_ON.equals(action)) {
                setScreenOff(false);
            } else if (KioskIntents.ACTION_RELOAD.equals(action)) {
                reloadCurrent();
            } else if (KioskIntents.ACTION_LOAD_URL.equals(action)) {
                String url = intent.getStringExtra(KioskIntents.EXTRA_URL);
                if (url != null && KioskConfig.isValidUrl(url)) {
                    loadUrl(url.trim());
                }
            } else if (KioskIntents.ACTION_CONFIG_CHANGED.equals(action)) {
                applyCurrentConfig();
            } else if (KioskIntents.ACTION_RETRY.equals(action)) {
                if (showingError && targetUrl.length() > 0) {
                    loadUrl(targetUrl);
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        config = new KioskConfig(this);
        config.setKioskPaused(false);
        if (getIntent().getBooleanExtra(KioskIntents.EXTRA_SCREEN_OFF, false)) {
            config.setScreenOff(true);
        }
        if (getIntent().getBooleanExtra(KioskIntents.EXTRA_SCREEN_ON, false)) {
            config.setScreenOff(false);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setContentView(R.layout.activity_main);
        root = (FrameLayout) findViewById(R.id.root);
        webView = (WebView) findViewById(R.id.webview);
        blackoutView = new View(this);
        blackoutView.setBackgroundColor(Color.BLACK);
        blackoutView.setClickable(true);
        blackoutView.setFocusable(true);
        handler = new Handler(Looper.getMainLooper());
        cornerSizePx = dpToPx(CORNER_SIZE_DP);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        createWakeLock();
        KioskRuntime.setMainActivityCreated(true);
        KioskRuntime.setMainActivityResumed(false);
        KioskRuntime.setPageError(false);
        configureWebView();
        registerCommandReceiver();
        KioskService.start(this);
        applyCurrentConfig();
        applyImmersive();
        handler.postDelayed(immersiveRunnable, IMMERSIVE_INTERVAL_MS);
        openSettingsIfUnconfigured();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        KioskRuntime.setMainActivityResumed(true);
        applyCurrentConfig();
        KioskAlarms.scheduleWatchdog(this);
        applyImmersive();
        openSettingsIfUnconfigured();
    }

    @Override
    protected void onPause() {
        resumed = false;
        hasFocus = false;
        KioskRuntime.setMainActivityResumed(false);
        if (handler != null) {
            handler.removeCallbacks(regainFocusRunnable);
        }
        cancelContentTimers();
        releaseWakeLock();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        KioskRuntime.setMainActivityResumed(false);
        KioskRuntime.setMainActivityCreated(false);
        KioskRuntime.setPageError(false);
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
        if (receiver != null) {
            try {
                unregisterReceiver(receiver);
            } catch (IllegalArgumentException e) {
            }
        }
        releaseWakeLock();
        if (webView != null) {
            webView.stopLoading();
            if (root != null) {
                root.removeView(webView);
            }
            webView.removeAllViews();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent == null) {
            return;
        }
        if (intent.getBooleanExtra(KioskIntents.EXTRA_SCREEN_OFF, false)) {
            config.setScreenOff(true);
            setScreenOff(true);
        }
        if (intent.getBooleanExtra(KioskIntents.EXTRA_SCREEN_ON, false)) {
            config.setScreenOff(false);
            setScreenOff(false);
        }
        if (intent.getBooleanExtra(KioskIntents.EXTRA_RELOAD, false)) {
            reloadCurrent();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        this.hasFocus = hasFocus;
        if (hasFocus) {
            if (handler != null) {
                handler.removeCallbacks(regainFocusRunnable);
            }
            applyImmersive();
        } else if (handler != null && resumed && !dialogShowing && !config.isScreenOff()) {
            handler.removeCallbacks(regainFocusRunnable);
            handler.postDelayed(regainFocusRunnable, 400L);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyImmersive();
    }

    @Override
    public void onBackPressed() {
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isBlockedKey(keyCode)) {
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (isBlockedKey(keyCode)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cornerDownX = event.getX();
            cornerDownY = event.getY();
            cornerDownValid = event.getPointerCount() == 1 && isCorner(cornerDownX, cornerDownY);
        } else if (action == MotionEvent.ACTION_UP) {
            boolean valid = cornerDownValid
                    && event.getPointerCount() == 1
                    && isCorner(event.getX(), event.getY())
                    && Math.hypot(event.getX() - cornerDownX, event.getY() - cornerDownY) <= touchSlop;
            cornerDownValid = false;
            if (valid) {
                registerCornerTap();
            }
        } else if (action == MotionEvent.ACTION_CANCEL) {
            cornerDownValid = false;
        }
        return super.dispatchTouchEvent(event);
    }

    private void configureWebView() {
        webView.setBackgroundColor(Color.BLACK);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !KioskConfig.isHttpScheme(url);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (url != null && KioskConfig.isHttpScheme(url)) {
                    lastStartedUrl = url;
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (showingError) {
                    return;
                }
                if (url != null && KioskConfig.isHttpScheme(url)) {
                    onPageLoaded(url);
                }
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                if (isMainFrameError(view, failingUrl)) {
                    showErrorPage(errorCode, description, failingUrl);
                }
            }
        });
    }

    private void registerCommandReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(KioskIntents.ACTION_SCREEN_OFF);
        filter.addAction(KioskIntents.ACTION_SCREEN_ON);
        filter.addAction(KioskIntents.ACTION_RELOAD);
        filter.addAction(KioskIntents.ACTION_LOAD_URL);
        filter.addAction(KioskIntents.ACTION_CONFIG_CHANGED);
        filter.addAction(KioskIntents.ACTION_RETRY);
        commandReceiver = receiver;
        registerReceiver(commandReceiver, filter);
    }

    @SuppressWarnings("deprecation")
    private void createWakeLock() {
        PowerManager powerManager = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (powerManager != null) {
            wakeLock = powerManager.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "kiosk:screen");
            wakeLock.setReferenceCounted(false);
        }
    }

    @SuppressLint("WakelockTimeout")
    private void acquireWakeLock() {
        if (wakeLock != null && !wakeLock.isHeld()) {
            wakeLock.acquire();
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
    }

    private void applyCurrentConfig() {
        config = new KioskConfig(this);
        applyOrientation();
        applyScreenState();
        if (!config.isScreenOff()) {
            KioskScreen.disableKeyguard(this);
        }
        applyUrlFromConfig();
        updateContentTimers();
        applyImmersive();
    }

    private void applyOrientation() {
        setRequestedOrientation(config.getActivityOrientation());
    }

    private void applyScreenState() {
        setScreenOff(config.isScreenOff());
    }

    private void setScreenOff(boolean off) {
        if (off) {
            if (pinDialog != null && pinDialog.isShowing()) {
                pinDialog.dismiss();
            }
            if (handler != null) {
                handler.removeCallbacks(regainFocusRunnable);
            }
            cancelContentTimers();
            releaseWakeLock();
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
            WindowManager.LayoutParams params = getWindow().getAttributes();
            params.screenBrightness = 0.0f;
            getWindow().setAttributes(params);
            showBlackout();
        } else {
            hideBlackout();
            WindowManager.LayoutParams params = getWindow().getAttributes();
            params.screenBrightness = brightnessFraction(config.getBrightness());
            getWindow().setAttributes(params);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
            if (resumed) {
                acquireWakeLock();
            }
            updateContentTimers();
        }
        applyImmersive();
        if (off) {
            KioskScreen.lockNowIfAdmin(this);
        }
    }

    private void showBlackout() {
        if (blackoutView.getParent() == null) {
            root.addView(blackoutView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        }
        blackoutView.setVisibility(View.VISIBLE);
        blackoutView.bringToFront();
    }

    private void hideBlackout() {
        if (blackoutView.getParent() != null) {
            root.removeView(blackoutView);
        }
    }

    private void applyUrlFromConfig() {
        String configured = config.getUrl();
        if (configured.length() > 0 && !configured.equals(targetUrl)) {
            loadUrl(configured);
        }
    }

    private void loadUrl(String url) {
        if (webView == null || !KioskConfig.isValidUrl(url)) {
            return;
        }
        targetUrl = url.trim();
        lastStartedUrl = targetUrl;
        showingError = false;
        KioskRuntime.setPageError(false);
        KioskService.send(this, KioskService.ACTION_PAGE_LOADING);
        cancelContentTimers();
        webView.stopLoading();
        webView.loadUrl(targetUrl);
    }

    private void reloadCurrent() {
        if (webView == null) {
            return;
        }
        if (showingError) {
            if (targetUrl.length() > 0) {
                loadUrl(targetUrl);
            }
            return;
        }
        if (targetUrl.length() == 0) {
            return;
        }
        cancelContentTimers();
        webView.reload();
    }

    private boolean isMainFrameError(WebView view, String failingUrl) {
        if (failingUrl == null) {
            return false;
        }
        if (sameUrl(failingUrl, targetUrl) || sameUrl(failingUrl, lastStartedUrl)) {
            return true;
        }
        if (sameUrl(failingUrl, view.getUrl())) {
            return true;
        }
        return sameUrl(failingUrl, view.getOriginalUrl());
    }

    private void showErrorPage(int errorCode, String description, String failingUrl) {
        showingError = true;
        KioskRuntime.setPageError(true);
        cancelContentTimers();
        String html = buildErrorHtml(errorCode, description, failingUrl);
        webView.stopLoading();
        webView.loadDataWithBaseURL(ASSET_BASE_URL, html, "text/html", "UTF-8", null);
        KioskService.send(this, KioskService.ACTION_PAGE_ERROR);
    }

    private void onPageLoaded(String url) {
        showingError = false;
        lastStartedUrl = url;
        KioskRuntime.setPageError(false);
        KioskService.send(this, KioskService.ACTION_PAGE_OK);
        updateContentTimers();
    }

    private void updateContentTimers() {
        cancelContentTimers();
        if (handler == null || !resumed || config.isScreenOff() || showingError || targetUrl.length() == 0) {
            return;
        }
        int seconds = config.getRefreshSeconds();
        if (seconds > 0) {
            handler.postDelayed(periodicReloadRunnable, seconds * 1000L);
        }
        if (config.isDailyRefresh()) {
            handler.postDelayed(dailyReloadRunnable, millisToNextMidnight());
        }
    }

    private void cancelContentTimers() {
        if (handler != null) {
            handler.removeCallbacks(periodicReloadRunnable);
            handler.removeCallbacks(dailyReloadRunnable);
        }
    }

    private static long millisToNextMidnight() {
        Calendar now = Calendar.getInstance();
        Calendar next = (Calendar) now.clone();
        next.set(Calendar.HOUR_OF_DAY, 0);
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        next.add(Calendar.DAY_OF_YEAR, 1);
        return Math.max(1000L, next.getTimeInMillis() - now.getTimeInMillis());
    }

    private String buildErrorHtml(int errorCode, String description, String failingUrl) {
        String template = null;
        InputStream input = null;
        try {
            input = getAssets().open("error.html");
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            template = new String(output.toByteArray(), UTF_8);
        } catch (IOException e) {
            template = FALLBACK_ERROR_HTML;
        } finally {
            if (input != null) {
                try {
                    input.close();
                } catch (IOException e) {
                }
            }
        }
        String desc = description == null ? "" : description.trim();
        if (desc.length() == 0) {
            desc = getString(R.string.error_page_default_desc);
        }
        String url = failingUrl == null ? "" : failingUrl;
        return template
                .replace("__ERROR_CODE__", escapeHtml(errorCodeText(errorCode)))
                .replace("__ERROR_DESC__", escapeHtml(desc))
                .replace("__URL__", escapeHtml(url));
    }

    private static String errorCodeText(int code) {
        String name;
        switch (code) {
            case WebViewClient.ERROR_UNKNOWN:
                name = "ERROR_UNKNOWN";
                break;
            case WebViewClient.ERROR_HOST_LOOKUP:
                name = "ERROR_HOST_LOOKUP";
                break;
            case WebViewClient.ERROR_UNSUPPORTED_AUTH_SCHEME:
                name = "ERROR_UNSUPPORTED_AUTH_SCHEME";
                break;
            case WebViewClient.ERROR_AUTHENTICATION:
                name = "ERROR_AUTHENTICATION";
                break;
            case WebViewClient.ERROR_PROXY_AUTHENTICATION:
                name = "ERROR_PROXY_AUTHENTICATION";
                break;
            case WebViewClient.ERROR_CONNECT:
                name = "ERROR_CONNECT";
                break;
            case WebViewClient.ERROR_IO:
                name = "ERROR_IO";
                break;
            case WebViewClient.ERROR_TIMEOUT:
                name = "ERROR_TIMEOUT";
                break;
            case WebViewClient.ERROR_REDIRECT_LOOP:
                name = "ERROR_REDIRECT_LOOP";
                break;
            case WebViewClient.ERROR_UNSUPPORTED_SCHEME:
                name = "ERROR_UNSUPPORTED_SCHEME";
                break;
            case WebViewClient.ERROR_FAILED_SSL_HANDSHAKE:
                name = "ERROR_FAILED_SSL_HANDSHAKE";
                break;
            case WebViewClient.ERROR_BAD_URL:
                name = "ERROR_BAD_URL";
                break;
            case WebViewClient.ERROR_FILE:
                name = "ERROR_FILE";
                break;
            case WebViewClient.ERROR_FILE_NOT_FOUND:
                name = "ERROR_FILE_NOT_FOUND";
                break;
            case WebViewClient.ERROR_TOO_MANY_REQUESTS:
                name = "ERROR_TOO_MANY_REQUESTS";
                break;
            default:
                name = "ERROR";
                break;
        }
        return code + " (" + name + ")";
    }

    private static String escapeHtml(String value) {
        StringBuilder builder = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&':
                    builder.append("&amp;");
                    break;
                case '<':
                    builder.append("&lt;");
                    break;
                case '>':
                    builder.append("&gt;");
                    break;
                case '"':
                    builder.append("&quot;");
                    break;
                case '\'':
                    builder.append("&#39;");
                    break;
                default:
                    builder.append(c);
                    break;
            }
        }
        return builder.toString();
    }

    private static boolean sameUrl(String first, String second) {
        if (first == null || second == null) {
            return false;
        }
        if (first.equals(second)) {
            return true;
        }
        Uri a = Uri.parse(first);
        Uri b = Uri.parse(second);
        String schemeA = a.getScheme();
        String schemeB = b.getScheme();
        if (schemeA == null || schemeB == null || !schemeA.equalsIgnoreCase(schemeB)) {
            return false;
        }
        String hostA = a.getHost();
        String hostB = b.getHost();
        if (hostA == null || hostB == null || !hostA.equalsIgnoreCase(hostB)) {
            return false;
        }
        if (effectivePort(a) != effectivePort(b)) {
            return false;
        }
        String pathA = normalizePath(a.getPath());
        String pathB = normalizePath(b.getPath());
        if (!pathA.equals(pathB)) {
            return false;
        }
        String queryA = a.getQuery() == null ? "" : a.getQuery();
        String queryB = b.getQuery() == null ? "" : b.getQuery();
        return queryA.equals(queryB);
    }

    private static int effectivePort(Uri uri) {
        int port = uri.getPort();
        if (port != -1) {
            return port;
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private static String normalizePath(String path) {
        if (path == null || path.length() == 0) {
            return "/";
        }
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private static boolean isBlockedKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_BACK
                || keyCode == KeyEvent.KEYCODE_MENU
                || keyCode == KeyEvent.KEYCODE_SEARCH
                || keyCode == KeyEvent.KEYCODE_APP_SWITCH;
    }

    private boolean isCorner(float x, float y) {
        if (root == null) {
            return false;
        }
        int width = root.getWidth();
        int height = root.getHeight();
        return width > 0 && height > 0
                && x >= width - cornerSizePx && x <= width
                && y >= 0 && y <= cornerSizePx;
    }

    private void registerCornerTap() {
        if (config.isScreenOff()) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (cornerTapCount > 0 && now - cornerTaps[0] >= CORNER_WINDOW_MS) {
            cornerTapCount = 0;
        }
        if (cornerTapCount < cornerTaps.length) {
            cornerTaps[cornerTapCount] = now;
            cornerTapCount++;
        }
        if (cornerTapCount == cornerTaps.length) {
            cornerTapCount = 0;
            openSettingsWithPin();
        }
    }

    private void openSettingsWithPin() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setSingleLine(true);
        input.setGravity(Gravity.CENTER);
        input.setHint(R.string.pin_dialog_hint);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        int horizontalPadding = dpToPx(20);
        FrameLayout container = new FrameLayout(this);
        container.setPadding(horizontalPadding, dpToPx(8), horizontalPadding, 0);
        container.addView(input, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.pin_dialog_title)
                .setView(container)
                .setPositiveButton(R.string.pin_dialog_ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String pin = input.getText().toString().trim();
                        if (config.verifyPin(pin)) {
                            openSettings();
                        } else {
                            Toast.makeText(MainActivity.this, R.string.pin_incorrect, Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton(R.string.pin_dialog_cancel, null)
                .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                input.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        });
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                dialogShowing = false;
                pinDialog = null;
            }
        });
        pinDialog = dialog;
        dialogShowing = true;
        dialog.show();
    }

    private void openSettingsIfUnconfigured() {
        if (autoSettingsOpened || config.isScreenOff() || config.getUrl().length() > 0) {
            return;
        }
        autoSettingsOpened = true;
        openSettings();
    }

    private void openSettings() {
        KioskRuntime.setSettingsResumed(true);
        startActivity(new Intent(this, SettingsActivity.class));
    }

    private void applyImmersive() {
        View decorView = getWindow().getDecorView();
        decorView.setSystemUiVisibility(IMMERSIVE_FLAGS);
    }

    private static float brightnessFraction(int brightness) {
        int clamped = Math.max(1, Math.min(255, brightness));
        return clamped / 255.0f;
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    public static void launch(Context context) {
        launch(context, false, false, false);
    }

    public static void launchScreenOff(Context context) {
        launch(context, true, false, false);
    }

    public static void launchScreenOn(Context context) {
        launch(context, false, true, false);
    }

    private static void launch(Context context, boolean screenOffExtra, boolean screenOnExtra, boolean reloadExtra) {
        Context app = context.getApplicationContext();
        Intent intent = new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (screenOffExtra) {
            intent.putExtra(KioskIntents.EXTRA_SCREEN_OFF, true);
        }
        if (screenOnExtra) {
            intent.putExtra(KioskIntents.EXTRA_SCREEN_ON, true);
        }
        if (reloadExtra) {
            intent.putExtra(KioskIntents.EXTRA_RELOAD, true);
        }
        app.startActivity(intent);
    }
}
