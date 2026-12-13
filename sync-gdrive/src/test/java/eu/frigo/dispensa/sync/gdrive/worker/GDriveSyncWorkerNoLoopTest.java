package eu.frigo.dispensa.sync.gdrive.worker;

import androidx.work.ListenableWorker;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

import eu.frigo.dispensa.sync.core.engine.FolderSyncEngine;
import eu.frigo.dispensa.sync.core.engine.RemoteStructureNotFoundException;
import eu.frigo.dispensa.sync.core.policy.SyncPolicy;
import io.reactivex.rxjava3.core.Completable;

/**
 * Verifica che GDriveSyncWorker non entri in loop infinito di retry quando una dispensa guest
 * lancia RemoteStructureNotFoundException, continui a sincronizzare le altre dispense,
 * e faccia retry solo su errori transitori (es. IOException di rete).
 */
@RunWith(RobolectricTestRunner.class)
public class GDriveSyncWorkerNoLoopTest {

    @Test
    public void remoteStructureNotFoundDoesNotCauseRetryLoopAndDoesNotBlockOtherEngines() {
        AtomicBoolean healthyEngineSynced = new AtomicBoolean(false);

        FolderSyncEngine brokenGuestEngine = new FolderSyncEngine(null, null, null, "dev-guest", "Guest", "", 10) {
            @Override
            public Completable performSync(SyncPolicy policy) {
                return Completable.error(new RemoteStructureNotFoundException("", "Remote pantry structure is missing or deleted"));
            }
        };

        FolderSyncEngine healthyEngine = new FolderSyncEngine(null, null, null, "dev-guest", "Guest", "Dispensa/pantry-ok/", 20) {
            @Override
            public Completable performSync(SyncPolicy policy) {
                return Completable.fromAction(() -> healthyEngineSynced.set(true));
            }
        };

        ListenableWorker.Result result = GDriveSyncWorker.runEngines(Arrays.asList(brokenGuestEngine, healthyEngine));

        Assert.assertEquals("RemoteStructureNotFoundException non deve causare Result.retry()",
                ListenableWorker.Result.success(), result);
        Assert.assertTrue("Gli altri engine devono comunque essere sincronizzati", healthyEngineSynced.get());
    }

    @Test
    public void transientNetworkErrorStillTriggersRetryAfterRunningOtherEngines() {
        AtomicBoolean healthyEngineSynced = new AtomicBoolean(false);

        FolderSyncEngine networkErrorEngine = new FolderSyncEngine(null, null, null, "dev-guest", "Guest", "", 10) {
            @Override
            public Completable performSync(SyncPolicy policy) {
                return Completable.error(new IOException("Temporary network timeout"));
            }
        };

        FolderSyncEngine healthyEngine = new FolderSyncEngine(null, null, null, "dev-guest", "Guest", "Dispensa/pantry-ok/", 20) {
            @Override
            public Completable performSync(SyncPolicy policy) {
                return Completable.fromAction(() -> healthyEngineSynced.set(true));
            }
        };

        ListenableWorker.Result result = GDriveSyncWorker.runEngines(Arrays.asList(networkErrorEngine, healthyEngine));

        Assert.assertEquals("Errori transitori di rete devono comunque produrre Result.retry()",
                ListenableWorker.Result.retry(), result);
        Assert.assertTrue("Gli altri engine devono comunque essere sincronizzati", healthyEngineSynced.get());
    }
}
