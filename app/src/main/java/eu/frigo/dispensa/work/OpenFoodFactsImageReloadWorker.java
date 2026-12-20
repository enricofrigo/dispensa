package eu.frigo.dispensa.work;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.product.ProductDao;
import eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsImageResolver;
import eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsRetrofitClient;

/**
 * Background worker that reloads missing OpenFoodFacts product images sequentially with
 * barcode deduplication and polite rate-limiting.
 */
public class OpenFoodFactsImageReloadWorker extends Worker {

    private static final String TAG = "OFFImageReloadWorker";
    private static final long NETWORK_THROTTLE_MS = 350L;
    private static final int MAX_RETRIES = 3;

    public static final String KEY_DISPENSA_ID = "dispensa_id";
    public static final String KEY_PROGRESS_CURRENT = "progress_current";
    public static final String KEY_PROGRESS_TOTAL = "progress_total";
    public static final String KEY_RESULT_UPDATED = "result_updated";
    public static final String KEY_RESULT_NOT_FOUND = "result_not_found";
    public static final String KEY_RESULT_FAILED = "result_failed";

    public OpenFoodFactsImageReloadWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context appContext = getApplicationContext();
        if (!OpenFoodFactsRetrofitClient.isOpenFoodFactsApiEnabled(appContext)) {
            return Result.success(buildOutputData(0, 0, 0));
        }

        int dispensaId = getInputData().getInt(KEY_DISPENSA_ID, -1);
        AppDatabase db = AppDatabase.getDatabase(appContext);
        ProductDao productDao = db.productDao();

        List<Product> candidates = OpenFoodFactsImageResolver.findProductsNeedingImageReload(appContext, db, dispensaId);
        if (candidates.isEmpty()) {
            return Result.success(buildOutputData(0, 0, 0));
        }

        Map<String, List<Product>> byBarcode = new LinkedHashMap<>();
        for (Product product : candidates) {
            String key = product.barcode.trim();
            byBarcode.computeIfAbsent(key, k -> new ArrayList<>()).add(product);
        }

        int totalBarcodes = byBarcode.size();
        int processedBarcodes = 0;
        int updatedProducts = 0;
        int notFoundBarcodes = 0;
        int transientErrorBarcodes = 0;

        setProgressAsync(buildProgressData(0, totalBarcodes));

        for (Map.Entry<String, List<Product>> entry : byBarcode.entrySet()) {
            if (isStopped()) {
                return Result.success(buildOutputData(updatedProducts, notFoundBarcodes, transientErrorBarcodes));
            }

            String barcode = entry.getKey();
            List<Product> products = entry.getValue();

            OpenFoodFactsImageResolver.ResolutionResult resolution =
                    OpenFoodFactsImageResolver.resolveAndCacheImage(appContext, db, barcode);

            if (resolution.hasImage() && resolution.localPath != null) {
                for (Product product : products) {
                    if (OpenFoodFactsImageResolver.applyImageToProductIfStillMissing(
                            productDao, product.id, resolution.localPath)) {
                        updatedProducts++;
                    }
                }
            } else if (resolution.status == OpenFoodFactsImageResolver.Status.TRANSIENT_ERROR) {
                transientErrorBarcodes++;
            } else if (resolution.status == OpenFoodFactsImageResolver.Status.NOT_FOUND) {
                notFoundBarcodes++;
            }

            processedBarcodes++;
            setProgressAsync(buildProgressData(processedBarcodes, totalBarcodes));

            if (resolution.hitNetwork() && processedBarcodes < totalBarcodes && !isStopped()) {
                try {
                    Thread.sleep(NETWORK_THROTTLE_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return Result.success(buildOutputData(updatedProducts, notFoundBarcodes, transientErrorBarcodes));
                }
            }
        }

        Log.d(TAG, "Bulk image reload finished: updated=" + updatedProducts
                + ", notFound=" + notFoundBarcodes + ", transientErrors=" + transientErrorBarcodes);

        if (updatedProducts == 0 && transientErrorBarcodes > 0 && getRunAttemptCount() < MAX_RETRIES) {
            return Result.retry();
        }

        return Result.success(buildOutputData(updatedProducts, notFoundBarcodes, transientErrorBarcodes));
    }

    private static Data buildProgressData(int current, int total) {
        return new Data.Builder()
                .putInt(KEY_PROGRESS_CURRENT, current)
                .putInt(KEY_PROGRESS_TOTAL, total)
                .build();
    }

    private static Data buildOutputData(int updated, int notFound, int failed) {
        return new Data.Builder()
                .putInt(KEY_RESULT_UPDATED, updated)
                .putInt(KEY_RESULT_NOT_FOUND, notFound)
                .putInt(KEY_RESULT_FAILED, failed)
                .build();
    }
}
