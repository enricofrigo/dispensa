package eu.frigo.dispensa.sync.gdrive.store;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.IOException;

import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.model.PantryManifest;
import eu.frigo.dispensa.sync.core.pairing.RemoteManifestValidator;
import eu.frigo.dispensa.sync.gdrive.client.GDriveClient;
import eu.frigo.dispensa.sync.gdrive.client.GDriveTokenProvider;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

/**
 * Test di non-regressione per il Punto 2 della GitHub Issue #76 ("Incompatibilità Versione" su Google Drive).
 * Verifica che RemoteManifestValidator distingua chiaramente:
 * - cartella inaccessibile / cestinata -> FOLDER_INACCESSIBLE_OR_DELETED
 * - manifest.json assente -> MANIFEST_NOT_FOUND
 * - versione manifest realmente incompatibile -> VERSION_MISMATCH
 * - manifest valido v3 -> COMPATIBLE
 */
@RunWith(RobolectricTestRunner.class)
public class Issue76GDriveVersionMismatchReproductionTest {

    private MockWebServer server;
    private final Gson gson = new Gson();
    private volatile boolean guestCanSeeManifest = true;
    private volatile boolean folderAccessible = true;
    private volatile boolean folderTrashed = false;
    private volatile int remoteManifestVersion = SyncManager.CURRENT_SYNC_VERSION;

    @Before
    public void setUp() throws IOException {
        server = new MockWebServer();
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                if (path.startsWith("/drive/v3/files/manifest-file-id") && path.contains("alt=media")) {
                    PantryManifest manifest = new PantryManifest();
                    manifest.version = remoteManifestVersion;
                    manifest.pantryName = "Dispensa Casa";
                    manifest.createdByDevice = "owner-device";
                    return new MockResponse()
                            .setResponseCode(200)
                            .setBody(gson.toJson(manifest));
                }
                if (path.startsWith("/drive/v3/files/shared-folder-id")) {
                    if (!folderAccessible) {
                        return new MockResponse().setResponseCode(404);
                    }
                    JsonObject folder = new JsonObject();
                    folder.addProperty("id", "shared-folder-id");
                    folder.addProperty("name", "pantry-casa-sync");
                    folder.addProperty("mimeType", GDriveClient.FOLDER_MIME_TYPE);
                    folder.addProperty("trashed", folderTrashed);
                    return new MockResponse().setResponseCode(200).setBody(gson.toJson(folder));
                }
                if (path.startsWith("/drive/v3/files") && "GET".equals(request.getMethod())) {
                    JsonObject res = new JsonObject();
                    JsonArray files = new JsonArray();
                    if (guestCanSeeManifest && path.contains("manifest.json")) {
                        JsonObject f = new JsonObject();
                        f.addProperty("id", "manifest-file-id");
                        f.addProperty("name", "manifest.json");
                        f.addProperty("mimeType", "application/json");
                        files.add(f);
                    }
                    res.add("files", files);
                    return new MockResponse().setResponseCode(200).setBody(gson.toJson(res));
                }
                return new MockResponse().setResponseCode(404);
            }
        });
        server.start();
    }

    @After
    public void tearDown() throws IOException {
        if (server != null) {
            server.shutdown();
        }
    }

    private GDriveFolderStore createGuestStore() {
        String apiUrl = server.url("/drive/v3/").toString();
        String uploadUrl = server.url("/upload/drive/v3/").toString();
        GDriveTokenProvider fakeTokenProvider = new GDriveTokenProvider() {
            @Override public String getAccessToken() { return "fake-token"; }
            @Override public void invalidateToken(String token) {}
        };
        GDriveClient client = new GDriveClient(fakeTokenProvider, apiUrl, uploadUrl);
        return new GDriveFolderStore(client, "shared-folder-id");
    }

    @Test
    public void inaccessibleOrMissingManifestOnGDriveMustNotReportVersionMismatch() {
        GDriveFolderStore guestStore = createGuestStore();

        // 1. Primo accoppiamento (manifest visibile, version == 3) -> COMPATIBLE
        guestCanSeeManifest = true;
        folderAccessible = true;
        folderTrashed = false;
        remoteManifestVersion = SyncManager.CURRENT_SYNC_VERSION;
        RemoteManifestValidator.Result ok = RemoteManifestValidator.validate(guestStore, "");
        Assert.assertEquals(RemoteManifestValidator.Status.COMPATIBLE, ok.status);
        Assert.assertNotNull(ok.manifest);

        // 2. Cartella non accessibile (es. permesso non visibile / account errato) -> FOLDER_INACCESSIBLE_OR_DELETED
        guestCanSeeManifest = false;
        folderAccessible = false;
        RemoteManifestValidator.Result noAccess = RemoteManifestValidator.validate(guestStore, "");
        Assert.assertEquals(
                "Cartella non accessibile non deve produrre VERSION_MISMATCH",
                RemoteManifestValidator.Status.FOLDER_INACCESSIBLE_OR_DELETED,
                noAccess.status
        );

        // 3. Cartella nel cestino -> FOLDER_INACCESSIBLE_OR_DELETED
        folderAccessible = true;
        folderTrashed = true;
        RemoteManifestValidator.Result trashed = RemoteManifestValidator.validate(guestStore, "");
        Assert.assertEquals(
                "Cartella cestinata non deve produrre VERSION_MISMATCH",
                RemoteManifestValidator.Status.FOLDER_INACCESSIBLE_OR_DELETED,
                trashed.status
        );

        // 4. Cartella accessibile ma manifest.json mancante -> MANIFEST_NOT_FOUND
        folderAccessible = true;
        folderTrashed = false;
        RemoteManifestValidator.Result missingManifest = RemoteManifestValidator.validate(guestStore, "");
        Assert.assertEquals(
                "Manifest assente non deve produrre VERSION_MISMATCH",
                RemoteManifestValidator.Status.MANIFEST_NOT_FOUND,
                missingManifest.status
        );

        // 5. Manifest realmente incompatibile (version != CURRENT_SYNC_VERSION) -> VERSION_MISMATCH
        guestCanSeeManifest = true;
        remoteManifestVersion = SyncManager.CURRENT_SYNC_VERSION + 1;
        RemoteManifestValidator.Result mismatch = RemoteManifestValidator.validate(guestStore, "");
        Assert.assertEquals(RemoteManifestValidator.Status.VERSION_MISMATCH, mismatch.status);
        Assert.assertEquals(SyncManager.CURRENT_SYNC_VERSION + 1, mismatch.remoteVersion);
    }
}
