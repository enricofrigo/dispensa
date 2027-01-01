package eu.frigo.dispensa.network.openfoodfacts;

import androidx.annotation.NonNull;

import com.google.gson.Gson;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import eu.frigo.dispensa.network.openfoodfacts.model.OpenFoodFactsProductResponse;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.ResponseBody;
import okio.Timeout;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class OpenFactsFallbackTest {

    private static final Gson GSON = new Gson();

    private static OpenFoodFactsProductResponse foundResponse(String name) {
        String json = "{\"status\":1,\"product\":{\"product_name\":\"" + name + "\"}}";
        return GSON.fromJson(json, OpenFoodFactsProductResponse.class);
    }

    private static OpenFoodFactsProductResponse notFoundBodyResponse() {
        return GSON.fromJson("{\"status\":0}", OpenFoodFactsProductResponse.class);
    }

    private static Call<OpenFoodFactsProductResponse> callOf(Response<OpenFoodFactsProductResponse> response) {
        return new FakeCall<>(response, null);
    }

    private static Call<OpenFoodFactsProductResponse> failingCall(Throwable error) {
        return new FakeCall<>(null, error);
    }

    private static Response<OpenFoodFactsProductResponse> http404() {
        return Response.error(404, ResponseBody.create(MediaType.get("application/json"), "{}"));
    }

    private static Response<OpenFoodFactsProductResponse> http500() {
        return Response.error(500, ResponseBody.create(MediaType.get("application/json"), "{}"));
    }

    @Test
    public void fallbackOrder_isOffThenOpffThenObfThenOpf() {
        List<OpenFactsSource> order = OpenFactsSource.fallbackOrder();
        assertEquals(4, order.size());
        assertEquals(OpenFactsSource.OPEN_FOOD_FACTS, order.get(0));
        assertEquals(OpenFactsSource.OPEN_PET_FOOD_FACTS, order.get(1));
        assertEquals(OpenFactsSource.OPEN_BEAUTY_FACTS, order.get(2));
        assertEquals(OpenFactsSource.OPEN_PRODUCTS_FACTS, order.get(3));

        assertFalse(OpenFactsSource.OPEN_FOOD_FACTS.isNonFood());
        assertFalse(OpenFactsSource.OPEN_PET_FOOD_FACTS.isNonFood());
        assertTrue(OpenFactsSource.OPEN_BEAUTY_FACTS.isNonFood());
        assertTrue(OpenFactsSource.OPEN_PRODUCTS_FACTS.isNonFood());
    }

    @Test
    public void syncFallback_fallsBackThroughAllDatabasesToOpenProductsFacts() {
        List<OpenFactsSource> called = new ArrayList<>();
        Map<OpenFactsSource, Call<OpenFoodFactsProductResponse>> map = new EnumMap<>(OpenFactsSource.class);
        map.put(OpenFactsSource.OPEN_FOOD_FACTS, callOf(http404()));
        map.put(OpenFactsSource.OPEN_PET_FOOD_FACTS, callOf(Response.success(notFoundBodyResponse())));
        map.put(OpenFactsSource.OPEN_BEAUTY_FACTS, callOf(http404()));
        map.put(OpenFactsSource.OPEN_PRODUCTS_FACTS, callOf(Response.success(foundResponse("Carta igienica"))));

        OpenFoodFactsRetrofitClient.LookupResult result =
                OpenFoodFactsRetrofitClient.fetchProductWithFallbackSync(
                        "9100000112688",
                        "product_name",
                        OpenFactsSource.fallbackOrder(),
                        source -> (barcode, fields) -> {
                            called.add(source);
                            return map.get(source);
                        }
                );

        assertTrue(result.isFound());
        assertEquals(OpenFactsSource.OPEN_PRODUCTS_FACTS, result.source);
        assertTrue(result.isNonFoodSource());
        assertNotNull(result.product);
        assertEquals("Carta igienica", result.product.getProductName());
        assertEquals(OpenFactsSource.fallbackOrder(), called);
    }

    @Test
    public void syncFallback_stopsOnPetFoodFactsAndMarksAsFood() {
        List<OpenFactsSource> called = new ArrayList<>();
        OpenFoodFactsRetrofitClient.LookupResult result =
                OpenFoodFactsRetrofitClient.fetchProductWithFallbackSync(
                        "5010394133852",
                        "product_name",
                        OpenFactsSource.fallbackOrder(),
                        source -> (barcode, fields) -> {
                            called.add(source);
                            if (source == OpenFactsSource.OPEN_FOOD_FACTS) {
                                return callOf(http404());
                            }
                            if (source == OpenFactsSource.OPEN_PET_FOOD_FACTS) {
                                return callOf(Response.success(foundResponse("Pedigree Biscrok")));
                            }
                            throw new AssertionError("Should not query " + source);
                        }
                );

        assertTrue(result.isFound());
        assertEquals(OpenFactsSource.OPEN_PET_FOOD_FACTS, result.source);
        assertFalse(result.isNonFoodSource());
        assertEquals(2, called.size());
    }

    @Test
    public void syncFallback_doesNotFallbackOnNetworkError() {
        List<OpenFactsSource> called = new ArrayList<>();
        OpenFoodFactsRetrofitClient.LookupResult result =
                OpenFoodFactsRetrofitClient.fetchProductWithFallbackSync(
                        "9100000112688",
                        "product_name",
                        OpenFactsSource.fallbackOrder(),
                        source -> (barcode, fields) -> {
                            called.add(source);
                            return failingCall(new IOException("No internet"));
                        }
                );

        assertFalse(result.isFound());
        assertEquals(OpenFoodFactsRetrofitClient.LookupStatus.TRANSIENT_ERROR, result.status);
        assertEquals(OpenFactsSource.OPEN_FOOD_FACTS, result.source);
        assertEquals(1, called.size());
    }

    @Test
    public void syncFallback_doesNotFallbackOnHttp500() {
        List<OpenFactsSource> called = new ArrayList<>();
        OpenFoodFactsRetrofitClient.LookupResult result =
                OpenFoodFactsRetrofitClient.fetchProductWithFallbackSync(
                        "9100000112688",
                        "product_name",
                        OpenFactsSource.fallbackOrder(),
                        source -> (barcode, fields) -> {
                            called.add(source);
                            return callOf(http500());
                        }
                );

        assertFalse(result.isFound());
        assertEquals(OpenFoodFactsRetrofitClient.LookupStatus.TRANSIENT_ERROR, result.status);
        assertEquals(500, result.httpCode);
        assertEquals(1, called.size());
    }

    @Test
    public void asyncFallback_findsOpenBeautyFactsAndMarksNonFood() {
        List<OpenFactsSource> called = new ArrayList<>();
        AtomicReference<OpenFoodFactsRetrofitClient.LookupResult> captured = new AtomicReference<>();

        OpenFoodFactsRetrofitClient.fetchProductWithFallback(
                "8720181429675",
                "product_name",
                OpenFactsSource.fallbackOrder(),
                source -> (barcode, fields) -> {
                    called.add(source);
                    if (source == OpenFactsSource.OPEN_BEAUTY_FACTS) {
                        return callOf(Response.success(foundResponse("Men Shampoo")));
                    }
                    return callOf(http404());
                },
                captured::set
        );

        OpenFoodFactsRetrofitClient.LookupResult result = captured.get();
        assertNotNull(result);
        assertTrue(result.isFound());
        assertEquals(OpenFactsSource.OPEN_BEAUTY_FACTS, result.source);
        assertTrue(result.isNonFoodSource());
        assertEquals(3, called.size());
    }

    @Test
    public void syncFallback_returnsNotFoundWhenMissingEverywhere() {
        OpenFoodFactsRetrofitClient.LookupResult result =
                OpenFoodFactsRetrofitClient.fetchProductWithFallbackSync(
                        "0000000000000",
                        "product_name",
                        OpenFactsSource.fallbackOrder(),
                        source -> (barcode, fields) -> callOf(http404())
                );

        assertFalse(result.isFound());
        assertEquals(OpenFoodFactsRetrofitClient.LookupStatus.NOT_FOUND, result.status);
        assertNull(result.source);
    }

    private static final class FakeCall<T> implements Call<T> {
        private final Response<T> response;
        private final Throwable error;
        private boolean executed;
        private boolean canceled;

        FakeCall(Response<T> response, Throwable error) {
            this.response = response;
            this.error = error;
        }

        @NonNull
        @Override
        public Response<T> execute() throws IOException {
            executed = true;
            if (error != null) {
                if (error instanceof IOException) throw (IOException) error;
                throw new RuntimeException(error);
            }
            return response;
        }

        @Override
        public void enqueue(@NonNull Callback<T> callback) {
            executed = true;
            if (canceled) return;
            if (error != null) {
                callback.onFailure(this, error);
            } else {
                callback.onResponse(this, response);
            }
        }

        @Override
        public boolean isExecuted() {
            return executed;
        }

        @Override
        public void cancel() {
            canceled = true;
        }

        @Override
        public boolean isCanceled() {
            return canceled;
        }

        @NonNull
        @Override
        public Call<T> clone() {
            return new FakeCall<>(response, error);
        }

        @NonNull
        @Override
        public Request request() {
            return new Request.Builder().url("https://world.openfoodfacts.org/").build();
        }

        @NonNull
        @Override
        public Timeout timeout() {
            return Timeout.NONE;
        }
    }
}
