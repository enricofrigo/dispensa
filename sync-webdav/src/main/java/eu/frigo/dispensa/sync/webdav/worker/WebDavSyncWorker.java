package eu.frigo.dispensa.sync.webdav.worker;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import eu.frigo.dispensa.sync.core.engine.RemoteStructureNotFoundException;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.policy.SyncPolicy;
import eu.frigo.dispensa.sync.core.provider.SyncProvider;
import eu.frigo.dispensa.sync.webdav.WebDavSyncProvider;

public class WebDavSyncWorker extends Worker {

    public WebDavSyncWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        Log.d("SyncFlow", "WebDavSyncWorker iniziato.");

        // Recupera il provider dal manager (che lo inizializza se necessario dalle preferenze)
        SyncProvider provider = null;
        try {
            provider = SyncManager.getInstance().getOrInitProvider(getApplicationContext()).blockingGet();
        } catch (Exception e) {
            Log.e("SyncFlow", "Failed to init provider in worker", e);
        }

        if (provider instanceof WebDavSyncProvider) {
            WebDavSyncProvider webDavProvider = (WebDavSyncProvider) provider;
            Log.d("SyncFlow", "Esecuzione SyncEngine tramite provider...");
            boolean hasTransientError = false;
            for (eu.frigo.dispensa.sync.webdav.WebDavSyncEngine engine : webDavProvider.getEngines(getApplicationContext())) {
                try {
                    engine.performSync(new SyncPolicy() {
                        @Override public boolean canSyncNow() { return true; }
                        @Override public long getRetryIntervalMillis() { return 0; }
                    }).blockingAwait();
                } catch (Exception e) {
                    if (RemoteStructureNotFoundException.isOrCausedBy(e)) {
                        Log.w("SyncFlow", "Struttura remota mancante o eliminata nel worker WebDAV (skip senza retry)", e);
                    } else {
                        Log.e("SyncFlow", "Errore durante il sync nel worker WebDAV", e);
                        hasTransientError = true;
                    }
                }
            }
            if (hasTransientError) {
                return Result.retry();
            }
            Log.d("SyncFlow", "WebDavSyncWorker completato con successo.");
            return Result.success();
        }

        Log.w("SyncFlow", "Nessun provider WebDAV configurato o abilitato. Abort.");
        return Result.success();
    }
}
