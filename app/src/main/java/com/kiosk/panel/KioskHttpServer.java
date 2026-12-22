package com.kiosk.panel;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class KioskHttpServer {

    private static final String TAG = "KioskHttp";
    private static final int MAX_REQUEST_BYTES = 8192;
    private static final int TIMEOUT_MS = 5000;
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private final Context app;
    private final int port;
    private final Handler mainHandler;
    private volatile boolean running;
    private ServerSocket serverSocket;
    private Thread thread;

    public KioskHttpServer(Context context, int port) {
        app = context.getApplicationContext();
        this.port = port;
        mainHandler = new Handler(Looper.getMainLooper());
    }

    public void start() {
        if (running) {
            return;
        }
        running = true;
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                serve();
            }
        }, "kiosk-http");
        thread.start();
    }

    public void stop() {
        running = false;
        closeQuietly(serverSocket);
        serverSocket = null;
        thread = null;
    }

    private void serve() {
        ServerSocket socket = null;
        try {
            socket = new ServerSocket();
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress("0.0.0.0", port));
            socket.setSoTimeout(TIMEOUT_MS);
            if (!running) {
                closeQuietly(socket);
                return;
            }
            serverSocket = socket;
            while (running) {
                Socket client = null;
                try {
                    client = socket.accept();
                    handleClient(client);
                } catch (SocketTimeoutException e) {
                } catch (IOException e) {
                    if (running) {
                        Log.w(TAG, "accept failed: " + e.getMessage());
                    }
                } finally {
                    closeQuietly(client);
                }
            }
        } catch (IOException e) {
            if (running) {
                Log.e(TAG, "http server failed on port " + port + ": " + e.getMessage());
            }
        } finally {
            running = false;
            closeQuietly(socket);
        }
    }

    private void handleClient(Socket socket) {
        try {
            socket.setSoTimeout(TIMEOUT_MS);
            InputStream input = socket.getInputStream();
            OutputStream output = socket.getOutputStream();
            byte[] buffer = new byte[MAX_REQUEST_BYTES];
            int length = 0;
            int headerEnd = -1;
            while (headerEnd < 0 && length < MAX_REQUEST_BYTES) {
                int read = input.read(buffer, length, MAX_REQUEST_BYTES - length);
                if (read < 0) {
                    break;
                }
                length += read;
                headerEnd = findHeaderEnd(buffer, length);
            }
            if (headerEnd < 0) {
                respond(output, 400, "bad request");
                return;
            }
            String request = new String(buffer, 0, headerEnd, UTF_8);
            String[] lines = request.split("\r\n");
            if (lines.length == 0) {
                respond(output, 400, "bad request");
                return;
            }
            String[] requestLine = lines[0].split(" ");
            if (requestLine.length < 3) {
                respond(output, 400, "bad request");
                return;
            }
            String method = requestLine[0];
            String target = requestLine[1];
            String version = requestLine[2];
            if (!"GET".equals(method)) {
                respond(output, 405, "method not allowed");
                return;
            }
            if (!version.startsWith("HTTP/") || target.length() == 0 || target.charAt(0) != '/') {
                respond(output, 400, "bad request");
                return;
            }
            String headerToken = null;
            for (int i = 1; i < lines.length; i++) {
                String line = lines[i];
                if (line.length() == 0) {
                    break;
                }
                int colon = line.indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                String name = line.substring(0, colon).trim();
                if ("X-Kiosk-Token".equalsIgnoreCase(name) && headerToken == null) {
                    headerToken = line.substring(colon + 1).trim();
                }
            }
            String path;
            String rawQuery = "";
            int question = target.indexOf('?');
            if (question >= 0) {
                path = target.substring(0, question);
                rawQuery = target.substring(question + 1);
            } else {
                path = target;
            }
            Map<String, String> params;
            try {
                params = parseQuery(rawQuery);
            } catch (IllegalArgumentException e) {
                respond(output, 400, "bad request");
                return;
            }
            KioskConfig config = new KioskConfig(app);
            InetAddress clientAddress = socket.getInetAddress();
            if (!isAuthorized(config, clientAddress, headerToken, params.get("token"))) {
                String ip = clientAddress == null ? "unknown" : clientAddress.getHostAddress();
                Log.w(TAG, "403 from " + ip + " for " + path);
                respond(output, 403, "forbidden");
                return;
            }
            handleAuthorized(output, path, params, config);
        } catch (SocketTimeoutException e) {
        } catch (IOException e) {
            Log.d(TAG, "connection closed: " + e.getMessage());
        }
    }

    private void handleAuthorized(OutputStream output, String path, Map<String, String> params, KioskConfig config) throws IOException {
        if ("/ping".equals(path)) {
            respond(output, 200, "pong");
        } else if ("/status".equals(path)) {
            respond(output, 200, statusJson(config));
        } else if ("/reload".equals(path)) {
            KioskIntents.send(app, KioskIntents.ACTION_RELOAD);
            launchIfMissing();
            respond(output, 200, "ok");
        } else if ("/url".equals(path)) {
            String url = params.get("u");
            if (url == null) {
                respond(output, 400, "missing u");
                return;
            }
            String trimmed = url.trim();
            if (!KioskConfig.isValidUrl(trimmed)) {
                respond(output, 400, "invalid url");
                return;
            }
            config.setUrl(trimmed);
            KioskIntents.sendLoadUrl(app, trimmed);
            launchIfMissing();
            respond(output, 200, "ok");
        } else if ("/brightness".equals(path)) {
            String value = params.get("v");
            int brightness;
            try {
                brightness = Integer.parseInt(value == null ? "" : value.trim());
            } catch (NumberFormatException e) {
                brightness = -1;
            }
            if (brightness < 0 || brightness > 255) {
                respond(output, 400, "invalid brightness");
                return;
            }
            config.setBrightness(brightness);
            KioskIntents.send(app, KioskIntents.ACTION_CONFIG_CHANGED);
            launchIfMissing();
            respond(output, 200, "ok");
        } else if ("/screen/off".equals(path)) {
            KioskScreen.requestOff(app);
            respond(output, 200, "ok");
        } else if ("/screen/on".equals(path)) {
            KioskScreen.requestOn(app);
            respond(output, 200, "ok");
        } else if ("/settings".equals(path)) {
            respond(output, 200, settingsJson(config));
        } else {
            respond(output, 404, "not found");
        }
    }

    private void launchIfMissing() {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                KioskConfig config = new KioskConfig(app);
                if (!config.isScreenOff() && !KioskRuntime.isMainActivityCreated() && !KioskRuntime.isSettingsResumed()) {
                    MainActivity.launch(app);
                }
            }
        });
    }

    private boolean isAuthorized(KioskConfig config, InetAddress client, String headerToken, String queryToken) {
        String token = config.getToken();
        if (token.length() > 0) {
            return (headerToken != null && constantTimeEquals(token, headerToken))
                    || (queryToken != null && constantTimeEquals(token, queryToken));
        }
        return isSameSubnet(client);
    }

    private boolean isSameSubnet(InetAddress client) {
        if (client == null) {
            return false;
        }
        byte[] clientBytes = client.getAddress();
        if (clientBytes == null || clientBytes.length != 4) {
            return false;
        }
        if (client.isLoopbackAddress()) {
            return true;
        }
        int clientValue = toInt(clientBytes);
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                if (!networkInterface.isUp() || networkInterface.isLoopback()) {
                    continue;
                }
                for (InterfaceAddress interfaceAddress : networkInterface.getInterfaceAddresses()) {
                    InetAddress local = interfaceAddress.getAddress();
                    if (local == null) {
                        continue;
                    }
                    byte[] localBytes = local.getAddress();
                    if (localBytes == null || localBytes.length != 4) {
                        continue;
                    }
                    int prefix = interfaceAddress.getNetworkPrefixLength();
                    if (prefix < 0 || prefix > 32) {
                        continue;
                    }
                    int mask = prefix == 0 ? 0 : (0xffffffff << (32 - prefix));
                    if ((clientValue & mask) == (toInt(localBytes) & mask)) {
                        return true;
                    }
                }
            }
        } catch (SocketException e) {
            Log.w(TAG, "subnet check failed: " + e.getMessage());
        }
        return false;
    }

    private static int toInt(byte[] bytes) {
        return ((bytes[0] & 0xff) << 24)
                | ((bytes[1] & 0xff) << 16)
                | ((bytes[2] & 0xff) << 8)
                | (bytes[3] & 0xff);
    }

    private static boolean constantTimeEquals(String first, String second) {
        return MessageDigest.isEqual(first.getBytes(UTF_8), second.getBytes(UTF_8));
    }

    private String statusJson(KioskConfig config) {
        String versionName = "";
        try {
            PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
            if (info.versionName != null) {
                versionName = info.versionName;
            }
        } catch (PackageManager.NameNotFoundException e) {
        }
        long uptime = SystemClock.elapsedRealtime() / 1000L;
        return "{\"url\":" + jsonString(config.getUrl())
                + ",\"brightness\":" + config.getBrightness()
                + ",\"screenOn\":" + isDisplayOn()
                + ",\"uptime\":" + uptime
                + ",\"versionName\":" + jsonString(versionName)
                + ",\"ip\":" + jsonString(getLocalIp())
                + ",\"ssid\":" + jsonString(getSsid())
                + ",\"screenOff\":" + config.isScreenOff()
                + ",\"deviceAdmin\":" + KioskScreen.isDeviceAdminActive(app) + "}";
    }

    @SuppressWarnings("deprecation")
    private boolean isDisplayOn() {
        PowerManager powerManager = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
        return powerManager != null && powerManager.isScreenOn();
    }

    private String settingsJson(KioskConfig config) {
        int serverPort = config.getServerPort();
        return "{\"url\":" + jsonString(config.getUrl())
                + ",\"refreshSeconds\":" + config.getRefreshSeconds()
                + ",\"dailyRefresh\":" + config.isDailyRefresh()
                + ",\"brightness\":" + config.getBrightness()
                + ",\"offTime\":" + jsonString(config.getOffTime())
                + ",\"onTime\":" + jsonString(config.getOnTime())
                + ",\"orientation\":" + jsonString(config.getOrientation())
                + ",\"bootDelaySeconds\":" + config.getBootDelaySeconds()
                + ",\"homeMode\":" + config.getHomeMode()
                + ",\"serverEnabled\":" + (serverPort > 0)
                + ",\"port\":" + serverPort
                + ",\"token\":" + jsonString(config.getToken()) + "}";
    }

    @SuppressWarnings("deprecation")
    private String getLocalIp() {
        try {
            WifiManager wifiManager = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
            if (wifiManager != null) {
                WifiInfo wifiInfo = wifiManager.getConnectionInfo();
                if (wifiInfo != null) {
                    int ip = wifiInfo.getIpAddress();
                    if (ip != 0) {
                        return (ip & 0xff) + "." + ((ip >> 8) & 0xff) + "." + ((ip >> 16) & 0xff) + "." + ((ip >> 24) & 0xff);
                    }
                }
            }
        } catch (RuntimeException e) {
        }
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                if (!networkInterface.isUp() || networkInterface.isLoopback()) {
                    continue;
                }
                Enumeration<InetAddress> addresses = networkInterface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (SocketException e) {
        }
        return "";
    }

    @SuppressWarnings("deprecation")
    private String getSsid() {
        try {
            WifiManager wifiManager = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
            if (wifiManager == null) {
                return "";
            }
            WifiInfo wifiInfo = wifiManager.getConnectionInfo();
            if (wifiInfo == null) {
                return "";
            }
            String ssid = wifiInfo.getSSID();
            if (ssid == null) {
                return "";
            }
            if (ssid.length() >= 2 && ssid.startsWith("\"") && ssid.endsWith("\"")) {
                ssid = ssid.substring(1, ssid.length() - 1);
            }
            if ("<unknown ssid>".equals(ssid) || "0x".equals(ssid)) {
                return "";
            }
            return ssid;
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static int findHeaderEnd(byte[] buffer, int length) {
        for (int i = 3; i < length; i++) {
            if (buffer[i - 3] == '\r' && buffer[i - 2] == '\n' && buffer[i - 1] == '\r' && buffer[i] == '\n') {
                return i + 1;
            }
        }
        return -1;
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> params = new HashMap<String, String>();
        if (rawQuery == null || rawQuery.length() == 0) {
            return params;
        }
        String[] pairs = rawQuery.split("&");
        for (String pair : pairs) {
            if (pair.length() == 0) {
                continue;
            }
            int equals = pair.indexOf('=');
            String key = equals >= 0 ? pair.substring(0, equals) : pair;
            String value = equals >= 0 ? pair.substring(equals + 1) : "";
            try {
                key = URLDecoder.decode(key, "UTF-8");
                value = URLDecoder.decode(value, "UTF-8");
            } catch (UnsupportedEncodingException e) {
                throw new IllegalStateException(e);
            }
            if (!params.containsKey(key)) {
                params.put(key, value);
            }
        }
        return params;
    }

    private static String jsonString(String value) {
        if (value == null) {
            return "\"\"";
        }
        StringBuilder builder = new StringBuilder(value.length() + 2);
        builder.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    builder.append("\\\"");
                    break;
                case '\\':
                    builder.append("\\\\");
                    break;
                case '\b':
                    builder.append("\\b");
                    break;
                case '\f':
                    builder.append("\\f");
                    break;
                case '\n':
                    builder.append("\\n");
                    break;
                case '\r':
                    builder.append("\\r");
                    break;
                case '\t':
                    builder.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        builder.append(String.format(Locale.US, "\\u%04x", (int) c));
                    } else {
                        builder.append(c);
                    }
                    break;
            }
        }
        builder.append('"');
        return builder.toString();
    }

    private static void respond(OutputStream output, int code, String body) throws IOException {
        byte[] bodyBytes = body.getBytes(UTF_8);
        StringBuilder header = new StringBuilder();
        header.append("HTTP/1.1 ").append(code).append(' ').append(reason(code)).append("\r\n");
        header.append("Content-Type: text/plain; charset=utf-8\r\n");
        header.append("Content-Length: ").append(bodyBytes.length).append("\r\n");
        if (code == 405) {
            header.append("Allow: GET\r\n");
        }
        header.append("Connection: close\r\n\r\n");
        output.write(header.toString().getBytes(UTF_8));
        output.write(bodyBytes);
        output.flush();
    }

    private static String reason(int code) {
        switch (code) {
            case 200:
                return "OK";
            case 400:
                return "Bad Request";
            case 403:
                return "Forbidden";
            case 404:
                return "Not Found";
            case 405:
                return "Method Not Allowed";
            default:
                return "Error";
        }
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException e) {
        }
    }
}
