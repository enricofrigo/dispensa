package eu.frigo.dispensa.sync.webdav.store;

import android.app.Application;

import androidx.test.core.app.ApplicationProvider;

import com.google.gson.Gson;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import eu.frigo.dispensa.sync.core.engine.FolderSyncEngine;
import eu.frigo.dispensa.sync.core.engine.PantryDataBridge;
import eu.frigo.dispensa.sync.core.engine.PantryOutboxItem;
import eu.frigo.dispensa.sync.core.engine.RemoteStructureNotFoundException;
import eu.frigo.dispensa.sync.core.engine.SyncDiagnosticLog;
import eu.frigo.dispensa.sync.core.engine.SyncHttpException;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.model.PantryManifest;
import eu.frigo.dispensa.sync.core.policy.SyncPolicy;
import eu.frigo.dispensa.sync.core.store.SyncCursorStore;
import eu.frigo.dispensa.sync.webdav.client.WebDavClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;

/**
 * End-to-end tests exercising the real WebDAV HTTP stack
 * (MockWebServer -> WebDavClient -> WebDavFolderStore -> FolderSyncEngine -> SyncDiagnosticLog)
 * for HTTP error codes, retries, concurrency conflicts, and diagnostic logging.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class WebDavErrorHandlingE2ETest {

    private static final String PANTRY_PATH = "Dispensa/pantry-e2e-err/";
    private static final SyncPolicy FORCE_POLICY = new SyncPolicy() {
        @Override public boolean canSyncNow() { return true; }
        @Override public long getRetryIntervalMillis() { return 0; }
    };

    private MockWebServer server;
    private Map<String, byte[]> files;
    private Set<String> folders;
    private final Gson gson = new Gson();
    private TestBridge bridge;
    private SimpleCursorStore cursorStore;

    private static class SimpleCursorStore implements SyncCursorStore {
        private long lastSync = 0L;
        @Override public long getLastSyncTimestamp() { return lastSync; }
        @Override public void updateLastSyncTimestamp(long timestamp) { this.lastSync = timestamp; }
        @Override public void clear() { this.lastSync = 0L; }
    }

    private static class TestBridge implements PantryDataBridge {
        boolean isOwner = true;
        final List<PantryOutboxItem> outbox = new ArrayList<>();
        String snapshotJson = "{\"products\":[]}";

        @Override public List<PantryOutboxItem> getPendingOutboxEvents(int dispensaId) {
            return new ArrayList<>(outbox);
        }
        @Override public void markEventsAsSynced(List<String> syncIds) {
            outbox.removeIf(i -> syncIds.contains(i.syncId));
        }
        @Override public String createSnapshotJson(int dispensaId) { return snapshotJson; }
        @Override public void applySnapshotJson(String json, int dispensaId) { this.snapshotJson = json; }
        @Override public void applyEvent(String action, String payloadJson, long eventTimestamp, int dispensaId) {}
        @Override public String getPantryName(int dispensaId) { return "Dispensa E2E"; }
        @Override public boolean isPantryOwner(int dispensaId, String currentDeviceId) { return isOwner; }
    }

    @Before
    public void setUp() throws IOException {
        files = new ConcurrentHashMap<>();
        folders = ConcurrentHashMap.newKeySet();
        bridge = new TestBridge();
        cursorStore = new SimpleCursorStore();

        SyncDiagnosticLog.resetForTesting();
        SyncDiagnosticLog.init(ApplicationProvider.getApplicationContext());
        SyncDiagnosticLog.clear();

        server = new MockWebServer();
        server.start();
    }

    @After
    public void tearDown() throws IOException {
        if (server != null) {
            server.shutdown();
        }
        SyncDiagnosticLog.clear();
        SyncDiagnosticLog.resetForTesting();
    }

    private FolderSyncEngine createEngine(String deviceId, boolean isOwner) {
        bridge.isOwner = isOwner;
        WebDavClient client = new WebDavClient(server.url("/").toString(), "alice", "secret-pass");
        WebDavFolderStore store = new WebDavFolderStore(client);
        return new FolderSyncEngine(store, bridge, cursorStore, deviceId, "Pixel E2E", PANTRY_PATH, 1);
    }

    private void seedValidRemoteStructure(String ownerDeviceId, String etag) {
        folders.add(PANTRY_PATH);
        folders.add(PANTRY_PATH + SyncManager.DEFAULT_DEVICES_FOLDER);
        folders.add(PANTRY_PATH + SyncManager.DEFAULT_EVENTS_FOLDER);
        folders.add(PANTRY_PATH + SyncManager.DEFAULT_SNAPSHOTS_FOLDER);

        PantryManifest manifest = new PantryManifest();
        manifest.version = SyncManager.CURRENT_SYNC_VERSION;
        manifest.pantryName = "Dispensa E2E";
        manifest.createdByDevice = ownerDeviceId;
        manifest.createdAt = 1000L;
        manifest.latestSnapshotId = "snap_1000.json";
        manifest.provider = "webdav";

        files.put(PANTRY_PATH + SyncManager.MANIFEST_JSON, gson.toJson(manifest).getBytes(StandardCharsets.UTF_8));
        files.put(PANTRY_PATH + SyncManager.DEFAULT_SNAPSHOTS_FOLDER + "snap_1000.json",
                "{\"products\":[]}".getBytes(StandardCharsets.UTF_8));
    }

    private MockResponse handleStandardRequest(RecordedRequest request, String path, String etag) {
        String method = request.getMethod();
        if ("PROPFIND".equals(method)) {
            String folderPath = path.endsWith("/") ? path : path + "/";
            if (path.isEmpty() || folders.contains(folderPath) || files.containsKey(path)) {
                return new MockResponse().setResponseCode(207)
                        .setBody("<d:multistatus><d:response><d:href>/" + folderPath
                                + "</d:href><d:propstat><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response></d:multistatus>");
            }
            return new MockResponse().setResponseCode(404);
        }
        if ("HEAD".equals(method)) {
            return files.containsKey(path) ? new MockResponse().setResponseCode(200) : new MockResponse().setResponseCode(404);
        }
        if ("GET".equals(method)) {
            byte[] data = files.get(path);
            if (data == null) return new MockResponse().setResponseCode(404);
            MockResponse resp = new MockResponse().setResponseCode(200).setBody(new Buffer().write(data));
            if (etag != null && path.endsWith("manifest.json")) {
                resp.setHeader("ETag", etag);
            }
            return resp;
        }
        if ("PUT".equals(method)) {
            files.put(path, request.getBody().readByteArray());
            return new MockResponse().setResponseCode(200).setHeader("ETag", "\"new-etag\"");
        }
        if ("MKCOL".equals(method)) {
            folders.add(path.endsWith("/") ? path : path + "/");
            return new MockResponse().setResponseCode(201);
        }
        return new MockResponse().setResponseCode(400);
    }

    @Test
    public void testHttp401UnauthorizedStopsOnFirstRequest() {
        AtomicInteger totalRequests = new AtomicInteger(0);
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                totalRequests.incrementAndGet();
                return new MockResponse().setResponseCode(401).setBody("Unauthorized");
            }
        });

        FolderSyncEngine engine = createEngine("dev-401", true);
        try {
            engine.performSync(FORCE_POLICY).blockingAwait();
            Assert.fail("Expected SyncHttpException 401");
        } catch (RuntimeException expected) {
            SyncHttpException httpEx = SyncHttpException.findInCauseChain(expected);
            Assert.assertNotNull("Expected SyncHttpException in cause chain", httpEx);
            Assert.assertEquals(401, httpEx.getStatusCode());
            Assert.assertTrue(httpEx.isNonRetryable());
        }

        Assert.assertEquals("401 must fail immediately after availability check", 1, totalRequests.get());
    }

    @Test
    public void testHttp403ForbiddenOnManifestGetDoesNotRetry() {
        AtomicInteger manifestGets = new AtomicInteger(0);
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                if (path.startsWith("/")) path = path.substring(1);
                if ("GET".equals(request.getMethod()) && path.endsWith("manifest.json")) {
                    manifestGets.incrementAndGet();
                    return new MockResponse().setResponseCode(403).setBody("Forbidden");
                }
                return handleStandardRequest(request, path, "\"v1\"");
            }
        });

        FolderSyncEngine engine = createEngine("dev-403", true);
        try {
            engine.performSync(FORCE_POLICY).blockingAwait();
            Assert.fail("Expected SyncHttpException 403");
        } catch (RuntimeException expected) {
            SyncHttpException httpEx = SyncHttpException.findInCauseChain(expected);
            Assert.assertNotNull(httpEx);
            Assert.assertEquals(403, httpEx.getStatusCode());
            Assert.assertTrue(httpEx.isNonRetryable());
        }

        Assert.assertEquals("GET manifest.json must be attempted exactly once on 403", 1, manifestGets.get());
    }

    @Test
    public void testHttp429TooManyRequestsOnManifestPutDoesNotRetry() {
        seedValidRemoteStructure("dev-429", "\"v1\"");
        bridge.outbox.add(new PantryOutboxItem("ev-429-1", "UPSERT_PRODUCT", "{\"name\":\"Latte\"}", 2000L));

        AtomicInteger manifestPuts = new AtomicInteger(0);
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                if (path.startsWith("/")) path = path.substring(1);
                if ("PUT".equals(request.getMethod()) && path.endsWith("manifest.json")) {
                    manifestPuts.incrementAndGet();
                    return new MockResponse().setResponseCode(429).setBody("Too Many Requests");
                }
                return handleStandardRequest(request, path, "\"v1\"");
            }
        });

        FolderSyncEngine engine = createEngine("dev-429", true);
        try {
            engine.performSync(FORCE_POLICY).blockingAwait();
            Assert.fail("Expected SyncHttpException 429");
        } catch (RuntimeException expected) {
            SyncHttpException httpEx = SyncHttpException.findInCauseChain(expected);
            Assert.assertNotNull(httpEx);
            Assert.assertEquals(429, httpEx.getStatusCode());
            Assert.assertTrue(httpEx.isNonRetryable());
        }

        Assert.assertEquals("PUT manifest.json must NOT retry on HTTP 429", 1, manifestPuts.get());
    }

    @Test
    public void testHttp500InternalServerErrorIsRetryable() {
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                if (path.startsWith("/")) path = path.substring(1);
                if ("GET".equals(request.getMethod()) && path.endsWith("manifest.json")) {
                    return new MockResponse().setResponseCode(500).setBody("Internal Server Error");
                }
                return handleStandardRequest(request, path, "\"v1\"");
            }
        });

        FolderSyncEngine engine = createEngine("dev-500", true);
        try {
            engine.performSync(FORCE_POLICY).blockingAwait();
            Assert.fail("Expected SyncHttpException 500");
        } catch (RuntimeException expected) {
            SyncHttpException httpEx = SyncHttpException.findInCauseChain(expected);
            Assert.assertNotNull(httpEx);
            Assert.assertEquals(500, httpEx.getStatusCode());
            Assert.assertFalse("HTTP 500 should remain retryable with backoff", httpEx.isNonRetryable());
            Assert.assertFalse(httpEx.isConflict());
        }
    }

    @Test
    public void testHttp412PreconditionFailedRetriesAndMergesManifest() {
        seedValidRemoteStructure("dev-412", "\"v1\"");
        bridge.outbox.add(new PantryOutboxItem("ev-412-1", "UPSERT_PRODUCT", "{\"name\":\"Pane\"}", 2500L));

        AtomicInteger manifestPuts = new AtomicInteger(0);
        final String[] currentEtag = new String[]{"\"v1\""};
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                if (path.startsWith("/")) path = path.substring(1);
                if ("PUT".equals(request.getMethod()) && path.endsWith("manifest.json")) {
                    int attempt = manifestPuts.incrementAndGet();
                    if (attempt == 1) {
                        Assert.assertEquals("\"v1\"", request.getHeader("If-Match"));
                        currentEtag[0] = "\"v2\"";
                        return new MockResponse().setResponseCode(412).setBody("Precondition Failed");
                    }
                    Assert.assertEquals("\"v2\"", request.getHeader("If-Match"));
                    files.put(path, request.getBody().readByteArray());
                    return new MockResponse().setResponseCode(200).setHeader("ETag", "\"v3\"");
                }
                return handleStandardRequest(request, path, currentEtag[0]);
            }
        });

        FolderSyncEngine engine = createEngine("dev-412", true);
        engine.performSync(FORCE_POLICY).blockingAwait();

        Assert.assertEquals("HTTP 412 must trigger optimistic retry on manifest PUT", 2, manifestPuts.get());
        Assert.assertTrue(bridge.outbox.isEmpty());
        // Diagnostic log should have recorded the 412 conflict retry
        String logDump = SyncDiagnosticLog.formatForExport(SyncDiagnosticLog.getEntries(), true, null);
        Assert.assertTrue("Diagnostic log should mention 412 conflict retry", logDump.contains("412"));
    }

    @Test
    public void testCorruptedManifestJsonFailsWithoutOverwritingRemote() {
        byte[] corrupted = "{not-valid-json".getBytes(StandardCharsets.UTF_8);
        files.put(PANTRY_PATH + SyncManager.MANIFEST_JSON, corrupted);
        folders.add(PANTRY_PATH);
        folders.add(PANTRY_PATH + SyncManager.DEFAULT_DEVICES_FOLDER);
        folders.add(PANTRY_PATH + SyncManager.DEFAULT_EVENTS_FOLDER);
        folders.add(PANTRY_PATH + SyncManager.DEFAULT_SNAPSHOTS_FOLDER);

        AtomicInteger manifestPuts = new AtomicInteger(0);
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                if (path.startsWith("/")) path = path.substring(1);
                if ("PUT".equals(request.getMethod()) && path.endsWith("manifest.json")) {
                    manifestPuts.incrementAndGet();
                }
                return handleStandardRequest(request, path, "\"v1\"");
            }
        });

        FolderSyncEngine engine = createEngine("dev-corrupt", true);
        try {
            engine.performSync(FORCE_POLICY).blockingAwait();
            Assert.fail("Expected IOException for corrupted manifest JSON");
        } catch (RuntimeException expected) {
            Assert.assertTrue(expected.getCause() instanceof IOException || expected.getMessage().contains("Corrupted"));
        }

        Assert.assertEquals("Corrupted manifest must never be overwritten", 0, manifestPuts.get());
    }

    @Test
    public void testGuestFailsWithRemoteStructureNotFoundWhenMissing() {
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                if (path.startsWith("/")) path = path.substring(1);
                return handleStandardRequest(request, path, null);
            }
        });

        FolderSyncEngine guestEngine = createEngine("guest-missing", false);
        try {
            guestEngine.performSync(FORCE_POLICY).blockingAwait();
            Assert.fail("Expected RemoteStructureNotFoundException for guest on missing structure");
        } catch (RuntimeException expected) {
            Assert.assertTrue(RemoteStructureNotFoundException.isOrCausedBy(expected));
        }
    }
}
