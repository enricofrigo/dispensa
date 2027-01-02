package eu.frigo.dispensa.sync.core.engine;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Thread-safe, persisted ring buffer of local sync diagnostic logs.
 * Keeps the most recent entries in SharedPreferences so users can inspect,
 * copy, or share sync activity and errors when troubleshooting.
 * All credentials, auth headers, and URL userinfo are redacted before storage.
 */
public final class SyncDiagnosticLog {
    public static final String PREF_NAME = "sync_diagnostic_log";
    private static final String KEY_ENTRIES = "entries_json";
    public static final int MAX_ENTRIES = 200;
    private static final int MAX_FIELD_LENGTH = 500;

    public static final String LEVEL_INFO = "INFO";
    public static final String LEVEL_WARN = "WARN";
    public static final String LEVEL_ERROR = "ERROR";

    private static final Pattern AUTH_HEADER_PATTERN = Pattern.compile(
            "(?i)(authorization\\s*[:=]\\s*)(basic|bearer)\\s+[^\\s,;\"']+"
    );
    private static final Pattern URL_USERINFO_PATTERN = Pattern.compile(
            "(https?://)[^/@\\s]+:[^/@\\s]+@"
    );
    private static final Pattern SECRET_KV_PATTERN = Pattern.compile(
            "(?i)((?:password|passwd|pass|token|secret|api_key|apikey)\\s*[:=]\\s*)([^\\s&;,\"']+)"
    );

    private static final Gson GSON = new Gson();
    private static final Type LIST_TYPE = new TypeToken<List<Entry>>() {}.getType();
    private static final Deque<Entry> ENTRIES = new ArrayDeque<>();
    private static volatile SharedPreferences prefs;
    private static volatile boolean initialized = false;

    public static final class Entry {
        public long timestamp;
        public String level;
        public String tag;
        public String message;
        public String errorDetail;

        public Entry() {
        }

        public Entry(long timestamp, String level, String tag, String message, String errorDetail) {
            this.timestamp = timestamp;
            this.level = level;
            this.tag = tag;
            this.message = message;
            this.errorDetail = errorDetail;
        }
    }

    private SyncDiagnosticLog() {
    }

    public static synchronized void init(Context context) {
        if (context == null) {
            return;
        }
        Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
        if (initialized && prefs != null) {
            return;
        }
        prefs = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        ENTRIES.clear();
        String json = prefs.getString(KEY_ENTRIES, null);
        if (json != null && !json.trim().isEmpty()) {
            try {
                List<Entry> loaded = GSON.fromJson(json, LIST_TYPE);
                if (loaded != null) {
                    for (Entry e : loaded) {
                        if (e != null) {
                            ENTRIES.addLast(e);
                        }
                    }
                    trimLocked();
                }
            } catch (Exception ignored) {
                ENTRIES.clear();
            }
        }
        initialized = true;
    }

    public static void info(String tag, String message) {
        record(LEVEL_INFO, tag, message, null);
    }

    public static void warn(String tag, String message) {
        record(LEVEL_WARN, tag, message, null);
    }

    public static void warn(String tag, String message, Throwable error) {
        record(LEVEL_WARN, tag, message, error);
    }

    public static void error(String tag, String message, Throwable error) {
        record(LEVEL_ERROR, tag, message, error);
    }

    public static synchronized void record(String level, String tag, String message, Throwable error) {
        String safeLevel = level != null ? level : LEVEL_INFO;
        String safeTag = tag != null ? tag : "Sync";
        String safeMessage = truncate(redact(message != null ? message : ""));
        String errorDetail = formatErrorDetail(error);

        Entry entry = new Entry(System.currentTimeMillis(), safeLevel, safeTag, safeMessage, errorDetail);
        ENTRIES.addFirst(entry);
        trimLocked();
        persistLocked();
    }

    public static synchronized List<Entry> getEntries() {
        return new ArrayList<>(ENTRIES);
    }

    public static synchronized void clear() {
        ENTRIES.clear();
        persistLocked();
    }

    public static synchronized void resetForTesting() {
        ENTRIES.clear();
        prefs = null;
        initialized = false;
    }

    public static String formatForExport(List<Entry> entries, boolean errorsOnly, String headerInfo) {
        StringBuilder sb = new StringBuilder();
        if (headerInfo != null && !headerInfo.trim().isEmpty()) {
            sb.append(headerInfo.trim()).append("\n\n");
        }
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        int written = 0;
        if (entries != null) {
            for (Entry e : entries) {
                if (e == null) continue;
                if (errorsOnly && !LEVEL_ERROR.equals(e.level) && !LEVEL_WARN.equals(e.level)) {
                    continue;
                }
                sb.append(sdf.format(new Date(e.timestamp)))
                        .append(" [").append(e.level != null ? e.level : LEVEL_INFO).append("] ")
                        .append(e.tag != null ? e.tag : "Sync")
                        .append(": ")
                        .append(e.message != null ? e.message : "");
                if (e.errorDetail != null && !e.errorDetail.isEmpty()) {
                    sb.append("\n  -> ").append(e.errorDetail);
                }
                sb.append("\n");
                written++;
            }
        }
        if (written == 0) {
            sb.append("(no entries)\n");
        }
        return sb.toString().trim();
    }

    public static String redact(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String result = AUTH_HEADER_PATTERN.matcher(input).replaceAll("$1[REDACTED]");
        result = URL_USERINFO_PATTERN.matcher(result).replaceAll("$1[REDACTED]@");
        result = SECRET_KV_PATTERN.matcher(result).replaceAll("$1[REDACTED]");
        return result;
    }

    private static String formatErrorDetail(Throwable error) {
        if (error == null) {
            return null;
        }
        SyncHttpException httpEx = SyncHttpException.findInCauseChain(error);
        Throwable root = error;
        int depth = 0;
        while (root.getCause() != null && depth < 16) {
            root = root.getCause();
            depth++;
        }
        StringBuilder sb = new StringBuilder();
        if (httpEx != null) {
            sb.append("HTTP ").append(httpEx.getStatusCode()).append(" - ");
        }
        sb.append(root.getClass().getSimpleName());
        String msg = root.getMessage();
        if (msg != null && !msg.trim().isEmpty()) {
            sb.append(": ").append(msg.trim());
        }
        return truncate(redact(sb.toString()));
    }

    private static String truncate(String text) {
        if (text == null) return "";
        if (text.length() <= MAX_FIELD_LENGTH) return text;
        return text.substring(0, MAX_FIELD_LENGTH) + "...";
    }

    private static void trimLocked() {
        while (ENTRIES.size() > MAX_ENTRIES) {
            ENTRIES.removeLast();
        }
    }

    private static void persistLocked() {
        if (prefs == null) {
            return;
        }
        try {
            prefs.edit().putString(KEY_ENTRIES, GSON.toJson(new ArrayList<>(ENTRIES))).apply();
        } catch (Exception ignored) {
        }
    }
}
