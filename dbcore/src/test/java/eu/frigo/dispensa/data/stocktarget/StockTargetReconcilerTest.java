package eu.frigo.dispensa.data.stocktarget;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.google.gson.Gson;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.List;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItem;
import eu.frigo.dispensa.data.sync.RoomPantryDataBridge;
import eu.frigo.dispensa.data.sync.SyncOutbox;
import eu.frigo.dispensa.sync.core.model.PantryEvent;

@RunWith(RobolectricTestRunner.class)
public class StockTargetReconcilerTest {

    private AppDatabase db;
    private RoomPantryDataBridge bridge;
    private final Gson gson = new Gson();

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        bridge = new RoomPantryDataBridge(db);
    }

    @After
    public void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    @Test
    public void resolveProductKey_matchesBarcodeOrNormalizedNameDistinctly() {
        Assert.assertEquals("8001234", ProductStockTarget.resolveProductKey(" 8001234 ", "Pasta"));
        String riceLower = ProductStockTarget.resolveProductKey(null, "rice");
        String riceUpper = ProductStockTarget.resolveProductKey("", "  RICE  ");
        String basmati = ProductStockTarget.resolveProductKey(null, "Basmati rice");

        Assert.assertNotNull(riceLower);
        Assert.assertEquals(riceLower, riceUpper);
        Assert.assertNotEquals(riceLower, basmati);
    }

    @Test
    public void reconcileOnConsume_sumsLotsIncludingOpenedAndCreatesOrUpdatesShoppingItem() {
        Product lot1 = new Product("800999", 2, 1000L, "Riso", null, "PANTRY", 0L, -1);
        lot1.dispensaId = 1;
        Product lot2Opened = new Product("800999", 1, 2000L, "Riso", null, "PANTRY", 500L, 30);
        lot2Opened.remainingPercentage = 40;
        lot2Opened.dispensaId = 1;
        db.productDao().insert(lot1);
        db.productDao().insert(lot2Opened);

        db.productStockTargetDao().insert(new ProductStockTarget(1, "800999", "800999", "Riso", 5));

        List<ShoppingItem> emitted = new ArrayList<>();
        ShoppingItem first = StockTargetReconciler.reconcileOnConsume(db, 1, "800999", 1000L, emitted::add);
        Assert.assertNotNull(first);
        Assert.assertEquals(2, first.getQuantity());
        Assert.assertEquals("800999", first.productKey);
        Assert.assertEquals(1, emitted.size());

        // Simulate manual edit on shopping list to 4, then second reconcile -> updates existing item without duplicating
        first.setQuantity(4);
        db.shoppingItemDao().update(first);

        ShoppingItem second = StockTargetReconciler.reconcileOnConsume(db, 1, "800999", 2000L, emitted::add);
        Assert.assertNotNull(second);
        Assert.assertEquals(2, second.getQuantity());
        Assert.assertEquals(1, db.shoppingItemDao().getAllItemsSync(1).size());
    }

    @Test
    public void syncBridge_appliesStockTargetSnapshotWithLwwAndRespectsPendingDelete() {
        ProductStockTarget local = new ProductStockTarget(1, "800111", "800111", "Latte", 4);
        local.syncUuid = "target-uuid-1";
        local.lastModified = 2000L;
        db.productStockTargetDao().insert(local);

        ProductStockTarget older = new ProductStockTarget(1, "800111", "800111", "Latte", 1);
        older.syncUuid = "target-uuid-1";
        older.lastModified = 1000L;
        bridge.applyEvent(PantryEvent.ACTION_UPSERT_STOCK_TARGET, gson.toJson(older), 1000L, 1);
        Assert.assertEquals(4, db.productStockTargetDao().getByProductKeySync(1, "800111").targetQuantity);

        ProductStockTarget newer = new ProductStockTarget(1, "800111", "800111", "Latte", 6);
        newer.syncUuid = "target-uuid-1";
        newer.lastModified = 5000L;
        bridge.applyEvent(PantryEvent.ACTION_UPSERT_STOCK_TARGET, gson.toJson(newer), 5000L, 1);
        Assert.assertEquals(6, db.productStockTargetDao().getByProductKeySync(1, "800111").targetQuantity);

        // Snapshot export contains stockTargets
        String snapshotJson = bridge.createSnapshotJson(1);
        Assert.assertTrue(snapshotJson.contains("stockTargets"));

        // Pending delete blocks remote upsert with older/equal timestamp
        ProductStockTarget deleted = new ProductStockTarget(1, "800222", "800222", "Olio", 2);
        deleted.syncUuid = "target-uuid-2";
        deleted.lastModified = 9000L;
        SyncOutbox outbox = new SyncOutbox();
        outbox.syncId = "outbox-del-target";
        outbox.dispensaId = 1;
        outbox.dataType = PantryEvent.ACTION_DELETE_STOCK_TARGET;
        outbox.payload = gson.toJson(deleted);
        outbox.timestamp = 9000L;
        db.syncOutboxDao().insert(outbox);

        String snapshotWithDeleted = "{\"timestamp\":10000,\"stockTargets\":[" + gson.toJson(new ProductStockTarget(1, "800222", "800222", "Olio", 2)) + "]}";
        bridge.applySnapshotJson(snapshotWithDeleted, 1);
        Assert.assertNull(db.productStockTargetDao().getByProductKeySync(1, "800222"));

        // Backward compatibility: snapshot without stockTargets succeeds cleanly
        bridge.applySnapshotJson("{\"timestamp\":10001,\"products\":[],\"locations\":[],\"shoppingItems\":[]}", 1);
        Assert.assertEquals(6, db.productStockTargetDao().getByProductKeySync(1, "800111").targetQuantity);
    }
}
