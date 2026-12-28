package eu.frigo.dispensa.sync.core.policy;

/**
 * Retention policy controlling remote change log growth by both age and per-file size.
 */
public class LogRetentionPolicy {
    public static final int DEFAULT_MAX_AGE_DAYS = 90;
    public static final long DEFAULT_MAX_FILE_BYTES = 512L * 1024L; // 512 KB

    public final int maxAgeDays;
    public final long maxFileBytes;

    public LogRetentionPolicy(int maxAgeDays, long maxFileBytes) {
        this.maxAgeDays = maxAgeDays > 0 ? maxAgeDays : DEFAULT_MAX_AGE_DAYS;
        this.maxFileBytes = maxFileBytes > 0 ? maxFileBytes : DEFAULT_MAX_FILE_BYTES;
    }

    public static LogRetentionPolicy defaults() {
        return new LogRetentionPolicy(DEFAULT_MAX_AGE_DAYS, DEFAULT_MAX_FILE_BYTES);
    }

    public static LogRetentionPolicy fromStrings(String maxAgeDaysStr, String maxFileBytesStr) {
        int days = DEFAULT_MAX_AGE_DAYS;
        long bytes = DEFAULT_MAX_FILE_BYTES;
        if (maxAgeDaysStr != null && !maxAgeDaysStr.trim().isEmpty()) {
            try {
                days = Integer.parseInt(maxAgeDaysStr.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        if (maxFileBytesStr != null && !maxFileBytesStr.trim().isEmpty()) {
            try {
                bytes = Long.parseLong(maxFileBytesStr.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return new LogRetentionPolicy(days, bytes);
    }
}
