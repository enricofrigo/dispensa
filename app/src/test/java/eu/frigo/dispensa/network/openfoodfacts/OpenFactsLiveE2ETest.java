package eu.frigo.dispensa.network.openfoodfacts;

import org.junit.Assume;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Live E2E test verifying fallback lookup across all 4 Open Facts databases
 * using real barcodes found online.
 *
 * Run explicitly with:
 * {@code ./gradlew :app:testPlayDebugUnitTest --tests "eu.frigo.dispensa.network.openfoodfacts.OpenFactsLiveE2ETest" -Popenfacts.live.test=true}
 */
public class OpenFactsLiveE2ETest {

    private static final String BARCODE_OFF_NOCCIOLATA = "8001505005707";
    private static final String BARCODE_OPFF_PEDIGREE = "5010394133852";
    private static final String BARCODE_OBF_SHAMPOO = "8720181429675";
    private static final String BARCODE_OPF_TOILET_PAPER = "9100000112688";

    private static void requireLiveEnabled() {
        boolean enabled = Boolean.parseBoolean(System.getProperty("openfacts.live.test", "false"));
        Assume.assumeTrue("Skipping live Open Facts E2E test (pass -Popenfacts.live.test=true to enable)", enabled);
    }

    @Test
    public void live_resolvesFoodBarcodeFromOpenFoodFacts() {
        requireLiveEnabled();
        OpenFoodFactsRetrofitClient.LookupResult result =
                OpenFoodFactsRetrofitClient.fetchProductWithFallbackSync(
                        null,
                        BARCODE_OFF_NOCCIOLATA,
                        "product_name_it,product_name_en,product_name,image_front_url,image_url,categories_tags"
                );

        assertTrue("Expected OFF product to be found, got " + result.status, result.isFound());
        assertEquals(OpenFactsSource.OPEN_FOOD_FACTS, result.source);
        assertFalse(result.isNonFoodSource());
        assertNotNull(result.product);
        assertNotNull(result.product.getLocalizedProductName());
    }

    @Test
    public void live_fallsBackToOpenPetFoodFacts() {
        requireLiveEnabled();
        OpenFoodFactsRetrofitClient.LookupResult result =
                OpenFoodFactsRetrofitClient.fetchProductWithFallbackSync(
                        null,
                        BARCODE_OPFF_PEDIGREE,
                        "product_name_it,product_name_en,product_name,image_front_url,image_url,categories_tags"
                );

        assertTrue("Expected OPFF product to be found, got " + result.status, result.isFound());
        assertEquals(OpenFactsSource.OPEN_PET_FOOD_FACTS, result.source);
        assertFalse(result.isNonFoodSource());
        assertNotNull(result.product);
        assertNotNull(result.product.getProductName());
        assertFalse(result.product.getProductName().trim().isEmpty());
    }

    @Test
    public void live_fallsBackToOpenBeautyFactsAndFlagsNonFood() {
        requireLiveEnabled();
        OpenFoodFactsRetrofitClient.LookupResult result =
                OpenFoodFactsRetrofitClient.fetchProductWithFallbackSync(
                        null,
                        BARCODE_OBF_SHAMPOO,
                        "product_name_it,product_name_en,product_name,image_front_url,image_url,categories_tags"
                );

        assertTrue("Expected OBF product to be found, got " + result.status, result.isFound());
        assertEquals(OpenFactsSource.OPEN_BEAUTY_FACTS, result.source);
        assertTrue(result.isNonFoodSource());
        assertNotNull(result.product);
        assertNotNull(result.product.getProductName());
        assertFalse(result.product.getProductName().trim().isEmpty());
    }

    @Test
    public void live_fallsBackToOpenProductsFactsAndFlagsNonFood() {
        requireLiveEnabled();
        OpenFoodFactsRetrofitClient.LookupResult result =
                OpenFoodFactsRetrofitClient.fetchProductWithFallbackSync(
                        null,
                        BARCODE_OPF_TOILET_PAPER,
                        "product_name_it,product_name_en,product_name,image_front_url,image_url,categories_tags"
                );

        assertTrue("Expected OPF product to be found, got " + result.status, result.isFound());
        assertEquals(OpenFactsSource.OPEN_PRODUCTS_FACTS, result.source);
        assertTrue(result.isNonFoodSource());
        assertNotNull(result.product);
        assertNotNull(result.product.getProductName());
        assertFalse(result.product.getProductName().trim().isEmpty());
    }
}
