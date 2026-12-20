package eu.frigo.dispensa.network.openfoodfacts;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.PreferenceManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheEntity;
import eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheManager;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.product.ProductDao;
import eu.frigo.dispensa.network.openfoodfacts.model.OpenFoodFactsProductResponse;
import eu.frigo.dispensa.ui.SettingsFragment;
import retrofit2.Response;

/**
 * Shared OpenFoodFacts image resolution helper used by edit-mode auto-reload (both play & fdroid)
 * and the bulk image reload worker.
 */
public final class OpenFoodFactsImageResolver {

    private static final String TAG = "OFFImageResolver";
    public static final String OFF_IMAGE_FIELDS = "image_front_url,image_url";
    private static final ExecutorService EDIT_RELOAD_EXECUTOR = Executors.newSingleThreadExecutor();

    private OpenFoodFactsImageResolver() {
    }

    public enum Status {
        FOUND_IN_CACHE,
        DOWNLOADED,
        NOT_FOUND,
        DISABLED_OR_INVALID,
        TRANSIENT_ERROR
    }

    public static final class ResolutionResult {
        @NonNull
        public final Status status;
        @Nullable
        public final String localPath;

        public ResolutionResult(@NonNull Status status, @Nullable String localPath) {
            this.status = status;
            this.localPath = localPath;
        }

        public boolean hasImage() {
            return localPath != null && !localPath.trim().isEmpty();
        }

        public boolean hitNetwork() {
            return status == Status.DOWNLOADED
                    || status == Status.NOT_FOUND
                    || status == Status.TRANSIENT_ERROR;
        }
    }

    @VisibleForTesting
    public interface RemoteImageFetcher {
        @NonNull
        ResolutionResult fetchAndCache(@NonNull Context context, @NonNull String barcode);
    }

    public interface SingleReloadCallback {
        void onImageResolved(@NonNull String localPath);
    }

    /**
     * Returns true when a product has no image URL or points to a local file that no longer exists.
     * Content URIs (gallery picks) and HTTP(S) URLs are treated as present.
     */
    public static boolean isImageMissing(@Nullable String imageUrl) {
        if (imageUrl == null || imageUrl.trim().isEmpty()) {
            return true;
        }
        String trimmed = imageUrl.trim();
        if (!Product.isCustomLocalImage(trimmed)) {
            return false;
        }
        if (trimmed.startsWith("content://")) {
            return false;
        }
        String path = null;
        if (trimmed.startsWith("file://")) {
            try {
                path = Uri.parse(trimmed).getPath();
            } catch (Exception e) {
                return true;
            }
        } else if (trimmed.startsWith("/")) {
            path = trimmed;
        }
        return path == null || !OpenFoodFactCacheManager.isFileExisting(path);
    }

    /**
     * Returns all products (for a specific dispensa if {@code dispensaId > 0}, or all pantries
     * otherwise) whose image is missing and whose barcode is eligible for OpenFoodFacts lookup.
     */
    @NonNull
    public static List<Product> findProductsNeedingImageReload(@NonNull Context context,
                                                               @NonNull AppDatabase db,
                                                               int dispensaId) {
        List<Product> all = dispensaId > 0
                ? db.productDao().getAllProductsListStatic(dispensaId)
                : db.productDao().getAllProductsListStatic();
        List<Product> candidates = new ArrayList<>();
        if (all == null) {
            return candidates;
        }
        for (Product product : all) {
            if (product == null) {
                continue;
            }
            if (isImageMissing(product.getImageUrl())
                    && OpenFoodFactsRetrofitClient.canFetchFromApi(context, product.barcode)) {
                candidates.add(product);
            }
        }
        return candidates;
    }

    /**
     * Updates the product's image_url in Room only if it is still missing/broken on disk.
     * Does not modify last_modified or enqueue sync outbox events.
     */
    public static boolean applyImageToProductIfStillMissing(@NonNull ProductDao productDao,
                                                            int productId,
                                                            @NonNull String resolvedPath) {
        Product current = productDao.getProductByIdSync(productId);
        if (current == null || !isImageMissing(current.getImageUrl())) {
            return false;
        }
        return productDao.updateImageUrlById(productId, resolvedPath) > 0;
    }

    @NonNull
    public static ResolutionResult resolveAndCacheImage(@NonNull Context context,
                                                        @NonNull AppDatabase db,
                                                        @NonNull String barcode) {
        return resolveAndCacheImage(context, db, barcode, OpenFoodFactsImageResolver::fetchFromOpenFoodFacts);
    }

    @VisibleForTesting
    @NonNull
    public static ResolutionResult resolveAndCacheImage(@NonNull Context context,
                                                        @NonNull AppDatabase db,
                                                        @NonNull String barcode,
                                                        @NonNull RemoteImageFetcher remoteFetcher) {
        if (!OpenFoodFactsRetrofitClient.canFetchFromApi(context, barcode)) {
            return new ResolutionResult(Status.DISABLED_OR_INVALID, null);
        }

        String trimmedBarcode = barcode.trim();
        OpenFoodFactCacheEntity cached = db.openFoodFactCacheDao().getCacheByBarcode(trimmedBarcode);
        if (cached != null
                && cached.imageLocalPath != null
                && !cached.imageLocalPath.trim().isEmpty()
                && OpenFoodFactCacheManager.isFileExisting(cached.imageLocalPath)) {
            return new ResolutionResult(Status.FOUND_IN_CACHE, cached.imageLocalPath);
        }

        ResolutionResult networkResult = remoteFetcher.fetchAndCache(context, trimmedBarcode);
        if (networkResult.hasImage()) {
            String preservedName = cached != null ? cached.productName : null;
            String preservedTags = cached != null ? cached.categoriesTags : "";
            OpenFoodFactCacheEntity updatedCache = new OpenFoodFactCacheEntity(
                    trimmedBarcode,
                    preservedName,
                    networkResult.localPath,
                    preservedTags,
                    System.currentTimeMillis()
            );
            db.openFoodFactCacheDao().insertCache(updatedCache);
            cleanupCacheSafely(context, db);
        }
        return networkResult;
    }

    /**
     * Asynchronously resolves a missing image for a single product being edited, persists it to DB
     * if still missing, and invokes {@code callback} on the main thread when found.
     */
    public static void reloadSingleProductImageAsync(@NonNull Context context,
                                                     int productId,
                                                     @Nullable String barcode,
                                                     @Nullable String currentImageUrl,
                                                     @NonNull SingleReloadCallback callback) {
        if (productId <= 0 || !isImageMissing(currentImageUrl)) {
            return;
        }
        if (!OpenFoodFactsRetrofitClient.canFetchFromApi(context, barcode)) {
            return;
        }
        Context appContext = context.getApplicationContext();
        String safeBarcode = barcode.trim();
        EDIT_RELOAD_EXECUTOR.execute(() -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(appContext);
                ResolutionResult result = resolveAndCacheImage(appContext, db, safeBarcode);
                if (result.hasImage() && result.localPath != null) {
                    applyImageToProductIfStillMissing(db.productDao(), productId, result.localPath);
                    new Handler(Looper.getMainLooper()).post(() -> callback.onImageResolved(result.localPath));
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to reload image in edit mode for barcode " + safeBarcode, e);
            }
        });
    }

    @NonNull
    private static ResolutionResult fetchFromOpenFoodFacts(@NonNull Context context,
                                                           @NonNull String barcode) {
        OpenFoodFactsApiService apiService = OpenFoodFactsRetrofitClient.getApiService(context);
        if (apiService == null) {
            return new ResolutionResult(Status.DISABLED_OR_INVALID, null);
        }
        try {
            Response<OpenFoodFactsProductResponse> response =
                    apiService.getProductByBarcode(barcode, OFF_IMAGE_FIELDS).execute();
            if (!response.isSuccessful()) {
                int code = response.code();
                if (code == 404) {
                    return new ResolutionResult(Status.NOT_FOUND, null);
                }
                if (code == 429 || code >= 500) {
                    return new ResolutionResult(Status.TRANSIENT_ERROR, null);
                }
                return new ResolutionResult(Status.NOT_FOUND, null);
            }
            OpenFoodFactsProductResponse body = response.body();
            if (body == null || body.getStatus() != 1 || body.getProduct() == null) {
                return new ResolutionResult(Status.NOT_FOUND, null);
            }
            String remoteUrl = body.getProduct().getImageFrontUrl();
            if (remoteUrl == null || remoteUrl.trim().isEmpty()) {
                remoteUrl = body.getProduct().getImageUrl();
            }
            if (remoteUrl == null || remoteUrl.trim().isEmpty()) {
                return new ResolutionResult(Status.NOT_FOUND, null);
            }
            String localPath = OpenFoodFactCacheManager.downloadAndSaveImage(context, remoteUrl.trim(), barcode);
            if (localPath != null && !localPath.trim().isEmpty()) {
                return new ResolutionResult(Status.DOWNLOADED, localPath);
            }
            return new ResolutionResult(Status.TRANSIENT_ERROR, null);
        } catch (IOException e) {
            Log.w(TAG, "Network error fetching OpenFoodFacts image for barcode " + barcode, e);
            return new ResolutionResult(Status.TRANSIENT_ERROR, null);
        } catch (Exception e) {
            Log.w(TAG, "Unexpected error fetching OpenFoodFacts image for barcode " + barcode, e);
            return new ResolutionResult(Status.NOT_FOUND, null);
        }
    }

    private static void cleanupCacheSafely(@NonNull Context context, @NonNull AppDatabase db) {
        try {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            int limit = Integer.parseInt(prefs.getString(SettingsFragment.KEY_OFF_CACHE_LIMIT, "100"));
            long ttl = Integer.parseInt(prefs.getString(SettingsFragment.KEY_OFF_CACHE_TTL_DAYS, "30"))
                    * 24L * 60L * 60L * 1000L;
            OpenFoodFactCacheManager.cleanExpiredAndOverflow(context, db, limit, ttl);
        } catch (Exception ignored) {
        }
    }
}
