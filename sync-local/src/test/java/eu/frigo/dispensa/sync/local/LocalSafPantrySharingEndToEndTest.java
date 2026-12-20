package eu.frigo.dispensa.sync.local;

import android.content.Context;

import androidx.documentfile.provider.DocumentFile;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.google.gson.Gson;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.sync.JoinedPantryConfig;
import eu.frigo.dispensa.data.sync.RoomPantryDataBridge;
import eu.frigo.dispensa.data.sync.SyncOutbox;
import eu.frigo.dispensa.sync.core.engine.FolderSyncEngine;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.model.PantryDevice;
import eu.frigo.dispensa.sync.core.pairing.OnboardingCoordinator;
import eu.frigo.dispensa.sync.core.pairing.PairingPayload;
import eu.frigo.dispensa.sync.core.pairing.PairingPayloadCodecImpl;
import eu.frigo.dispensa.sync.core.pairing.RemoteManifestValidator;
import eu.frigo.dispensa.sync.core.policy.SyncPolicy;
import eu.frigo.dispensa.sync.core.store.SyncCursorStore;
import eu.frigo.dispensa.sync.local.store.SafFolderStore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * End-to-end integration test for sharing and joining a pantry over a real local
 * filesystem folder backed by {@link SafFolderStore} and two independent Room databases.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LocalSafPantrySharingEndToEndTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private Context context;
    private AppDatabase dbOwner;
    private AppDatabase dbGuest;
    private File sharedFolder;
    private final Gson gson = new Gson();

    private static final SyncPolicy ALWAYS_SYNC = new SyncPolicy() {
        @Override
        public boolean canSyncNow() {
            return true;
        }

        @Override
        public long getRetryIntervalMillis() {
            return 0;
        }
    };

    private static final class InMemoryCursorStore implements SyncCursorStore {
        private long lastSync = 0L;

        @Override
        public long getLastSyncTimestamp() {
            return lastSync;
        }

        @Override
        public void updateLastSyncTimestamp(long timestamp) {
            this.lastSync = timestamp;
        }

        @Override
        public void clear() {
            this.lastSync = 0L;
        }
    }

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        sharedFolder = temporaryFolder.newFolder("real_shared_saf_folder");
        dbOwner = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        dbGuest = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
    }

    @After
    public void tearDown() {
        if (dbOwner != null) dbOwner.close();
        if (dbGuest != null) dbGuest.close();
    }

    @Test
    public void testRealLocalSafShareJoinAndBidirectionalSync() throws Exception {
        final String ownerDeviceId = "device-owner-a";
        final String guestDeviceId = "device-guest-b";
        final String remoteId = "local-e2e-" + UUID.randomUUID();
        final String pantryPath = SyncManager.getSyncPath(remoteId);

        // 1. Device A (Owner): create pantry and products in its own Room DB
        Dispensa ownerDispensa = new Dispensa("Dispensa Cucina", true);
        ownerDispensa.remoteId = remoteId;
        ownerDispensa.deviceOwnerId = ownerDeviceId;
        int ownerDispensaId = (int) dbOwner.dispensaDao().insert(ownerDispensa);
        ownerDispensa.id = ownerDispensaId;

        Product pasta = new Product();
        pasta.dispensaId = ownerDispensaId;
        pasta.setProductName("Pasta Integrale");
        pasta.setQuantity(2);
        pasta.syncUuid = UUID.randomUUID().toString();
        pasta.lastModified = System.currentTimeMillis();
        dbOwner.productDao().insert(pasta);

        Product latte = new Product();
        latte.dispensaId = ownerDispensaId;
        latte.setProductName("Latte Fresco");
        latte.setQuantity(1);
        latte.syncUuid = UUID.randomUUID().toString();
        latte.lastModified = System.currentTimeMillis();
        dbOwner.productDao().insert(latte);

        // 2. Device A shares pantry into the real local folder via SafFolderStore
        SafFolderStore ownerStore = new SafFolderStore(context, DocumentFile.fromFile(sharedFolder));
        FolderSyncEngine ownerEngine = new FolderSyncEngine(
                ownerStore,
                new RoomPantryDataBridge(dbOwner),
                new InMemoryCursorStore(),
                ownerDeviceId,
                "Pixel Owner",
                pantryPath,
                ownerDispensaId
        );

        ownerEngine.initializeRemoteStructure().blockingAwait();
        ownerEngine.performSync(ALWAYS_SYNC).blockingAwait();
        ownerEngine.ensureCompactedForShare();

        // Verify real files exist on disk
        File pantryDirOnDisk = new File(sharedFolder, pantryPath);
        assertTrue("Pantry directory should exist on disk", pantryDirOnDisk.isDirectory());
        assertTrue("manifest.json should exist on disk", new File(pantryDirOnDisk, SyncManager.MANIFEST_JSON).isFile());
        assertTrue("Owner device file should exist on disk",
                new File(new File(pantryDirOnDisk, SyncManager.DEFAULT_DEVICES_FOLDER), ownerDeviceId + ".json").isFile());

        // 3. Device A generates encrypted QR pairing payload with 6-char PIN
        PairingPayload outgoingPayload = LocalSafPairingHandler.createPayload(
                "Pixel Owner",
                remoteId,
                ownerDispensa.getName(),
                ownerDeviceId
        );
        outgoingPayload.version = SyncManager.CURRENT_SYNC_VERSION;
        String pairingPin = OnboardingCoordinator.generatePairingCode();
        String wireData = new PairingPayloadCodecImpl(pairingPin).encode(outgoingPayload);

        // 4. Device B (Guest): decrypts QR payload with PIN and validates real folder
        PairingPayload decodedPayload = new OnboardingCoordinator()
                .joinPantry(pairingPin, wireData)
                .blockingGet();

        LocalSafPairingHandler.LocalSafShareInfo shareInfo = LocalSafPairingHandler.parsePayload(decodedPayload);
        assertEquals(remoteId, shareInfo.remoteId);
        assertEquals("Dispensa Cucina", shareInfo.pantryName);
        assertEquals(ownerDeviceId, shareInfo.ownerDeviceId);
        assertFalse(decodedPayload.data.containsKey("url"));

        SafFolderStore guestStore = new SafFolderStore(context, DocumentFile.fromFile(sharedFolder));
        String guestPantryPath = SyncManager.getSyncPath(shareInfo.remoteId);

        RemoteManifestValidator.Result validation = RemoteManifestValidator.validate(guestStore, guestPantryPath);
        assertEquals(RemoteManifestValidator.Status.COMPATIBLE, validation.status);
        assertNotNull(validation.manifest);
        assertEquals(SyncManager.CURRENT_SYNC_VERSION, validation.manifest.version);
        assertEquals(ownerDeviceId, validation.manifest.createdByDevice);

        // Register Guest device on disk (same as SyncOnboardingActivity.validateAndRegisterLocalSafJoin)
        PantryDevice guestDevice = new PantryDevice(guestDeviceId, "LineageOS Guest");
        String guestDevicePath = guestPantryPath + SyncManager.DEFAULT_DEVICES_FOLDER + guestDeviceId + ".json";
        guestStore.writeAtomic(guestDevicePath, gson.toJson(guestDevice).getBytes(StandardCharsets.UTF_8), null).blockingAwait();
        assertTrue("Guest device file should exist on disk",
                new File(new File(pantryDirOnDisk, SyncManager.DEFAULT_DEVICES_FOLDER), guestDeviceId + ".json").isFile());

        // 5. Device B creates local Dispensa + JoinedPantryConfig and runs initial eager sync
        Dispensa guestDispensa = new Dispensa(shareInfo.pantryName, false);
        guestDispensa.remoteId = shareInfo.remoteId;
        guestDispensa.deviceOwnerId = shareInfo.ownerDeviceId;
        guestDispensa.deviceOwnerName = shareInfo.ownerDeviceName;
        int guestDispensaId = (int) dbGuest.dispensaDao().insert(guestDispensa);
        guestDispensa.id = guestDispensaId;

        JoinedPantryConfig guestConfig = new JoinedPantryConfig(
                guestDispensaId,
                LocalSafPairingHandler.PROVIDER_ID,
                null,
                shareInfo.remoteId
        );
        guestConfig.url = DocumentFile.fromFile(sharedFolder).getUri().toString();
        dbGuest.joinedPantryConfigDao().insert(guestConfig);

        FolderSyncEngine guestEngine = new FolderSyncEngine(
                guestStore,
                new RoomPantryDataBridge(dbGuest),
                new InMemoryCursorStore(),
                guestDeviceId,
                "LineageOS Guest",
                guestPantryPath,
                guestDispensaId
        );

        guestEngine.sync().blockingAwait();

        List<Product> guestProducts = dbGuest.productDao().getAllProductsListStatic(guestDispensaId);
        assertEquals("Guest should pull both owner products from real local folder", 2, guestProducts.size());
        assertTrue(containsProductNamed(guestProducts, "Pasta Integrale"));
        assertTrue(containsProductNamed(guestProducts, "Latte Fresco"));

        // 6. Bidirectional sync: Guest adds a product and Owner pulls it from the same local folder
        Product olio = new Product();
        olio.dispensaId = guestDispensaId;
        olio.setProductName("Olio EVO");
        olio.setQuantity(1);
        olio.syncUuid = UUID.randomUUID().toString();
        olio.lastModified = System.currentTimeMillis() + 1000L;
        dbGuest.productDao().insert(olio);

        SyncOutbox outboxEvent = new SyncOutbox();
        outboxEvent.syncId = "evt-guest-add-" + UUID.randomUUID();
        outboxEvent.dispensaId = guestDispensaId;
        outboxEvent.dataType = "UPSERT_PRODUCT";
        outboxEvent.payload = gson.toJson(olio);
        outboxEvent.timestamp = olio.lastModified;
        dbGuest.syncOutboxDao().insert(outboxEvent);

        guestEngine.performSync(ALWAYS_SYNC).blockingAwait();
        ownerEngine.performSync(ALWAYS_SYNC).blockingAwait();

        List<Product> ownerProducts = dbOwner.productDao().getAllProductsListStatic(ownerDispensaId);
        assertEquals("Owner should receive Guest's new product", 3, ownerProducts.size());
        assertTrue(containsProductNamed(ownerProducts, "Olio EVO"));
    }

    @Test
    public void testJoinAgainstWrongEmptyLocalFolderReportsNotFound() throws Exception {
        File emptyOtherFolder = temporaryFolder.newFolder("wrong_empty_saf_folder");
        SafFolderStore emptyStore = new SafFolderStore(context, DocumentFile.fromFile(emptyOtherFolder));

        RemoteManifestValidator.Result result = RemoteManifestValidator.validate(
                emptyStore,
                SyncManager.getSyncPath("non-existent-pantry")
        );

        assertTrue(
                "Empty folder should report FOLDER_INACCESSIBLE_OR_DELETED or MANIFEST_NOT_FOUND",
                result.status == RemoteManifestValidator.Status.FOLDER_INACCESSIBLE_OR_DELETED
                        || result.status == RemoteManifestValidator.Status.MANIFEST_NOT_FOUND
        );
    }

    private static boolean containsProductNamed(List<Product> products, String expectedName) {
        for (Product p : products) {
            if (expectedName.equals(p.getProductName())) {
                return true;
            }
        }
        return false;
    }
}
