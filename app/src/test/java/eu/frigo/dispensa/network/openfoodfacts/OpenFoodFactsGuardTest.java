package eu.frigo.dispensa.network.openfoodfacts;

import org.junit.Test;

import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OpenFoodFactsGuardTest {

    @Test
    public void canFetchFromApi_blocksSyntheticBarcodes() {
        String synthetic = SyntheticBarcodeGenerator.generate("Pane fresco");
        assertFalse(OpenFoodFactsRetrofitClient.canFetchFromApi(null, synthetic));
        assertFalse(OpenFoodFactsRetrofitClient.canFetchFromApi(null, "LOCAL_0123456789AB"));
    }

    @Test
    public void canFetchFromApi_blocksBlankAndNullBarcodes() {
        assertFalse(OpenFoodFactsRetrofitClient.canFetchFromApi(null, null));
        assertFalse(OpenFoodFactsRetrofitClient.canFetchFromApi(null, ""));
        assertFalse(OpenFoodFactsRetrofitClient.canFetchFromApi(null, "   "));
    }

    @Test
    public void canFetchFromApi_allowsStandardEanBarcode() {
        assertTrue(OpenFoodFactsRetrofitClient.canFetchFromApi(null, "8001505005707"));
    }
}
