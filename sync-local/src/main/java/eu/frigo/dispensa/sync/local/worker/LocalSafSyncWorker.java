package eu.frigo.dispensa.sync.local.worker;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import eu.frigo.dispensa.sync.core.engine.FolderSyncEngine;
import eu.frigo.dispensa.sync.core.engine.RemoteStructureNotFoundException;
import eu.frigo.dispensa.sync.core.engine.SyncDiagnosticLog;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.policy.SyncPolicy;
import eu.frigo.dispensa.sync.core.provider.SyncProvider;
import eu.frigo.dispensa.sync.local.LocalSafSyncProvider;

public class LocalSafSyncWorker extends Worker {
    private static final String TAG = "LocalSafSync";

    public LocalSafSyncWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        SyncDiagnosticLog.init(getApplicationContext());
        Log.d(TAG, "LocalSafSyncWorker iniziato.");
        SyncDiagnosticLog.info(TAG, "Sync started");

        SyncProvider provider = null;
        try {
            provider = SyncManager.getInstance().getOrInitProvider(getApplicationContext()).blockingGet();
        } catch (Exception e) {
            Log.e(TAG, "Failed to init provider in worker", e);
            SyncDiagnosticLog.error(TAG, "Failed to initialize Local SAF provider", e);
        }

        if (provider instanceof LocalSafSyncProvider) {
            LocalSafSyncProvider safProvider = (LocalSafSyncProvider) provider;
            boolean hasTransientError = false;
            for (FolderSyncEngine engine : safProvider.getEngines(getApplicationContext())) {
                try {
                    engine.performSync(new SyncPolicy() {
                        @Override public boolean canSyncNow() { return true; }
                        @Override public long getRetryIntervalMillis() { return 0; }
                    }).blockingAwait();
                } catch (Exception e) {
                    if (RemoteStructureNotFoundException.isOrCausedBy(e)) {
                        Log.w(TAG, "Struttura remota mancante o eliminata per dispensaId=" + engine.getDispensaId()
                                + " (skip senza retry)", e);
                        SyncDiagnosticLog.warn(TAG, "Local SAF pantry folder missing (dispensaId=" + engine.getDispensaId() + ")", e);
                    } else {
                        Log.e(TAG, "Errore durante il sync SAF per dispensaId=" + engine.getDispensaId(), e);
                        SyncDiagnosticLog.error(TAG, "Local SAF sync failed (dispensaId=" + engine.getDispensaId() + ")", e);
                        hasTransientError = true;
                    }
                }
            }
            if (hasTransientError) {
                return Result.retry();
            }
            Log.d(TAG, "LocalSafSyncWorker completato con successo.");
            SyncDiagnosticLog.info(TAG, "Sync completed successfully");
            return Result.success();
        }

        return Result.success();
    }
}
