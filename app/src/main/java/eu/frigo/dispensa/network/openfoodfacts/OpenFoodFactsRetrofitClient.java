package eu.frigo.dispensa.network.openfoodfacts;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import java.io.IOException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheManager;
import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;
import eu.frigo.dispensa.network.openfoodfacts.model.OpenFoodFactsProductResponse;
import eu.frigo.dispensa.ui.SettingsFragment;
import okhttp3.ConnectionSpec;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class OpenFoodFactsRetrofitClient {

    public enum LookupStatus {
        FOUND,
        NOT_FOUND,
        TRANSIENT_ERROR,
        DISABLED_OR_INVALID
    }

    public static final class LookupResult {
        @NonNull
        public final LookupStatus status;
        @Nullable
        public final OpenFactsSource source;
        @Nullable
        public final OpenFoodFactsProductResponse.ProductData product;
        public final int httpCode;
        @Nullable
        public final Throwable error;

        public LookupResult(@NonNull LookupStatus status,
                            @Nullable OpenFactsSource source,
                            @Nullable OpenFoodFactsProductResponse.ProductData product,
                            int httpCode,
                            @Nullable Throwable error) {
            this.status = status;
            this.source = source;
            this.product = product;
            this.httpCode = httpCode;
            this.error = error;
        }

        public boolean isFound() {
            return status == LookupStatus.FOUND && product != null;
        }

        public boolean isNonFoodSource() {
            return source != null && source.isNonFood();
        }
    }

    public interface LookupCallback {
        void onComplete(@NonNull LookupResult result);
    }

    public interface CancellableLookup {
        void cancel();
    }

    public interface ApiServiceFactory {
        @Nullable
        OpenFoodFactsApiService create(@NonNull OpenFactsSource source);
    }

    private static OkHttpClient okHttpClientInstance = null;
    private static final Map<OpenFactsSource, Retrofit> retrofitInstances =
            new EnumMap<>(OpenFactsSource.class);

    public static synchronized OkHttpClient getOkHttpClient() {
        if (okHttpClientInstance == null) {
            okHttpClientInstance = new OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .connectionSpecs(Arrays.asList(ConnectionSpec.MODERN_TLS, ConnectionSpec.COMPATIBLE_TLS))
                    .addInterceptor(chain -> {
                        Request original = chain.request();
                        Request requestWithUserAgent = original.newBuilder()
                                .header("User-Agent", OpenFoodFactCacheManager.USER_AGENT)
                                .build();
                        return chain.proceed(requestWithUserAgent);
                    })
                    .build();
        }
        return okHttpClientInstance;
    }

    public static synchronized Retrofit getClient() {
        return getClient(OpenFactsSource.OPEN_FOOD_FACTS);
    }

    public static synchronized Retrofit getClient(@NonNull OpenFactsSource source) {
        Retrofit existing = retrofitInstances.get(source);
        if (existing == null) {
            existing = new Retrofit.Builder()
                    .baseUrl(source.getBaseUrl())
                    .client(getOkHttpClient())
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
            retrofitInstances.put(source, existing);
        }
        return existing;
    }

    public static String getLocalizedFieldsToFetch() {
        String lang = Locale.getDefault().getLanguage();
        if (lang == null || lang.trim().isEmpty()) {
            lang = "it";
        }
        return "product_name_" + lang + ",product_name_it,product_name,image_front_url,image_url,categories_tags";
    }

    public static boolean isOpenFoodFactsApiEnabled(Context context) {
        if (context == null) {
            return true;
        }
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        return prefs.getBoolean(SettingsFragment.KEY_PREF_ENABLE_OFF_API, true);
    }

    /**
     * Centralized guard preventing synthetic/local barcodes (e.g. {@code LOCAL_*})
     * or blank barcodes from ever triggering an Open Food Facts API or cache lookup.
     */
    public static boolean canFetchFromApi(Context context, String barcode) {
        if (barcode == null || barcode.trim().isEmpty()) {
            return false;
        }
        if (SyntheticBarcodeGenerator.isSynthetic(barcode)) {
            return false;
        }
        return isOpenFoodFactsApiEnabled(context);
    }

    public static OpenFoodFactsApiService getApiService(Context context) {
        return getApiService(context, OpenFactsSource.OPEN_FOOD_FACTS);
    }

    @Nullable
    public static OpenFoodFactsApiService getApiService(Context context, @NonNull OpenFactsSource source) {
        if (!isOpenFoodFactsApiEnabled(context)) return null;
        return getClient(source).create(OpenFoodFactsApiService.class);
    }

    /**
     * Synchronously resolves a barcode across all Open Facts databases in order:
     * OFF -> OPFF -> OBF -> OPF.
     * Falls back ONLY when the previous source reports "not found" (HTTP 404 or status != 1 / null product).
     */
    @NonNull
    public static LookupResult fetchProductWithFallbackSync(@Nullable Context context,
                                                            @Nullable String barcode,
                                                            @NonNull String fields) {
        if (!canFetchFromApi(context, barcode)) {
            return new LookupResult(LookupStatus.DISABLED_OR_INVALID, null, null, 0, null);
        }
        return fetchProductWithFallbackSync(
                barcode.trim(),
                fields,
                OpenFactsSource.fallbackOrder(),
                source -> getClient(source).create(OpenFoodFactsApiService.class)
        );
    }

    @NonNull
    public static LookupResult fetchProductWithFallbackSync(@NonNull String barcode,
                                                            @NonNull String fields,
                                                            @NonNull List<OpenFactsSource> sources,
                                                            @NonNull ApiServiceFactory factory) {
        for (OpenFactsSource source : sources) {
            OpenFoodFactsApiService service = factory.create(source);
            if (service == null) {
                continue;
            }
            try {
                Response<OpenFoodFactsProductResponse> response =
                        service.getProductByBarcode(barcode, fields).execute();
                if (!response.isSuccessful()) {
                    int code = response.code();
                    if (code == 404) {
                        continue;
                    }
                    if (code == 429 || code >= 500) {
                        return new LookupResult(LookupStatus.TRANSIENT_ERROR, source, null, code, null);
                    }
                    return new LookupResult(LookupStatus.NOT_FOUND, source, null, code, null);
                }
                OpenFoodFactsProductResponse body = response.body();
                if (body != null && body.getStatus() == 1 && body.getProduct() != null) {
                    return new LookupResult(LookupStatus.FOUND, source, body.getProduct(), response.code(), null);
                }
                // Status != 1 or product == null: try next database in fallback order.
            } catch (IOException e) {
                return new LookupResult(LookupStatus.TRANSIENT_ERROR, source, null, 0, e);
            } catch (Exception e) {
                return new LookupResult(LookupStatus.TRANSIENT_ERROR, source, null, 0, e);
            }
        }
        return new LookupResult(LookupStatus.NOT_FOUND, null, null, 404, null);
    }

    /**
     * Asynchronously resolves a barcode across OFF -> OPFF -> OBF -> OPF.
     * Returns a handle that cancels the in-flight call and prevents further fallback requests.
     */
    @NonNull
    public static CancellableLookup fetchProductWithFallback(@Nullable Context context,
                                                             @Nullable String barcode,
                                                             @NonNull String fields,
                                                             @NonNull LookupCallback callback) {
        if (!canFetchFromApi(context, barcode)) {
            callback.onComplete(new LookupResult(LookupStatus.DISABLED_OR_INVALID, null, null, 0, null));
            return () -> {};
        }
        return fetchProductWithFallback(
                barcode.trim(),
                fields,
                OpenFactsSource.fallbackOrder(),
                source -> getClient(source).create(OpenFoodFactsApiService.class),
                callback
        );
    }

    @NonNull
    public static CancellableLookup fetchProductWithFallback(@NonNull String barcode,
                                                             @NonNull String fields,
                                                             @NonNull List<OpenFactsSource> sources,
                                                             @NonNull ApiServiceFactory factory,
                                                             @NonNull LookupCallback callback) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicReference<Call<OpenFoodFactsProductResponse>> activeCall = new AtomicReference<>();

        enqueueNextSource(barcode, fields, sources, 0, factory, cancelled, activeCall, callback);

        return () -> {
            cancelled.set(true);
            Call<OpenFoodFactsProductResponse> call = activeCall.getAndSet(null);
            if (call != null) {
                call.cancel();
            }
        };
    }

    private static void enqueueNextSource(@NonNull String barcode,
                                          @NonNull String fields,
                                          @NonNull List<OpenFactsSource> sources,
                                          int index,
                                          @NonNull ApiServiceFactory factory,
                                          @NonNull AtomicBoolean cancelled,
                                          @NonNull AtomicReference<Call<OpenFoodFactsProductResponse>> activeCall,
                                          @NonNull LookupCallback callback) {
        if (cancelled.get()) {
            return;
        }
        if (index >= sources.size()) {
            callback.onComplete(new LookupResult(LookupStatus.NOT_FOUND, null, null, 404, null));
            return;
        }

        OpenFactsSource source = sources.get(index);
        OpenFoodFactsApiService service = factory.create(source);
        if (service == null) {
            enqueueNextSource(barcode, fields, sources, index + 1, factory, cancelled, activeCall, callback);
            return;
        }

        Call<OpenFoodFactsProductResponse> call = service.getProductByBarcode(barcode, fields);
        activeCall.set(call);
        call.enqueue(new Callback<OpenFoodFactsProductResponse>() {
            @Override
            public void onResponse(@NonNull Call<OpenFoodFactsProductResponse> call,
                                   @NonNull Response<OpenFoodFactsProductResponse> response) {
                if (cancelled.get()) {
                    return;
                }
                if (!response.isSuccessful()) {
                    int code = response.code();
                    if (code == 404) {
                        enqueueNextSource(barcode, fields, sources, index + 1, factory, cancelled, activeCall, callback);
                        return;
                    }
                    if (code == 429 || code >= 500) {
                        callback.onComplete(new LookupResult(LookupStatus.TRANSIENT_ERROR, source, null, code, null));
                        return;
                    }
                    callback.onComplete(new LookupResult(LookupStatus.NOT_FOUND, source, null, code, null));
                    return;
                }
                OpenFoodFactsProductResponse body = response.body();
                if (body != null && body.getStatus() == 1 && body.getProduct() != null) {
                    callback.onComplete(new LookupResult(LookupStatus.FOUND, source, body.getProduct(), response.code(), null));
                    return;
                }
                enqueueNextSource(barcode, fields, sources, index + 1, factory, cancelled, activeCall, callback);
            }

            @Override
            public void onFailure(@NonNull Call<OpenFoodFactsProductResponse> call, @NonNull Throwable t) {
                if (cancelled.get() || call.isCanceled()) {
                    return;
                }
                callback.onComplete(new LookupResult(LookupStatus.TRANSIENT_ERROR, source, null, 0, t));
            }
        });
    }
}
