package eu.frigo.dispensa.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheManager;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.product.ProductDao;
import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsApiService;
import eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsRetrofitClient;
import eu.frigo.dispensa.network.openfoodfacts.model.OpenFoodFactsProductResponse;
import retrofit2.Response;

/**
 * Seeds 3 realistic sample products on first database creation (fresh install only)
 * to help new users immediately understand expiry highlights, opened/remaining state,
 * and storage locations. Real product images are fetched asynchronously from Open Food Facts.
 */
public class SampleProductsSeeder implements AppDatabase.InitialDataSeeder {

    private static final String TAG = "SampleProductsSeeder";
    public static final String PREFS_NAME = "dispensa_prefs";
    public static final String KEY_SAMPLE_PRODUCTS_SEEDED = "sample_products_seeded";

    public static final String BARCODE_PASTA = "8076800195057";   // Barilla Spaghetti n.5
    public static final String BARCODE_COOKIES = "7622300336738"; // Oreo Original
    public static final String BARCODE_MILK = "8002580028001";    // Parmalat Latte UHT

    private static final String ASSET_PASTA = "sample_products/sample_pasta.jpg";
    private static final String ASSET_COOKIES = "sample_products/sample_cookies.jpg";
    private static final String ASSET_MILK = "sample_products/sample_milk.jpg";

    private static final String OFF_IMAGE_FIELDS = "image_front_url,image_url";
    private static final int DAYS_PASTA_EXPIRY = 30;
    private static final int DAYS_COOKIES_EXPIRY = 2;
    private static final int DAYS_MILK_EXPIRY = 5;
    private static final int COOKIES_REMAINING_PERCENTAGE = 60;

    @FunctionalInterface
    public interface ImageUrlResolver {
        @Nullable
        String resolveImageUrl(@NonNull Context context, @NonNull String barcode);
    }

    @Nullable
    private final ImageUrlResolver imageUrlResolver;
    @NonNull
    private final Executor imageFetchExecutor;

    public SampleProductsSeeder() {
        this(SampleProductsSeeder::fetchImageUrlFromOpenFoodFacts, Executors.newSingleThreadExecutor());
    }

    public SampleProductsSeeder(@Nullable ImageUrlResolver imageUrlResolver,
                                @NonNull Executor imageFetchExecutor) {
        this.imageUrlResolver = imageUrlResolver;
        this.imageFetchExecutor = imageFetchExecutor;
    }

    @Override
    public void seedInitialData(@NonNull Context context,
                                @NonNull AppDatabase database,
                                int defaultDispensaId) {
        Context appContext = context.getApplicationContext();
        SharedPreferences prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_SAMPLE_PRODUCTS_SEEDED, false)) {
            return;
        }

        ProductDao productDao = database.productDao();
        List<Product> existingProducts = productDao.getAllProductsListStatic(defaultDispensaId);
        if (existingProducts != null && !existingProducts.isEmpty()) {
            prefs.edit().putBoolean(KEY_SAMPLE_PRODUCTS_SEEDED, true).apply();
            return;
        }

        Context localizedContext = LocaleHelper.onAttach(appContext);
        List<Product> sampleProducts = buildSampleProducts(localizedContext, defaultDispensaId);
        productDao.insertAll(sampleProducts);
        prefs.edit().putBoolean(KEY_SAMPLE_PRODUCTS_SEEDED, true).apply();
        Log.d(TAG, "Inserted " + sampleProducts.size() + " default sample products for dispensa " + defaultDispensaId);

        if (imageUrlResolver != null) {
            enrichProductImagesAsync(appContext, database, defaultDispensaId, sampleProducts);
        }
    }

    @NonNull
    List<Product> buildSampleProducts(@NonNull Context localizedContext, int dispensaId) {
        long todayNormalized = DateConverter.getTodayNormalizedTimestamp();
        long now = System.currentTimeMillis();

        List<Product> products = new ArrayList<>(3);

        // 1. Standard pantry product (normal expiry, multi-quantity)
        String pastaImage = copyBundledSampleImage(localizedContext, ASSET_PASTA, "sample_" + BARCODE_PASTA + ".jpg");
        Product pasta = new Product(
                BARCODE_PASTA,
                2,
                addDays(todayNormalized, DAYS_PASTA_EXPIRY),
                localizedContext.getString(R.string.sample_product_pasta_name),
                pastaImage,
                PredefinedData.LOCATION_PANTRY,
                0L,
                -1,
                localizedContext.getString(R.string.sample_product_pasta_note)
        );
        pasta.dispensaId = dispensaId;
        pasta.remainingPercentage = 100;
        pasta.lastModified = now;
        products.add(pasta);

        // 2. Expiring-soon & opened pantry product (orange highlight + opened icon + remaining bar)
        String cookiesImage = copyBundledSampleImage(localizedContext, ASSET_COOKIES, "sample_" + BARCODE_COOKIES + ".jpg");
        Product cookies = new Product(
                BARCODE_COOKIES,
                1,
                addDays(todayNormalized, DAYS_COOKIES_EXPIRY),
                localizedContext.getString(R.string.sample_product_cookies_name),
                cookiesImage,
                PredefinedData.LOCATION_PANTRY,
                todayNormalized,
                -1,
                localizedContext.getString(R.string.sample_product_cookies_note)
        );
        cookies.dispensaId = dispensaId;
        cookies.setRemainingPercentage(COOKIES_REMAINING_PERCENTAGE);
        cookies.lastModified = now;
        products.add(cookies);

        // 3. Fridge product (showcases storage location tabs & All view)
        String milkImage = copyBundledSampleImage(localizedContext, ASSET_MILK, "sample_" + BARCODE_MILK + ".jpg");
        Product milk = new Product(
                BARCODE_MILK,
                1,
                addDays(todayNormalized, DAYS_MILK_EXPIRY),
                localizedContext.getString(R.string.sample_product_milk_name),
                milkImage,
                PredefinedData.LOCATION_FRIDGE,
                0L,
                -1,
                localizedContext.getString(R.string.sample_product_milk_note)
        );
        milk.dispensaId = dispensaId;
        milk.remainingPercentage = 100;
        milk.lastModified = now;
        products.add(milk);

        return products;
    }

    private void enrichProductImagesAsync(@NonNull Context appContext,
                                          @NonNull AppDatabase database,
                                          int dispensaId,
                                          @NonNull List<Product> seededProducts) {
        List<Product> snapshot = new ArrayList<>(seededProducts);
        imageFetchExecutor.execute(() -> {
            ProductDao productDao = database.productDao();
            for (Product seeded : snapshot) {
                if (seeded.syncUuid == null || seeded.barcode == null) {
                    continue;
                }
                try {
                    String resolvedUrl = imageUrlResolver.resolveImageUrl(appContext, seeded.barcode);
                    if (resolvedUrl == null || resolvedUrl.trim().isEmpty()) {
                        continue;
                    }
                    Product current = productDao.getProductBySyncUuidSync(seeded.syncUuid, dispensaId);
                    if (current != null && Objects.equals(current.getImageUrl(), seeded.getImageUrl())) {
                        current.setImageUrl(resolvedUrl.trim());
                        current.lastModified = System.currentTimeMillis();
                        productDao.update(current);
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Unable to fetch sample product image for barcode " + seeded.barcode, e);
                }
            }
        });
    }

    @Nullable
    static String fetchImageUrlFromOpenFoodFacts(@NonNull Context context, @NonNull String barcode) {
        if (!OpenFoodFactsRetrofitClient.canFetchFromApi(context, barcode)) {
            return null;
        }
        OpenFoodFactsApiService apiService = OpenFoodFactsRetrofitClient.getApiService(context);
        if (apiService == null) {
            return null;
        }
        try {
            Response<OpenFoodFactsProductResponse> response =
                    apiService.getProductByBarcode(barcode, OFF_IMAGE_FIELDS).execute();
            if (!response.isSuccessful() || response.body() == null) {
                return null;
            }
            OpenFoodFactsProductResponse body = response.body();
            if (body.getStatus() != 1 || body.getProduct() == null) {
                return null;
            }
            String remoteUrl = body.getProduct().getImageFrontUrl();
            if (remoteUrl == null || remoteUrl.trim().isEmpty()) {
                remoteUrl = body.getProduct().getImageUrl();
            }
            if (remoteUrl != null && !remoteUrl.trim().isEmpty()) {
                String trimmedUrl = remoteUrl.trim();
                String localPath = OpenFoodFactCacheManager.downloadAndSaveImage(context, trimmedUrl, barcode);
                if (localPath != null && !localPath.trim().isEmpty()) {
                    return localPath;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "OpenFoodFacts image lookup failed for barcode " + barcode, e);
        }
        return null;
    }

    @Nullable
    private static String copyBundledSampleImage(@NonNull Context context,
                                                 @NonNull String assetPath,
                                                 @NonNull String targetFileName) {
        try {
            File cacheDir = OpenFoodFactCacheManager.getCacheDirectory(context);
            File targetFile = new File(cacheDir, targetFileName);
            if (!targetFile.exists() || targetFile.length() == 0) {
                try (InputStream in = context.getAssets().open(assetPath);
                     FileOutputStream out = new FileOutputStream(targetFile)) {
                    byte[] buffer = new byte[4096];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                    out.flush();
                }
            }
            return targetFile.getAbsolutePath();
        } catch (Exception e) {
            Log.w(TAG, "Unable to copy bundled sample image " + assetPath, e);
            return null;
        }
    }

    private static long addDays(long normalizedBaseTimestamp, int days) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(normalizedBaseTimestamp);
        calendar.add(Calendar.DAY_OF_YEAR, days);
        return calendar.getTimeInMillis();
    }
}
