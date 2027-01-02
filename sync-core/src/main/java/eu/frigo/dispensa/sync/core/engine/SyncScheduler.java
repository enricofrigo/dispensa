package eu.frigo.dispensa.sync.core.engine;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.preference.PreferenceManager;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.ListenableWorker;

import java.util.concurrent.TimeUnit;

import eu.frigo.dispensa.sync.core.provider.SyncProvider;

public class SyncScheduler {
    public static final long DEFAULT_DEBOUNCE_MILLIS = 15_000L;
    public static final int DEFAULT_DEBOUNCE_SECONDS = 15;
    private static final int MAX_DEBOUNCE_SECONDS = 300;
    private static final long INITIAL_BACKOFF_SECONDS = 30L;

    public static long getConfiguredDebounceMillis(Context context) {
        if (context == null) {
            return DEFAULT_DEBOUNCE_MILLIS;
        }
        try {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            String raw = prefs.getString(SyncManager.KEY_SYNC_DEBOUNCE_SECONDS, String.valueOf(DEFAULT_DEBOUNCE_SECONDS));
            int seconds = Integer.parseInt(raw != null ? raw.trim() : String.valueOf(DEFAULT_DEBOUNCE_SECONDS));
            int clamped = Math.max(0, Math.min(MAX_DEBOUNCE_SECONDS, seconds));
            return clamped * 1000L;
        } catch (Exception ignored) {
            return DEFAULT_DEBOUNCE_MILLIS;
        }
    }

    public static void enqueueOneTimeSync(Context context) {
        enqueueSync(context, 0L);
    }

    public static void enqueueDebouncedSync(Context context, long delayMillis) {
        enqueueSync(context, Math.max(0L, delayMillis));
    }

    private static void enqueueSync(Context context, long delayMillis) {
        SyncManager.getInstance().getOrInitProvider(context)
                .subscribe(provider -> {
                    Class<? extends ListenableWorker> workerClass = provider.getWorkerClass();
                    if (workerClass == null) return;

                    OneTimeWorkRequest.Builder builder = new OneTimeWorkRequest.Builder(workerClass)
                            .setConstraints(new Constraints.Builder()
                                    .setRequiredNetworkType(NetworkType.CONNECTED)
                                    .build())
                            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, INITIAL_BACKOFF_SECONDS, TimeUnit.SECONDS)
                            .addTag("SYNC_WORKER");

                    if (delayMillis > 0L) {
                        builder.setInitialDelay(delayMillis, TimeUnit.MILLISECONDS);
                    }

                    WorkManager.getInstance(context).enqueueUniqueWork(
                            "SESSION_SYNC",
                            ExistingWorkPolicy.REPLACE,
                            builder.build()
                    );
                }, throwable -> {
                    // Log error or ignore if no provider available
                });
    }
}
