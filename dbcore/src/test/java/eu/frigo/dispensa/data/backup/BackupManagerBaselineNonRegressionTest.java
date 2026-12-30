package eu.frigo.dispensa.data.backup;

import android.content.Context;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.category.ProductCategoryLink;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItem;
import eu.frigo.dispensa.data.storage.StorageLocation;

/**
 * Fase 0 Baseline Non-Regression Test Suite for BackupManager (exportData, peekBackupData, importData)
 * and PreMigrationBackupHelper.
 */
@RunWith(RobolectricTestRunner.class)
public class BackupManagerBaselineNonRegressionTest {

    private AppDatabase sourceDb;
    private AppDatabase targetDb;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        sourceDb = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        targetDb = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
    }

    @After
    public void tearDown() {
        if (sourceDb != null) sourceDb.close();
        if (targetDb != null) targetDb.close();
    }

    @Test
    public void testExportPeekAndImportFullPantryRoundTrip() throws Exception {
        // 1. Populate source database
        Dispensa sourceDisp = new Dispensa("Dispensa Vacanze", true);
        int sourceDispId = (int) sourceDb.dispensaDao().insert(sourceDisp);

        StorageLocation locFridge = new StorageLocation("Frigorifero", "fridge", 0, true, true);
        locFridge.dispensaId = sourceDispId;
        locFridge.lastModified = 1700000000000L;
        sourceDb.storageLocationDao().insert(locFridge);

        StorageLocation locCellar = new StorageLocation("Cantina", "cellar", 1, false, false);
        locCellar.dispensaId = sourceDispId;
        locCellar.lastModified = 1700000001000L;
        sourceDb.storageLocationDao().insert(locCellar);

        CategoryDefinition catDairy = new CategoryDefinition("en:dairies");
        catDairy.displayNameIt = "Latticini";
        catDairy.languageCode = "en";
        int catDairyId = (int) sourceDb.categoryDefinitionDao().insert(catDairy);

        Product prod1 = new Product("800123000111", 3, 1750000000000L, "Yogurt Greco", "https://example.com/yogurt.jpg", "fridge", 0L, 5, "Senza lattosio");
        prod1.dispensaId = sourceDispId;
        prod1.remainingPercentage = 80;
        prod1.lastModified = 1700000002000L;
        int prod1Id = (int) sourceDb.productDao().insert(prod1);

        sourceDb.productCategoryLinkDao().insert(new ProductCategoryLink(prod1Id, catDairyId));

        ShoppingItem shop1 = new ShoppingItem("Pane Integrale", 2, false);
        shop1.dispensaId = sourceDispId;
        shop1.lastModified = 1700000003000L;
        sourceDb.shoppingItemDao().insert(shop1);

        // 2. Export to JSON bytes
        BackupManager sourceBackupManager = new BackupManager(sourceDb);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        sourceBackupManager.exportData(baos, 28, sourceDispId);

        byte[] backupBytes = baos.toByteArray();
        String backupJson = new String(backupBytes, StandardCharsets.UTF_8);
        Assert.assertTrue(backupJson.contains("Yogurt Greco"));
        Assert.assertTrue(backupJson.contains("Pane Integrale"));

        // 3. Peek backup metadata
        BackupManager targetBackupManager = new BackupManager(targetDb);
        BackupData peeked = targetBackupManager.peekBackupData(new ByteArrayInputStream(backupBytes));
        Assert.assertNotNull(peeked);
        Assert.assertEquals(28, peeked.appVersion);
        Assert.assertNotNull(peeked.dispensa);
        Assert.assertEquals("Dispensa Vacanze", peeked.dispensa.getName());
        Assert.assertEquals(1, peeked.products.size());

        // 4. Import into target database (into targetDispensaId = 5)
        Dispensa targetDisp = new Dispensa("Destinazione", true);
        targetDisp.id = 5;
        targetDb.dispensaDao().insert(targetDisp);

        targetBackupManager.importData(new ByteArrayInputStream(backupBytes), 5);

        // 5. Verify imported records
        List<StorageLocation> importedLocs = targetDb.storageLocationDao().getAllLocationsSortedSync(5);
        Assert.assertEquals(2, importedLocs.size());

        List<Product> importedProducts = targetDb.productDao().getAllProductsListStatic(5);
        Assert.assertEquals(1, importedProducts.size());
        Product impProd = importedProducts.get(0);
        Assert.assertEquals("800123000111", impProd.getBarcode());
        Assert.assertEquals("Yogurt Greco", impProd.getProductName());
        Assert.assertEquals(3, impProd.getQuantity());
        Assert.assertEquals(80, impProd.getRemainingPercentage());
        Assert.assertEquals("Senza lattosio", impProd.getNote());

        List<ProductCategoryLink> importedLinks = targetDb.productCategoryLinkDao().getAllProductCategoryLinksForDispensaSync(5);
        Assert.assertEquals(1, importedLinks.size());
        Assert.assertEquals(impProd.getId(), importedLinks.get(0).productIdFk);

        List<ShoppingItem> importedShop = targetDb.shoppingItemDao().getAllItemsSync(5);
        Assert.assertEquals(1, importedShop.size());
        Assert.assertEquals("Pane Integrale", importedShop.get(0).getName());
        Assert.assertEquals(2, importedShop.get(0).getQuantity());
    }

    @Test
    public void testPreMigrationBackupHelperCreatesBackupWhenVersionIncreases() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String testDbName = "test_premig_db";
        File dbFile = context.getDatabasePath(testDbName);
        if (dbFile.getParentFile() != null) {
            dbFile.getParentFile().mkdirs();
        }

        // Create a real on-disk SQLite DB at version 21
        try (android.database.sqlite.SQLiteDatabase sqliteDb =
                     android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)) {
            sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS products (id INTEGER PRIMARY KEY, product_name TEXT)");
            sqliteDb.execSQL("INSERT INTO products (id, product_name) VALUES (1, 'Farina 00')");
            sqliteDb.setVersion(21);
        }

        File backupDir = new File(context.getFilesDir(), "backups/pre_migration");
        if (backupDir.exists() && backupDir.listFiles() != null) {
            for (File f : backupDir.listFiles()) {
                f.delete();
            }
        }

        PreMigrationBackupHelper.checkAndBackup(context, testDbName, 22);

        File[] backups = backupDir.listFiles();
        Assert.assertNotNull(backups);
        Assert.assertEquals(1, backups.length);
        Assert.assertTrue(backups[0].getName().startsWith("backup_v21_to_v22_"));

        dbFile.delete();
    }

    @Test
    public void testExportAndImportMultipleLocationsIncludingNestedHierarchy() throws Exception {
        // 1. Source pantry #1 with root + nested sub-locations
        Dispensa homeDisp = new Dispensa("Casa Principale", true);
        int homeDispId = (int) sourceDb.dispensaDao().insert(homeDisp);

        StorageLocation freezer = new StorageLocation("Congelatore", "FREEZER", 0, false, true);
        freezer.dispensaId = homeDispId;
        freezer.storageType = StorageLocation.TYPE_FREEZER;
        sourceDb.storageLocationDao().insert(freezer);

        StorageLocation drawerMeat = new StorageLocation("Cassetto Carne", "DRAWER_MEAT", 1, false, false);
        drawerMeat.dispensaId = homeDispId;
        drawerMeat.parentKey = "FREEZER";
        drawerMeat.storageType = StorageLocation.TYPE_FREEZER;
        drawerMeat.iconKey = "meat";
        sourceDb.storageLocationDao().insert(drawerMeat);

        StorageLocation drawerVeg = new StorageLocation("Cassetto Verdure", "DRAWER_VEG", 2, false, false);
        drawerVeg.dispensaId = homeDispId;
        drawerVeg.parentKey = "FREEZER";
        drawerVeg.storageType = StorageLocation.TYPE_FREEZER;
        drawerVeg.iconKey = "vegetable";
        sourceDb.storageLocationDao().insert(drawerVeg);

        StorageLocation pantry = new StorageLocation("Dispensa", "PANTRY", 3, true, true);
        pantry.dispensaId = homeDispId;
        pantry.storageType = StorageLocation.TYPE_PANTRY;
        sourceDb.storageLocationDao().insert(pantry);

        StorageLocation spiceShelf = new StorageLocation("Ripiano Spezie", "SHELF_SPICES", 4, false, false);
        spiceShelf.dispensaId = homeDispId;
        spiceShelf.parentKey = "PANTRY";
        spiceShelf.storageType = StorageLocation.TYPE_PANTRY;
        spiceShelf.iconKey = "spices";
        sourceDb.storageLocationDao().insert(spiceShelf);

        Product beef = new Product("8001001", 2, 1760000000000L, "Bistecche", null, "DRAWER_MEAT", 0L, 1, null);
        beef.dispensaId = homeDispId;
        sourceDb.productDao().insert(beef);

        Product peas = new Product("8001002", 1, 1760000000000L, "Piselli", null, "DRAWER_VEG", 0L, 1, null);
        peas.dispensaId = homeDispId;
        sourceDb.productDao().insert(peas);

        Product oregano = new Product("8001003", 1, 1760000000000L, "Origano", null, "SHELF_SPICES", 0L, 1, null);
        oregano.dispensaId = homeDispId;
        sourceDb.productDao().insert(oregano);

        Product pasta = new Product("8001004", 4, 1760000000000L, "Pasta", null, "PANTRY", 0L, 1, null);
        pasta.dispensaId = homeDispId;
        sourceDb.productDao().insert(pasta);

        // 2. Source pantry #2 to verify strict isolation between pantries
        Dispensa holidayDisp = new Dispensa("Casa Vacanze", false);
        int holidayDispId = (int) sourceDb.dispensaDao().insert(holidayDisp);

        StorageLocation cellar = new StorageLocation("Cantina", "CELLAR", 0, true, false);
        cellar.dispensaId = holidayDispId;
        sourceDb.storageLocationDao().insert(cellar);

        StorageLocation wineRack = new StorageLocation("Portabottiglie", "WINE_RACK", 1, false, false);
        wineRack.dispensaId = holidayDispId;
        wineRack.parentKey = "CELLAR";
        wineRack.iconKey = "wine";
        sourceDb.storageLocationDao().insert(wineRack);

        Product wine = new Product("8002001", 6, 1800000000000L, "Barolo", null, "WINE_RACK", 0L, 1, null);
        wine.dispensaId = holidayDispId;
        sourceDb.productDao().insert(wine);

        // 3. Export both pantries to real .dsp files on disk
        BackupManager sourceBackupManager = new BackupManager(sourceDb);
        File homeDspFile = File.createTempFile("home_backup_", ".dsp");
        File holidayDspFile = File.createTempFile("holiday_backup_", ".dsp");
        try {
            try (FileOutputStream fos = new FileOutputStream(homeDspFile)) {
                sourceBackupManager.exportData(fos, 28, homeDispId);
            }
            try (FileOutputStream fos = new FileOutputStream(holidayDspFile)) {
                sourceBackupManager.exportData(fos, 28, holidayDispId);
            }

            // 4. Import into separate target DB with different dispensa IDs
            Dispensa targetHome = new Dispensa("Home Target", true);
            targetHome.id = 10;
            targetDb.dispensaDao().insert(targetHome);

            Dispensa targetHoliday = new Dispensa("Holiday Target", false);
            targetHoliday.id = 20;
            targetDb.dispensaDao().insert(targetHoliday);

            BackupManager targetBackupManager = new BackupManager(targetDb);
            try (FileInputStream fis = new FileInputStream(homeDspFile)) {
                BackupData peek = targetBackupManager.peekBackupData(fis);
                Assert.assertEquals("Casa Principale", peek.dispensa.getName());
                Assert.assertEquals(4, peek.products.size());
            }
            try (FileInputStream fis = new FileInputStream(homeDspFile)) {
                targetBackupManager.importData(fis, 10);
            }
            try (FileInputStream fis = new FileInputStream(holidayDspFile)) {
                targetBackupManager.importData(fis, 20);
            }

            // 5. Verify pantry 10 hierarchy & product links
            List<StorageLocation> homeLocs = targetDb.storageLocationDao().getAllLocationsSortedSync(10);
            Assert.assertEquals(5, homeLocs.size());
            Map<String, StorageLocation> homeLocMap = new HashMap<>();
            for (StorageLocation loc : homeLocs) {
                homeLocMap.put(loc.internalKey, loc);
            }
            Assert.assertNull(homeLocMap.get("FREEZER").parentKey);
            Assert.assertEquals("FREEZER", homeLocMap.get("DRAWER_MEAT").parentKey);
            Assert.assertEquals("meat", homeLocMap.get("DRAWER_MEAT").iconKey);
            Assert.assertEquals(StorageLocation.TYPE_FREEZER, homeLocMap.get("DRAWER_MEAT").storageType);
            Assert.assertEquals(1, homeLocMap.get("DRAWER_MEAT").orderIndex);
            Assert.assertEquals("FREEZER", homeLocMap.get("DRAWER_VEG").parentKey);
            Assert.assertEquals("vegetable", homeLocMap.get("DRAWER_VEG").iconKey);
            Assert.assertNull(homeLocMap.get("PANTRY").parentKey);
            Assert.assertEquals("PANTRY", homeLocMap.get("SHELF_SPICES").parentKey);
            Assert.assertEquals("spices", homeLocMap.get("SHELF_SPICES").iconKey);
            Assert.assertFalse(homeLocMap.containsKey("CELLAR"));

            List<Product> homeProds = targetDb.productDao().getAllProductsListStatic(10);
            Assert.assertEquals(4, homeProds.size());
            Map<String, Product> homeProdByName = new HashMap<>();
            for (Product p : homeProds) {
                homeProdByName.put(p.getProductName(), p);
            }
            Assert.assertEquals("DRAWER_MEAT", homeProdByName.get("Bistecche").getStorageLocation());
            Assert.assertEquals("DRAWER_VEG", homeProdByName.get("Piselli").getStorageLocation());
            Assert.assertEquals("SHELF_SPICES", homeProdByName.get("Origano").getStorageLocation());
            Assert.assertEquals("PANTRY", homeProdByName.get("Pasta").getStorageLocation());
            Assert.assertNull(homeProdByName.get("Barolo"));

            // 6. Verify pantry 20 hierarchy & isolation
            List<StorageLocation> holidayLocs = targetDb.storageLocationDao().getAllLocationsSortedSync(20);
            Assert.assertEquals(2, holidayLocs.size());
            Map<String, StorageLocation> holidayLocMap = new HashMap<>();
            for (StorageLocation loc : holidayLocs) {
                holidayLocMap.put(loc.internalKey, loc);
            }
            Assert.assertNull(holidayLocMap.get("CELLAR").parentKey);
            Assert.assertEquals("CELLAR", holidayLocMap.get("WINE_RACK").parentKey);
            Assert.assertEquals("wine", holidayLocMap.get("WINE_RACK").iconKey);

            List<Product> holidayProds = targetDb.productDao().getAllProductsListStatic(20);
            Assert.assertEquals(1, holidayProds.size());
            Assert.assertEquals("Barolo", holidayProds.get(0).getProductName());
            Assert.assertEquals("WINE_RACK", holidayProds.get(0).getStorageLocation());
        } finally {
            homeDspFile.delete();
            holidayDspFile.delete();
        }
    }
}
