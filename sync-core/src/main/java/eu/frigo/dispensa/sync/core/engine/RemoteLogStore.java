package eu.frigo.dispensa.sync.core.engine;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import eu.frigo.dispensa.sync.core.model.PantryEvent;
import eu.frigo.dispensa.sync.core.model.PantryLogEntry;
import eu.frigo.dispensa.sync.core.policy.LogRetentionPolicy;
import eu.frigo.dispensa.sync.core.store.SharedFolderStore;

/**
 * Manages append-only per-device monthly JSON Lines change logs under {@code <pantryPath>/logs/}.
 * Each device writes exclusively to its own monthly file ({@code log_YYYY-MM_<deviceId>.jsonl}),
 * avoiding ETag write contention across concurrent devices.
 */
public class RemoteLogStore {
    private static final String LOG_FILE_PREFIX = "log_";
    private static final String LOG_FILE_SUFFIX = ".jsonl";
    private static final long MILLIS_PER_DAY = 86_400_000L;

    private final SharedFolderStore store;
    private final String logsFolderPath;
    private final Gson gson = new Gson();

    public RemoteLogStore(SharedFolderStore store, String pantryPath) {
        this.store = store;
        String base = (pantryPath == null || pantryPath.isEmpty())
                ? ""
                : (pantryPath.endsWith("/") ? pantryPath : pantryPath + "/");
        this.logsFolderPath = base + SyncManager.DEFAULT_LOGS_FOLDER;
    }

    public String getLogsFolderPath() {
        return logsFolderPath;
    }

    public static PantryLogEntry fromEvent(PantryEvent event, String deviceName) {
        if (event == null) {
            return null;
        }
        Map<String, Object> payload = event.payload;
        String entityName = extractString(payload, "productName", "product_name", "name", "itemName", "item_name");
        Map<String, Object> meta = new HashMap<>();
        copyIfPresent(payload, meta, "qty", "quantity");
        copyIfPresent(payload, meta, "remaining_pct", "remainingPercentage", "remaining_percentage");
        copyIfPresent(payload, meta, "location", "storageLocation", "storage_location");
        copyIfPresent(payload, meta, "barcode", "barcode");
        copyIfPresent(payload, meta, "opened_date", "openedDate", "opened_date");

        String safeDeviceName = (deviceName != null && !deviceName.trim().isEmpty())
                ? deviceName.trim()
                : "Android Device";
        return new PantryLogEntry(
                event.eventId,
                event.deviceId,
                safeDeviceName,
                event.timestamp > 0 ? event.timestamp : System.currentTimeMillis(),
                event.action,
                entityName,
                meta
        );
    }

    public static PantryLogEntry fromOutboxItem(PantryOutboxItem item, String deviceId, String deviceName) {
        if (item == null) {
            return null;
        }
        Gson localGson = new Gson();
        PantryEvent event = new PantryEvent();
        event.eventId = item.syncId;
        event.deviceId = deviceId;
        event.timestamp = item.timestamp;
        event.action = item.dataType;
        try {
            //noinspection unchecked
            event.payload = localGson.fromJson(item.payloadJson, Map.class);
        } catch (Exception ignored) {
            event.payload = null;
        }
        PantryLogEntry entry = fromEvent(event, deviceName);
        if (entry != null) {
            entry.pending = true;
        }
        return entry;
    }

    /**
     * Appends log entries to this device's monthly JSONL file(s), trimming oldest lines
     * if the resulting file exceeds {@code policy.maxFileBytes}.
     */
    public void appendEntries(String deviceId, List<PantryLogEntry> entries, LogRetentionPolicy policy) throws IOException {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        LogRetentionPolicy effectivePolicy = policy != null ? policy : LogRetentionPolicy.defaults();
        String safeDeviceId = sanitizeId(deviceId);

        store.ensureFolder(logsFolderPath).blockingAwait();

        Map<String, List<PantryLogEntry>> byMonth = new LinkedHashMap<>();
        for (PantryLogEntry entry : entries) {
            if (entry == null) continue;
            String monthKey = formatYearMonthUtc(entry.timestamp > 0 ? entry.timestamp : System.currentTimeMillis());
            byMonth.computeIfAbsent(monthKey, k -> new ArrayList<>()).add(entry);
        }

        for (Map.Entry<String, List<PantryLogEntry>> bucket : byMonth.entrySet()) {
            String fileName = LOG_FILE_PREFIX + bucket.getKey() + "_" + safeDeviceId + LOG_FILE_SUFFIX;
            String fullPath = logsFolderPath + fileName;

            List<String> lines = new ArrayList<>();
            byte[] existing = readIfExists(fullPath);
            if (existing != null && existing.length > 0) {
                String existingText = new String(existing, StandardCharsets.UTF_8);
                for (String line : existingText.split("\\r?\\n")) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty()) {
                        lines.add(trimmed);
                    }
                }
            }

            for (PantryLogEntry entry : bucket.getValue()) {
                lines.add(gson.toJson(entry));
            }

            byte[] output = trimLinesToMaxBytes(lines, effectivePolicy.maxFileBytes);
            store.writeAtomic(fullPath, output, null).blockingAwait();
        }
    }

    /**
     * Deletes remote log files whose month ended strictly before {@code nowMs - maxAgeDays}.
     * Returns the number of deleted files.
     */
    public int cleanupExpiredLogs(long nowMs, LogRetentionPolicy policy) {
        LogRetentionPolicy effectivePolicy = policy != null ? policy : LogRetentionPolicy.defaults();
        List<String> files = listLogFilesSafely();
        if (files.isEmpty()) {
            return 0;
        }

        long cutoffMs = nowMs - (effectivePolicy.maxAgeDays * MILLIS_PER_DAY);
        int deleted = 0;
        for (String file : files) {
            String baseName = extractBaseName(file);
            if (!isLogFile(baseName)) {
                continue;
            }
            Long monthEndMs = parseMonthEndMillisUtc(baseName);
            if (monthEndMs != null && monthEndMs < cutoffMs) {
                try {
                    store.deleteFile(logsFolderPath + baseName).blockingAwait();
                    deleted++;
                } catch (Exception ignored) {
                }
            }
        }
        return deleted;
    }

    /**
     * Loads and merges remote log entries from all devices within {@code policy.maxAgeDays},
     * deduplicated by {@code eventId} and sorted newest-first.
     */
    public List<PantryLogEntry> loadEntries(long nowMs, LogRetentionPolicy policy) {
        LogRetentionPolicy effectivePolicy = policy != null ? policy : LogRetentionPolicy.defaults();
        List<String> files = listLogFilesSafely();
        if (files.isEmpty()) {
            return new ArrayList<>();
        }

        long cutoffMs = nowMs - (effectivePolicy.maxAgeDays * MILLIS_PER_DAY);
        Set<String> seenEventIds = new HashSet<>();
        List<PantryLogEntry> result = new ArrayList<>();

        for (String file : files) {
            String baseName = extractBaseName(file);
            if (!isLogFile(baseName)) {
                continue;
            }
            Long monthEndMs = parseMonthEndMillisUtc(baseName);
            if (monthEndMs != null && monthEndMs < cutoffMs) {
                continue;
            }
            byte[] data;
            try {
                data = readIfExists(logsFolderPath + baseName);
            } catch (Exception e) {
                continue;
            }
            if (data == null || data.length == 0) {
                continue;
            }
            String content = new String(data, StandardCharsets.UTF_8);
            for (String line : content.split("\\r?\\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                try {
                    PantryLogEntry entry = gson.fromJson(trimmed, PantryLogEntry.class);
                    if (entry == null) continue;
                    if (entry.timestamp > 0 && entry.timestamp < cutoffMs) continue;
                    if (entry.eventId != null && !entry.eventId.trim().isEmpty()) {
                        if (!seenEventIds.add(entry.eventId)) {
                            continue;
                        }
                    }
                    result.add(entry);
                } catch (JsonSyntaxException ignored) {
                    // Skip corrupted/truncated lines safely
                }
            }
        }

        result.sort(Comparator.comparingLong((PantryLogEntry e) -> e.timestamp).reversed());
        return result;
    }

    static byte[] trimLinesToMaxBytes(List<String> lines, long maxFileBytes) {
        if (lines == null || lines.isEmpty()) {
            return new byte[0];
        }
        if (maxFileBytes <= 0) {
            return String.join("\n", lines).concat("\n").getBytes(StandardCharsets.UTF_8);
        }

        // Keep as many trailing (newest) complete lines as fit within maxFileBytes.
        long totalBytes = 0;
        int startIndex = lines.size();
        for (int i = lines.size() - 1; i >= 0; i--) {
            String line = lines.get(i);
            long lineBytes = line.getBytes(StandardCharsets.UTF_8).length + 1L; // + '\n'
            if (totalBytes + lineBytes > maxFileBytes) {
                break;
            }
            totalBytes += lineBytes;
            startIndex = i;
        }

        if (startIndex >= lines.size()) {
            // Even the newest single line exceeds maxFileBytes: keep it only if file cap allows nothing smaller,
            // so we don't silently discard the latest event.
            return (lines.get(lines.size() - 1) + "\n").getBytes(StandardCharsets.UTF_8);
        }

        StringBuilder sb = new StringBuilder();
        for (int i = startIndex; i < lines.size(); i++) {
            sb.append(lines.get(i)).append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private byte[] readIfExists(String fullPath) throws IOException {
        try {
            return store.read(fullPath).blockingGet();
        } catch (RuntimeException e) {
            if (isFileNotFound(e)) {
                return null;
            }
            if (e.getCause() instanceof IOException) {
                throw (IOException) e.getCause();
            }
            throw new IOException("Failed to read log file: " + fullPath, e);
        }
    }

    private List<String> listLogFilesSafely() {
        try {
            List<String> files = store.listFiles(logsFolderPath).blockingGet();
            return files != null ? files : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private static boolean isFileNotFound(Throwable t) {
        Throwable curr = t;
        while (curr != null) {
            if (curr instanceof FileNotFoundException) {
                return true;
            }
            String msg = curr.getMessage();
            if (msg != null && (msg.contains("404") || msg.toLowerCase(Locale.ROOT).contains("not found"))) {
                return true;
            }
            curr = curr.getCause();
        }
        return false;
    }

    private static boolean isLogFile(String baseName) {
        return baseName != null
                && baseName.startsWith(LOG_FILE_PREFIX)
                && baseName.endsWith(LOG_FILE_SUFFIX);
    }

    private static String extractBaseName(String pathOrName) {
        if (pathOrName == null) return null;
        int slash = pathOrName.lastIndexOf('/');
        return slash >= 0 ? pathOrName.substring(slash + 1) : pathOrName;
    }

    private static String sanitizeId(String deviceId) {
        if (deviceId == null || deviceId.trim().isEmpty()) {
            return "unknown";
        }
        return deviceId.trim().replaceAll("[^a-zA-Z0-9_-]", "");
    }

    static String formatYearMonthUtc(long timestampMs) {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.setTimeInMillis(timestampMs);
        int year = cal.get(Calendar.YEAR);
        int month = cal.get(Calendar.MONTH) + 1;
        return String.format(Locale.ROOT, "%04d-%02d", year, month);
    }

    /**
     * Parses the {@code YYYY-MM} prefix of {@code log_YYYY-MM_<deviceId>.jsonl} and returns the
     * epoch millisecond at the very end of that UTC month (inclusive).
     */
    static Long parseMonthEndMillisUtc(String baseName) {
        if (!isLogFile(baseName)) {
            return null;
        }
        int start = LOG_FILE_PREFIX.length();
        if (baseName.length() < start + 7) {
            return null;
        }
        String ym = baseName.substring(start, start + 7);
        if (ym.charAt(4) != '-') {
            return null;
        }
        try {
            int year = Integer.parseInt(ym.substring(0, 4));
            int month = Integer.parseInt(ym.substring(5, 7));
            if (month < 1 || month > 12) {
                return null;
            }
            Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            cal.clear();
            cal.set(year, month - 1, 1, 0, 0, 0);
            cal.add(Calendar.MONTH, 1);
            return cal.getTimeInMillis() - 1L;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String extractString(Map<String, Object> payload, String... keys) {
        if (payload == null) return null;
        for (String key : keys) {
            Object val = payload.get(key);
            if (val != null) {
                String s = String.valueOf(val).trim();
                if (!s.isEmpty()) {
                    return s;
                }
            }
        }
        return null;
    }

    private static void copyIfPresent(Map<String, Object> source, Map<String, Object> target, String targetKey, String... sourceKeys) {
        if (source == null) return;
        for (String key : sourceKeys) {
            if (source.containsKey(key) && source.get(key) != null) {
                target.put(targetKey, source.get(key));
                return;
            }
        }
    }
}
