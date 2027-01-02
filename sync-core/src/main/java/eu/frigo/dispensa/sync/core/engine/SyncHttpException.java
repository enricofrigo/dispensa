package eu.frigo.dispensa.sync.core.engine;

import java.io.IOException;

/**
 * IOException carrying an HTTP status code from a remote sync store.
 * Allows the sync engine and WorkManager workers to distinguish concurrency
 * conflicts (412) from non-retryable auth/rate-limit errors (401, 403, 429).
 */
public class SyncHttpException extends IOException {
    private final int statusCode;

    public SyncHttpException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public boolean isConflict() {
        return statusCode == 412;
    }

    public boolean isNonRetryable() {
        return statusCode == 401 || statusCode == 403 || statusCode == 429;
    }

    public static SyncHttpException findInCauseChain(Throwable t) {
        Throwable curr = t;
        int depth = 0;
        while (curr != null && depth < 16) {
            if (curr instanceof SyncHttpException) {
                return (SyncHttpException) curr;
            }
            curr = curr.getCause();
            depth++;
        }
        return null;
    }

    public static boolean isNonRetryable(Throwable t) {
        SyncHttpException httpEx = findInCauseChain(t);
        return httpEx != null && httpEx.isNonRetryable();
    }

    public static boolean isConflict(Throwable t) {
        SyncHttpException httpEx = findInCauseChain(t);
        if (httpEx != null) {
            return httpEx.isConflict();
        }
        Throwable curr = t;
        int depth = 0;
        while (curr != null && depth < 16) {
            String msg = curr.getMessage();
            if (msg != null && (msg.contains("412") || msg.contains("Precondition Failed"))) {
                return true;
            }
            curr = curr.getCause();
            depth++;
        }
        return false;
    }
}
