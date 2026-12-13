package eu.frigo.dispensa.data.sync;

import android.app.Application;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.Repository;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.sync.core.engine.FolderSyncEngine;
import eu.frigo.dispensa.sync.core.policy.SyncPolicy;
import eu.frigo.dispensa.sync.core.store.InMemorySharedFolderStore;
import eu.frigo.dispensa.sync.core.store.SyncCursorStore;

/**
 * Test di riproduzione TDD per il Punto 1 della GitHub Issue #76:
 * "aggiornando un prodotto dal mio telefono, su quello di mia madre risultava doppio
 * e se procedevo a cancellare il doppione da quel dispositivo questo scompariva dal mio."
 *
 * Tutti i test in questa classe asseriscono il comportamento CORRETTO atteso:
 * falliscono finché il bug non viene corretto e devono passare dopo il fix.
 */
@RunWith(RobolectricTestRunner.class)
public class Issue76ProductUpdateDuplicateReproductionTest {

    private AppDatabase dbOwner;
    private AppDatabase dbGuest;
    private Repository repositoryOwner;
    private InMemorySharedFolderStore sharedStore;

    private static final SyncPolicy FORCE_POLICY = new SyncPolicy() {
        @Override public boolean canSyncNow() { return true; }
        @Override public long getRetryIntervalMillis() { return 0; }
    };

    private static class InMemoryCursorStore implements SyncCursorStore {
        private long lastSync = 0L;
        @Override public long getLastSyncTimestamp() { return lastSync; }
        @Override public void updateLastSyncTimestamp(long timestamp) { this.lastSync = timestamp; }
        @Override public void clear() { this.lastSync = 0L; }
    }

    @Before
    public void setUp() throws Exception {
        Application app = ApplicationProvider.getApplicationContext();
        resetSingleton(AppDatabase.class, "INSTANCE");
        resetSingleton(Repository.class, "INSTANCE");

        dbOwner = Room.inMemoryDatabaseBuilder(app, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        setSingleton(AppDatabase.class, "INSTANCE", dbOwner);

        dbGuest = Room.inMemoryDatabaseBuilder(app, AppDatabase.class)
                .allowMainThreadQueries()
                .build();

        repositoryOwner = new Repository(app);
        flushDbExecutor();

        Map<String, byte[]> storage = new ConcurrentHashMap<>();
        HashSet<String> folders = new HashSet<>();
        sharedStore = new InMemorySharedFolderStore("issue76_store", storage, folders);
    }

    @After
    public void tearDown() throws Exception {
        flushDbExecutor();
        if (dbOwner != null) dbOwner.close();
        if (dbGuest != null) dbGuest.close();
        resetSingleton(AppDatabase.class, "INSTANCE");
        resetSingleton(Repository.class, "INSTANCE");
    }

    @Test
    public void updateProductWithApiTagsMustPreserveSyncUuidAndNotDuplicateOnGuest() throws Exception {
        String ownerDev = "realme-owner";
        String guestDev = "oppo-mother";
        String pantryPath = "pantry-issue76-tags/";

        setupPantries(ownerDev);

        FolderSyncEngine engOwner = new FolderSyncEngine(
                sharedStore, new RoomPantryDataBridge(dbOwner), new InMemoryCursorStore(),
                ownerDev, "Realme", pantryPath, 1
        );
        FolderSyncEngine engGuest = new FolderSyncEngine(
                sharedStore, new RoomPantryDataBridge(dbGuest), new InMemoryCursorStore(),
                guestDev, "Oppo", pantryPath, 1
        );

        engOwner.initializeRemoteStructure().blockingAwait();

        long expiry = 1800000000000L;
        Product initial = new Product("8001234567890", 1, expiry, "Latte Intero", null, "fridge", 0L, -1);
        repositoryOwner.insertProductWithApiTags(initial, Collections.singletonList("en:milks"));
        flushDbExecutor();

        Product savedOwner = dbOwner.productDao().getAllProductsListStatic(1).get(0);
        int ownerProductId = savedOwner.getId();
        String originalSyncUuid = savedOwner.syncUuid;

        engOwner.performSync(FORCE_POLICY).blockingAwait();
        engGuest.performSync(FORCE_POLICY).blockingAwait();
        Assert.assertEquals(1, dbGuest.productDao().getAllProductsListStatic(1).size());

        // Simula esattamente AddProductActivity in edit mode:
        // crea un nuovo Product (che genera un nuovo UUID nel costruttore), imposta solo l'id e chiama updateProductWithApiTags.
        Product editedInActivity = new Product("8001234567890", 2, expiry, "Latte Intero", null, "fridge", 0L, -1);
        editedInActivity.setId(ownerProductId);
        repositoryOwner.updateProductWithApiTags(editedInActivity, Collections.singletonList("en:milks"));
        flushDbExecutor();

        Product ownerAfterUpdate = dbOwner.productDao().getProductByIdSync(ownerProductId);
        Assert.assertNotNull(ownerAfterUpdate);

        engOwner.performSync(FORCE_POLICY).blockingAwait();
        engGuest.performSync(FORCE_POLICY).blockingAwait();

        List<Product> guestProductsAfterUpdate = dbGuest.productDao().getAllProductsListStatic(1);

        Assert.assertEquals(
                "L'aggiornamento con updateProductWithApiTags non deve creare duplicati sul guest (syncUuid cambiato da "
                        + originalSyncUuid + " a " + ownerAfterUpdate.syncUuid + ")",
                1,
                guestProductsAfterUpdate.size()
        );
        Assert.assertEquals("Il syncUuid sull'owner deve restare invariato", originalSyncUuid, ownerAfterUpdate.syncUuid);
        Assert.assertEquals(2, guestProductsAfterUpdate.get(0).getQuantity());
    }

    @Test
    public void updateProductMustPreserveSyncUuidAndNotDuplicateOnGuest() throws Exception {
        String ownerDev = "realme-owner";
        String guestDev = "oppo-mother";
        String pantryPath = "pantry-issue76-plain/";

        setupPantries(ownerDev);

        FolderSyncEngine engOwner = new FolderSyncEngine(
                sharedStore, new RoomPantryDataBridge(dbOwner), new InMemoryCursorStore(),
                ownerDev, "Realme", pantryPath, 1
        );
        FolderSyncEngine engGuest = new FolderSyncEngine(
                sharedStore, new RoomPantryDataBridge(dbGuest), new InMemoryCursorStore(),
                guestDev, "Oppo", pantryPath, 1
        );

        engOwner.initializeRemoteStructure().blockingAwait();

        long expiry = 1800000000000L;
        Product initial = new Product("8009876543210", 1, expiry, "Pasta", null, "pantry", 0L, -1);
        repositoryOwner.insert(initial);
        flushDbExecutor();

        Product savedOwner = dbOwner.productDao().getAllProductsListStatic(1).get(0);
        int ownerProductId = savedOwner.getId();
        String originalSyncUuid = savedOwner.syncUuid;

        engOwner.performSync(FORCE_POLICY).blockingAwait();
        engGuest.performSync(FORCE_POLICY).blockingAwait();
        Assert.assertEquals(1, dbGuest.productDao().getAllProductsListStatic(1).size());

        // Simula un update da una nuova istanza Product con lo stesso id ma nuovo UUID generato dal costruttore
        Product edited = new Product("8009876543210", 3, expiry, "Pasta", null, "pantry", 0L, -1);
        edited.setId(ownerProductId);
        repositoryOwner.update(edited);
        flushDbExecutor();

        Product ownerAfterUpdate = dbOwner.productDao().getProductByIdSync(ownerProductId);
        Assert.assertNotNull(ownerAfterUpdate);

        engOwner.performSync(FORCE_POLICY).blockingAwait();
        engGuest.performSync(FORCE_POLICY).blockingAwait();

        List<Product> guestProductsAfterUpdate = dbGuest.productDao().getAllProductsListStatic(1);

        Assert.assertEquals(
                "L'aggiornamento con Repository.update non deve creare duplicati sul guest (syncUuid cambiato da "
                        + originalSyncUuid + " a " + ownerAfterUpdate.syncUuid + ")",
                1,
                guestProductsAfterUpdate.size()
        );
        Assert.assertEquals("Il syncUuid sull'owner deve restare invariato", originalSyncUuid, ownerAfterUpdate.syncUuid);
        Assert.assertEquals(3, guestProductsAfterUpdate.get(0).getQuantity());
    }

    private void setupPantries(String ownerDev) {
        Dispensa dOwner = new Dispensa("Dispensa Casa", true);
        dOwner.id = 1;
        dOwner.deviceOwnerId = ownerDev;
        dbOwner.dispensaDao().insert(dOwner);
        repositoryOwner.setCurrentDispensaId(1);

        Dispensa dGuest = new Dispensa("Dispensa Casa", false);
        dGuest.id = 1;
        dGuest.deviceOwnerId = ownerDev;
        dbGuest.dispensaDao().insert(dGuest);
    }

    private static void flushDbExecutor() throws Exception {
        AppDatabase.databaseWriteExecutor.submit(() -> {}).get();
    }

    private static void resetSingleton(Class<?> clazz, String fieldName) throws Exception {
        setSingleton(clazz, fieldName, null);
    }

    private static void setSingleton(Class<?> clazz, String fieldName, Object value) throws Exception {
        Field f = clazz.getDeclaredField(fieldName);
        f.setAccessible(true);
        f.set(null, value);
    }
}
