package eu.frigo.dispensa.sync.webdav.worker;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import eu.frigo.dispensa.sync.core.engine.RemoteStructureNotFoundException;
import eu.frigo.dispensa.sync.core.engine.SyncDiagnosticLog;
import eu.frigo.dispensa.sync.core.engine.SyncHttpException;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.policy.SyncPolicy;
import eu.frigo.dispensa.sync.core.provider.SyncProvider;
import eu.frigo.dispensa.sync.webdav.WebDavSyncProvider;

public class WebDavSyncWorker extends Worker {
    private static final String TAG = "WebDavSync";

    public WebDavSyncWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        SyncDiagnosticLog.init(getApplicationContext());
        Log.d("SyncFlow", "WebDavSyncWorker iniziato.");
        SyncDiagnosticLog.info(TAG, "Sync started");

        // Recupera il provider dal manager (che lo inizializza se necessario dalle preferenze)
        SyncProvider provider = null;
        try {
            provider = SyncManager.getInstance().getOrInitProvider(getApplicationContext()).blockingGet();
        } catch (Exception e) {
            Log.e("SyncFlow", "Failed to init provider in worker", e);
            SyncDiagnosticLog.error(TAG, "Failed to initialize WebDAV provider", e);
        }

        if (provider instanceof WebDavSyncProvider) {
            WebDavSyncProvider webDavProvider = (WebDavSyncProvider) provider;
            Log.d("SyncFlow", "Esecuzione SyncEngine tramite provider...");
            boolean hasTransientError = false;
            boolean hasNonRetryableError = false;
            for (eu.frigo.dispensa.sync.webdav.WebDavSyncEngine engine : webDavProvider.getEngines(getApplicationContext())) {
                try {
                    engine.performSync(new SyncPolicy() {
                        @Override public boolean canSyncNow() { return true; }
                        @Override public long getRetryIntervalMillis() { return 0; }
                    }).blockingAwait();
                } catch (Exception e) {
                    if (RemoteStructureNotFoundException.isOrCausedBy(e)) {
                        Log.w("SyncFlow", "Struttura remota mancante o eliminata nel worker WebDAV (skip senza retry)", e);
                        SyncDiagnosticLog.warn(TAG, "Remote pantry structure missing or deleted (no retry)", e);
                    } else if (SyncHttpException.isNonRetryable(e)) {
                        SyncHttpException httpEx = SyncHttpException.findInCauseChain(e);
                        int code = httpEx != null ? httpEx.getStatusCode() : -1;
                        Log.w("SyncFlow", "Errore WebDAV non ritentabile (HTTP " + code + "): skip retry per evitare blocchi del server", e);
                        SyncDiagnosticLog.error(TAG, "Non-retryable server error (HTTP " + code + "); automatic retry stopped", e);
                        hasNonRetryableError = true;
                    } else {
                        Log.e("SyncFlow", "Errore durante il sync nel worker WebDAV", e);
                        SyncDiagnosticLog.error(TAG, "Sync failed; will retry with backoff", e);
                        hasTransientError = true;
                    }
                }
            }
            if (hasTransientError) {
                return Result.retry();
            }
            if (hasNonRetryableError) {
                return Result.failure();
            }
            Log.d("SyncFlow", "WebDavSyncWorker completato con successo.");
            SyncDiagnosticLog.info(TAG, "Sync completed successfully");
            return Result.success();
        }

        Log.w("SyncFlow", "Nessun provider WebDAV configurato o abilitato. Abort.");
        SyncDiagnosticLog.warn(TAG, "No WebDAV provider configured or enabled");
        return Result.success();
    }
}
