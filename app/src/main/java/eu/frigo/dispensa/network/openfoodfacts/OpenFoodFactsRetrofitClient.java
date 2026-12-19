package eu.frigo.dispensa.network.openfoodfacts;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheManager;
import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;
import eu.frigo.dispensa.ui.SettingsFragment;
import okhttp3.ConnectionSpec;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class OpenFoodFactsRetrofitClient {

    private static final String OPEN_FOOD_FACTS_BASE_URL = "https://world.openfoodfacts.org/";
    private static Retrofit retrofitInstance = null;

    public static synchronized Retrofit getClient() {
        if (retrofitInstance == null) {
            OkHttpClient okHttpClient = new OkHttpClient.Builder()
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

            retrofitInstance = new Retrofit.Builder()
                    .baseUrl(OPEN_FOOD_FACTS_BASE_URL)
                    .client(okHttpClient)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
        }
        return retrofitInstance;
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
        if (!isOpenFoodFactsApiEnabled(context)) return null;
        return getClient().create(OpenFoodFactsApiService.class);
    }
}
