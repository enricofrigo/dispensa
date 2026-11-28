package eu.frigo.dispensa.sync.webdav.store;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.UUID;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.sync.RoomPantryDataBridge;
import eu.frigo.dispensa.sync.core.engine.FolderSyncEngine;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.store.SharedFolderStore;
import eu.frigo.dispensa.sync.core.store.SyncCursorStoreImpl;
import eu.frigo.dispensa.sync.webdav.client.WebDavClient;

/**
 * Opt-in live integration test against a real WebDAV/Nextcloud share.
 * Runs only when -Pwebdav.live.test=true AND webdav-integration.properties exists.
 */
@RunWith(RobolectricTestRunner.class)
public class WebDavLiveIntegrationTest {

    private WebDavFolderStore store;
    private String testRootFolder;
    private AppDatabase db;

    @Before
    public void setup() throws IOException {
        boolean enabled = "true".equalsIgnoreCase(System.getProperty("webdav.live.test", "false"));
        Assume.assumeTrue("Skipping live WebDAV test (pass -Pwebdav.live.test=true to run)", enabled);

        String configPath = System.getProperty("webdav.live.config", "webdav-integration.properties");
        File configFile = new File(configPath);
        Assume.assumeTrue("Skipping live WebDAV test: config file not found at " + configPath, configFile.exists());

        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(configFile)) {
            props.load(fis);
        }

        String url = props.getProperty("webdav.url", "").trim();
        String user = props.getProperty("webdav.user", "").trim();
        String pass = props.getProperty("webdav.pass", "").trim();
        Assume.assumeFalse("Skipping live WebDAV test: webdav.url is empty", url.isEmpty());

        WebDavClient client = new WebDavClient(url, user, pass);
        store = new WebDavFolderStore(client);
        testRootFolder = "Dispensa/it-test-" + UUID.randomUUID() + "/";

        Context context = ApplicationProvider.getApplicationContext();
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
    }

    @After
    public void teardown() {
        if (store != null && testRootFolder != null) {
            try {
                store.deleteFolder(testRootFolder).blockingAwait();
                System.out.println("[WebDavLiveIT] Cleaned up remote test folder: " + testRootFolder);
            } catch (Exception e) {
                System.err.println("[WebDavLiveIT] Cleanup warning for " + testRootFolder + ": " + e.getMessage());
            }
        }
        if (db != null) {
            db.close();
        }
    }

    @Test
    public void testEnsureFolderNestedAndFastPath() {
        long t0 = System.currentTimeMillis();
        Assert.assertFalse("Fresh test folder should not exist yet", store.exists(testRootFolder).blockingGet());
        long tExistsFalse = System.currentTimeMillis() - t0;

        long t1 = System.currentTimeMillis();
        store.ensureFolder(testRootFolder + SyncManager.DEFAULT_EVENTS_FOLDER).blockingAwait();
        long tCreate = System.currentTimeMillis() - t1;

        Assert.assertTrue("Created folder must exist", store.exists(testRootFolder + SyncManager.DEFAULT_EVENTS_FOLDER).blockingGet());

        long t2 = System.currentTimeMillis();
        store.ensureFolder(testRootFolder + SyncManager.DEFAULT_EVENTS_FOLDER).blockingAwait();
        long tFastPath = System.currentTimeMillis() - t2;

        System.out.println("[WebDavLiveIT] ensureFolder timings: exists(false)=" + tExistsFalse
                + "ms, createNested=" + tCreate + "ms, fastPath=" + tFastPath + "ms");
    }

    @Test
    public void testEtagIfMatchAndConflict412() {
        store.ensureFolder(testRootFolder).blockingAwait();
        String manifestPath = testRootFolder + SyncManager.MANIFEST_JSON;

        byte[] v1 = "{\"version\":3,\"pantryName\":\"LiveIT-v1\"}".getBytes(StandardCharsets.UTF_8);
        store.writeAtomic(manifestPath, v1, null).blockingAwait();

        SharedFolderStore.FileContent meta = store.readWithMeta(manifestPath).blockingGet();
        Assert.assertNotNull("Manifest content must not be null", meta);
        Assert.assertArrayEquals(v1, meta.data);
        Assert.assertNotNull("Server should return an ETag header", meta.etag);
        System.out.println("[WebDavLiveIT] Received ETag=" + meta.etag);

        // Conditional PUT with valid ETag must succeed (no false 412 from gzip/weak ETag)
        byte[] v2 = "{\"version\":3,\"pantryName\":\"LiveIT-v2\"}".getBytes(StandardCharsets.UTF_8);
        store.writeAtomic(manifestPath, v2, meta.etag).blockingAwait();

        SharedFolderStore.FileContent meta2 = store.readWithMeta(manifestPath).blockingGet();
        Assert.assertArrayEquals(v2, meta2.data);

        // Conditional PUT with stale/wrong ETag must fail with 412 Precondition Failed
        byte[] v3 = "{\"version\":3,\"pantryName\":\"LiveIT-stale\"}".getBytes(StandardCharsets.UTF_8);
        try {
            store.writeAtomic(manifestPath, v3, "\"stale-etag-0000\"").blockingAwait();
            Assert.fail("Expected 412 Precondition Failed with stale ETag");
        } catch (RuntimeException expected) {
            Assert.assertTrue("Expected IOException cause", expected.getCause() instanceof IOException);
            Assert.assertTrue("Expected 412 message, got: " + expected.getCause().getMessage(),
                    expected.getCause().getMessage().contains("412"));
        }
    }

    @Test
    public void testWriteAtomicRecoversFrom409WhenParentMissing() {
        String deepFile = testRootFolder + "nested-409/sub/file.json";
        byte[] payload = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);

        store.writeAtomic(deepFile, payload, null).blockingAwait();

        byte[] readBack = store.read(deepFile).blockingGet();
        Assert.assertArrayEquals(payload, readBack);
    }

    @Test
    public void testFolderSyncEngineFullFlowAndTimings() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        Dispensa dispensa = new Dispensa("LiveTestDispensa", false);
        dispensa.remoteId = UUID.randomUUID().toString();
        dispensa.deviceOwnerId = "live-test-device";
        long dispId = db.dispensaDao().insert(dispensa);

        FolderSyncEngine engine = new FolderSyncEngine(
                store,
                new RoomPantryDataBridge(db),
                new SyncCursorStoreImpl(context, (int) dispId),
                "live-test-device",
                "LiveTestPhone",
                testRootFolder,
                (int) dispId
        );

        long tInitStart = System.currentTimeMillis();
        engine.initializeRemoteStructure().blockingAwait();
        long tInit = System.currentTimeMillis() - tInitStart;

        long tFirstSyncStart = System.currentTimeMillis();
        engine.sync().blockingAwait();
        long tFirstSync = System.currentTimeMillis() - tFirstSyncStart;

        long tIdleSyncStart = System.currentTimeMillis();
        engine.sync().blockingAwait();
        long tIdleSync = System.currentTimeMillis() - tIdleSyncStart;

        long tShareCompactStart = System.currentTimeMillis();
        engine.ensureCompactedForShare();
        long tShareCompact = System.currentTimeMillis() - tShareCompactStart;

        Assert.assertTrue("Remote structure must be complete", engine.isRemoteStructureComplete());
        System.out.println("[WebDavLiveIT] FolderSyncEngine timings: init=" + tInit
                + "ms, firstSync=" + tFirstSync
                + "ms, idleSync=" + tIdleSync
                + "ms, ensureCompactedForShare=" + tShareCompact + "ms");
    }
}
