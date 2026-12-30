package eu.frigo.dispensa.sync.webdav.client;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

import okhttp3.HttpUrl;

/**
 * Persists user-confirmed SHA-256 certificate fingerprints per WebDAV origin ({@code host:port}).
 * Stored in a dedicated SharedPreferences file so no Room DB migration is required.
 */
public final class WebDavCertificatePinStore {
    public static final String PREFS_NAME = "sync_webdav_cert_pins";

    private WebDavCertificatePinStore() {}

    public static String originFromUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return null;
        HttpUrl parsed = HttpUrl.parse(rawUrl.trim());
        return originFromUrl(parsed);
    }

    public static String originFromUrl(HttpUrl url) {
        if (url == null || !url.isHttps()) return null;
        return formatOrigin(url.host(), url.port());
    }

    public static String formatOrigin(String host, int port) {
        if (host == null || host.trim().isEmpty()) return "";
        String normalizedHost = host.trim().toLowerCase(Locale.ROOT);
        if (normalizedHost.contains(":") && !normalizedHost.startsWith("[")) {
            normalizedHost = "[" + normalizedHost + "]";
        }
        int effectivePort = port > 0 ? port : 443;
        return normalizedHost + ":" + effectivePort;
    }

    public static String getPin(Context context, String rawUrl) {
        if (context == null) return null;
        return getPin(prefs(context), rawUrl);
    }

    public static String getPin(SharedPreferences prefs, String rawUrl) {
        if (prefs == null) return null;
        String origin = originFromUrl(rawUrl);
        if (origin == null || origin.isEmpty()) return null;
        return WebDavCertInfo.normalizeFingerprint(prefs.getString(origin, null));
    }

    public static void setPin(Context context, String rawUrl, String sha256Fingerprint) {
        if (context == null) return;
        setPin(prefs(context), rawUrl, sha256Fingerprint);
    }

    public static void setPin(SharedPreferences prefs, String rawUrl, String sha256Fingerprint) {
        if (prefs == null) return;
        String origin = originFromUrl(rawUrl);
        String normalized = WebDavCertInfo.normalizeFingerprint(sha256Fingerprint);
        if (origin == null || origin.isEmpty() || normalized == null) return;
        prefs.edit().putString(origin, normalized).apply();
    }

    public static void removePin(Context context, String rawUrl) {
        if (context == null) return;
        removePin(prefs(context), rawUrl);
    }

    public static void removePin(SharedPreferences prefs, String rawUrl) {
        if (prefs == null) return;
        String origin = originFromUrl(rawUrl);
        if (origin == null || origin.isEmpty()) return;
        prefs.edit().remove(origin).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
