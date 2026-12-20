package eu.frigo.dispensa.network.openfoodfacts;

import android.app.Application;
import android.content.Context;

import androidx.preference.PreferenceManager;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheEntity;
import eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheManager;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;
import eu.frigo.dispensa.ui.SettingsFragment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class OpenFoodFactsImageResolverTest {

    private Context context;
    private AppDatabase db;
    private int dispensaId;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        PreferenceManager.getDefaultSharedPreferences(context)
                .edit()
                .putBoolean(SettingsFragment.KEY_PREF_ENABLE_OFF_API, true)
                .commit();

        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        dispensaId = (int) db.dispensaDao().insert(new Dispensa("Casa", true));
    }

    @After
    public void tearDown() {
        db.close();
    }

    private File createTempImageFile(String name) throws Exception {
        File dir = OpenFoodFactCacheManager.getCacheDirectory(context);
        File file = new File(dir, name);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(new byte[]{1, 2, 3, 4});
        }
        return file;
    }

    @Test
    public void isImageMissing_handlesNullBrokenExistingContentAndHttps() throws Exception {
        File existing = createTempImageFile("existing_test.jpg");
        assertTrue(OpenFoodFactsImageResolver.isImageMissing(null));
        assertTrue(OpenFoodFactsImageResolver.isImageMissing("   "));
        assertTrue(OpenFoodFactsImageResolver.isImageMissing("/non/existent/path/image.jpg"));
        assertFalse(OpenFoodFactsImageResolver.isImageMissing(existing.getAbsolutePath()));
        assertFalse(OpenFoodFactsImageResolver.isImageMissing("content://media/external/images/123"));
        assertFalse(OpenFoodFactsImageResolver.isImageMissing("https://images.openfoodfacts.org/test.jpg"));
    }

    @Test
    public void findProductsNeedingImageReload_filtersSyntheticAndPresentImages() throws Exception {
        File existing = createTempImageFile("valid_product.jpg");

        Product missingEan = new Product("8001505005707", 1, 0L, "Pasta", null, "pantry", 0L, -1);
        missingEan.dispensaId = dispensaId;
        db.productDao().insert(missingEan);

        Product brokenLocal = new Product("3017620422003", 1, 0L, "Crema", "/does/not/exist.jpg", "pantry", 0L, -1);
        brokenLocal.dispensaId = dispensaId;
        db.productDao().insert(brokenLocal);

        Product synthetic = new Product(SyntheticBarcodeGenerator.generate("Pane"), 1, 0L, "Pane", null, "pantry", 0L, -1);
        synthetic.dispensaId = dispensaId;
        db.productDao().insert(synthetic);

        Product alreadyHasImage = new Product("8076800195057", 1, 0L, "Biscotti", existing.getAbsolutePath(), "pantry", 0L, -1);
        alreadyHasImage.dispensaId = dispensaId;
        db.productDao().insert(alreadyHasImage);

        List<Product> candidates = OpenFoodFactsImageResolver.findProductsNeedingImageReload(context, db, dispensaId);
        assertEquals(2, candidates.size());

        // When OFF API is disabled, no candidates should be returned
        PreferenceManager.getDefaultSharedPreferences(context)
                .edit()
                .putBoolean(SettingsFragment.KEY_PREF_ENABLE_OFF_API, false)
                .commit();
        assertTrue(OpenFoodFactsImageResolver.findProductsNeedingImageReload(context, db, dispensaId).isEmpty());
    }

    @Test
    public void applyImageToProductIfStillMissing_preservesLastModifiedAndExistingImage() throws Exception {
        File newImage = createTempImageFile("new_img.jpg");
        File customImage = createTempImageFile("custom_img.jpg");

        Product p = new Product("8001505005707", 1, 0L, "Pasta", null, "pantry", 0L, -1);
        p.dispensaId = dispensaId;
        p.lastModified = 123456789L;
        int productId = (int) db.productDao().insert(p);

        assertTrue(OpenFoodFactsImageResolver.applyImageToProductIfStillMissing(
                db.productDao(), productId, newImage.getAbsolutePath()));

        Product updated = db.productDao().getProductByIdSync(productId);
        assertEquals(newImage.getAbsolutePath(), updated.getImageUrl());
        assertEquals(123456789L, updated.lastModified);

        // Must not overwrite an existing valid image
        assertFalse(OpenFoodFactsImageResolver.applyImageToProductIfStillMissing(
                db.productDao(), productId, customImage.getAbsolutePath()));
        assertEquals(newImage.getAbsolutePath(), db.productDao().getProductByIdSync(productId).getImageUrl());
    }

    @Test
    public void resolveAndCacheImage_usesCacheFirstAndPreservesMetadataOnDownload() throws Exception {
        File cachedFile = createTempImageFile("8001505005707.jpg");
        db.openFoodFactCacheDao().insertCache(new OpenFoodFactCacheEntity(
                "8001505005707", "Pasta Barilla", cachedFile.getAbsolutePath(), "en:pasta", System.currentTimeMillis()
        ));

        AtomicInteger networkCalls = new AtomicInteger(0);
        OpenFoodFactsImageResolver.ResolutionResult cacheHit = OpenFoodFactsImageResolver.resolveAndCacheImage(
                context, db, "8001505005707",
                (ctx, bc) -> {
                    networkCalls.incrementAndGet();
                    return new OpenFoodFactsImageResolver.ResolutionResult(OpenFoodFactsImageResolver.Status.NOT_FOUND, null);
                }
        );
        assertEquals(OpenFoodFactsImageResolver.Status.FOUND_IN_CACHE, cacheHit.status);
        assertEquals(cachedFile.getAbsolutePath(), cacheHit.localPath);
        assertEquals(0, networkCalls.get());

        // If cached file was deleted, it fetches remotely and preserves existing productName/tags
        assertTrue(cachedFile.delete());
        File downloadedFile = createTempImageFile("8001505005707_fresh.jpg");
        OpenFoodFactsImageResolver.ResolutionResult networkHit = OpenFoodFactsImageResolver.resolveAndCacheImage(
                context, db, "8001505005707",
                (ctx, bc) -> {
                    networkCalls.incrementAndGet();
                    return new OpenFoodFactsImageResolver.ResolutionResult(
                            OpenFoodFactsImageResolver.Status.DOWNLOADED, downloadedFile.getAbsolutePath());
                }
        );
        assertEquals(OpenFoodFactsImageResolver.Status.DOWNLOADED, networkHit.status);
        assertEquals(1, networkCalls.get());

        OpenFoodFactCacheEntity refreshed = db.openFoodFactCacheDao().getCacheByBarcode("8001505005707");
        assertNotNull(refreshed);
        assertEquals("Pasta Barilla", refreshed.productName);
        assertEquals("en:pasta", refreshed.categoriesTags);
        assertEquals(downloadedFile.getAbsolutePath(), refreshed.imageLocalPath);
    }

    @Test
    public void cleanExpiredAndOverflow_protectsImagesReferencedByActiveProducts() throws Exception {
        File activeFile = createTempImageFile("active_ref.jpg");
        File unusedFile = createTempImageFile("unused_ref.jpg");

        // Oldest cache entry is referenced by an active product
        db.openFoodFactCacheDao().insertCache(new OpenFoodFactCacheEntity(
                "1111111111111", "Active", activeFile.getAbsolutePath(), "", 1000L));
        db.openFoodFactCacheDao().insertCache(new OpenFoodFactCacheEntity(
                "2222222222222", "Unused", unusedFile.getAbsolutePath(), "", 2000L));

        Product activeProduct = new Product("1111111111111", 1, 0L, "Active", activeFile.getAbsolutePath(), "pantry", 0L, -1);
        activeProduct.dispensaId = dispensaId;
        db.productDao().insert(activeProduct);

        OpenFoodFactCacheManager.cleanExpiredAndOverflow(context, db, 1, 30L * 24 * 60 * 60 * 1000L);

        assertTrue("Active product image file must not be evicted", activeFile.exists());
        assertNotNull(db.openFoodFactCacheDao().getCacheByBarcode("1111111111111"));
        assertFalse("Unused cache image file should be evicted", unusedFile.exists());
        assertNull(db.openFoodFactCacheDao().getCacheByBarcode("2222222222222"));
    }
}
