package eu.frigo.dispensa.util;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.storage.PredefinedData;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class SampleProductsSeederTest {

    private Context context;
    private AppDatabase db;
    private int defaultDispensaId;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences(SampleProductsSeeder.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();

        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();

        Dispensa defaultDispensa = new Dispensa("Dispensa", true);
        defaultDispensaId = (int) db.dispensaDao().insert(defaultDispensa);
        db.storageLocationDao().insertAll(PredefinedData.getInitialStorageLocations(defaultDispensaId));
    }

    @After
    public void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    @Test
    public void seedInitialData_insertsThreeSampleProductsWithExpectedStates() {
        SampleProductsSeeder seeder = new SampleProductsSeeder(null, Runnable::run);
        seeder.seedInitialData(context, db, defaultDispensaId);

        List<Product> products = db.productDao().getAllProductsListStatic(defaultDispensaId);
        assertEquals(3, products.size());

        Map<String, Product> byBarcode = new HashMap<>();
        int pantryCount = 0;
        int fridgeCount = 0;
        for (Product product : products) {
            assertEquals(defaultDispensaId, product.dispensaId);
            assertNotNull(product.syncUuid);
            assertFalse(product.syncUuid.trim().isEmpty());
            assertNotNull(product.getProductName());
            assertFalse(product.getProductName().trim().isEmpty());
            assertNotNull(product.getNote());
            assertFalse(product.getNote().trim().isEmpty());
            assertTrue(product.lastModified > 0);
            byBarcode.put(product.barcode, product);
            if (PredefinedData.LOCATION_PANTRY.equals(product.getStorageLocation())) {
                pantryCount++;
            } else if (PredefinedData.LOCATION_FRIDGE.equals(product.getStorageLocation())) {
                fridgeCount++;
            }
        }

        assertEquals(2, pantryCount);
        assertEquals(1, fridgeCount);

        long today = DateConverter.getTodayNormalizedTimestamp();
        Calendar warningLimit = Calendar.getInstance();
        warningLimit.setTimeInMillis(today);
        warningLimit.add(Calendar.DAY_OF_YEAR, 3);

        // 1. Pasta (PANTRY, standard, qty 2)
        Product pasta = byBarcode.get(SampleProductsSeeder.BARCODE_PASTA);
        assertNotNull(pasta);
        assertEquals(PredefinedData.LOCATION_PANTRY, pasta.getStorageLocation());
        assertEquals(2, pasta.getQuantity());
        assertFalse(pasta.isOpened());
        assertEquals(100, pasta.getRemainingPercentage());
        assertTrue(pasta.getExpiryDate() > warningLimit.getTimeInMillis());

        // 2. Oreo (PANTRY, expiring soon <= 3 days, opened, 60% left)
        Product cookies = byBarcode.get(SampleProductsSeeder.BARCODE_COOKIES);
        assertNotNull(cookies);
        assertEquals(PredefinedData.LOCATION_PANTRY, cookies.getStorageLocation());
        assertEquals(1, cookies.getQuantity());
        assertTrue(cookies.isOpened());
        assertEquals(60, cookies.getRemainingPercentage());
        assertTrue(cookies.getExpiryDate() > today);
        assertTrue(cookies.getExpiryDate() <= warningLimit.getTimeInMillis());

        // 3. Milk (FRIDGE, qty 1)
        Product milk = byBarcode.get(SampleProductsSeeder.BARCODE_MILK);
        assertNotNull(milk);
        assertEquals(PredefinedData.LOCATION_FRIDGE, milk.getStorageLocation());
        assertEquals(1, milk.getQuantity());
        assertFalse(milk.isOpened());
        assertEquals(100, milk.getRemainingPercentage());
        assertTrue(milk.getExpiryDate() > warningLimit.getTimeInMillis());

        SharedPreferences prefs = context.getSharedPreferences(SampleProductsSeeder.PREFS_NAME, Context.MODE_PRIVATE);
        assertTrue(prefs.getBoolean(SampleProductsSeeder.KEY_SAMPLE_PRODUCTS_SEEDED, false));
    }

    @Test
    public void seedInitialData_isIdempotentWhenCalledTwice() {
        SampleProductsSeeder seeder = new SampleProductsSeeder(null, Runnable::run);
        seeder.seedInitialData(context, db, defaultDispensaId);
        seeder.seedInitialData(context, db, defaultDispensaId);

        List<Product> products = db.productDao().getAllProductsListStatic(defaultDispensaId);
        assertEquals(3, products.size());
    }

    @Test
    public void seedInitialData_skipsWhenDatabaseAlreadyHasProducts() {
        Product existing = new Product("1234567890123", 1, DateConverter.getTodayNormalizedTimestamp(),
                "Existing Product", null, PredefinedData.LOCATION_PANTRY, 0L, -1);
        existing.dispensaId = defaultDispensaId;
        db.productDao().insert(existing);

        SampleProductsSeeder seeder = new SampleProductsSeeder(null, Runnable::run);
        seeder.seedInitialData(context, db, defaultDispensaId);

        List<Product> products = db.productDao().getAllProductsListStatic(defaultDispensaId);
        assertEquals(1, products.size());
        assertEquals("Existing Product", products.get(0).getProductName());

        SharedPreferences prefs = context.getSharedPreferences(SampleProductsSeeder.PREFS_NAME, Context.MODE_PRIVATE);
        assertTrue(prefs.getBoolean(SampleProductsSeeder.KEY_SAMPLE_PRODUCTS_SEEDED, false));
    }

    @Test
    public void seedInitialData_enrichesImagesAndHandlesErrorsGracefully() {
        SampleProductsSeeder.ImageUrlResolver resolver = (ctx, barcode) -> {
            if (SampleProductsSeeder.BARCODE_PASTA.equals(barcode)) {
                return "https://images.openfoodfacts.org/images/products/807/680/019/5057/front.jpg";
            }
            if (SampleProductsSeeder.BARCODE_COOKIES.equals(barcode)) {
                throw new RuntimeException("Simulated offline network error");
            }
            if (SampleProductsSeeder.BARCODE_MILK.equals(barcode)) {
                return "https://images.openfoodfacts.org/images/products/800/258/002/8001/front.jpg";
            }
            return null;
        };

        SampleProductsSeeder seeder = new SampleProductsSeeder(resolver, Runnable::run);
        seeder.seedInitialData(context, db, defaultDispensaId);

        Product pasta = db.productDao().getProductByBarcode(SampleProductsSeeder.BARCODE_PASTA);
        Product cookies = db.productDao().getProductByBarcode(SampleProductsSeeder.BARCODE_COOKIES);
        Product milk = db.productDao().getProductByBarcode(SampleProductsSeeder.BARCODE_MILK);

        assertNotNull(pasta);
        assertEquals("https://images.openfoodfacts.org/images/products/807/680/019/5057/front.jpg", pasta.getImageUrl());
        assertNotNull(cookies);
        // When remote lookup fails, cookies keeps its bundled local thumbnail instead of crashing or using an unreachable URL
        assertNotNull(cookies.getImageUrl());
        assertTrue(cookies.getImageUrl().endsWith("sample_" + SampleProductsSeeder.BARCODE_COOKIES + ".jpg"));
        assertTrue(new java.io.File(cookies.getImageUrl()).exists());
        assertNotNull(milk);
        assertEquals("https://images.openfoodfacts.org/images/products/800/258/002/8001/front.jpg", milk.getImageUrl());
    }
}
