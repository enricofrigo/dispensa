package eu.frigo.dispensa.sync.gdrive.worker;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import eu.frigo.dispensa.sync.core.engine.FolderSyncEngine;
import eu.frigo.dispensa.sync.core.engine.RemoteStructureNotFoundException;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.policy.SyncPolicy;
import eu.frigo.dispensa.sync.core.provider.SyncProvider;
import eu.frigo.dispensa.sync.gdrive.GDriveSyncProvider;

public class GDriveSyncWorker extends Worker {
    private static final String TAG = "GDriveSyncWorker";

    public GDriveSyncWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        Log.d(TAG, "GDriveSyncWorker iniziato.");

        SyncProvider provider = null;
        try {
            provider = SyncManager.getInstance().getOrInitProvider(getApplicationContext()).blockingGet();
        } catch (Exception e) {
            Log.e(TAG, "Failed to init provider in worker", e);
        }

        if (provider instanceof GDriveSyncProvider) {
            GDriveSyncProvider gdriveProvider = (GDriveSyncProvider) provider;
            return runEngines(gdriveProvider.getEngines(getApplicationContext()));
        }

        return Result.success();
    }

    static Result runEngines(java.util.List<FolderSyncEngine> engines) {
        boolean hasTransientError = false;
        for (FolderSyncEngine engine : engines) {
            try {
                engine.performSync(new SyncPolicy() {
                    @Override public boolean canSyncNow() { return true; }
                    @Override public long getRetryIntervalMillis() { return 0; }
                }).blockingAwait();
            } catch (Exception e) {
                if (RemoteStructureNotFoundException.isOrCausedBy(e)) {
                    Log.w(TAG, "Struttura remota mancante o eliminata per dispensaId=" + engine.getDispensaId()
                            + " (skip senza retry)", e);
                } else {
                    Log.e(TAG, "Errore durante il sync GDrive per dispensaId=" + engine.getDispensaId(), e);
                    hasTransientError = true;
                }
            }
        }
        if (hasTransientError) {
            return Result.retry();
        }
        Log.d(TAG, "GDriveSyncWorker completato con successo.");
        return Result.success();
    }
}
