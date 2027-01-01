package eu.frigo.dispensa.network.openfoodfacts;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Supported databases in the Open Food Facts family.
 * All share the exact same v2 JSON product API schema.
 */
public enum OpenFactsSource {
    OPEN_FOOD_FACTS("https://world.openfoodfacts.org/", "Open Food Facts", false),
    OPEN_PET_FOOD_FACTS("https://world.openpetfoodfacts.org/", "Open Pet Food Facts", false),
    OPEN_BEAUTY_FACTS("https://world.openbeautyfacts.org/", "Open Beauty Facts", true),
    OPEN_PRODUCTS_FACTS("https://world.openproductsfacts.org/", "Open Products Facts", true);

    private static final List<OpenFactsSource> FALLBACK_ORDER = Collections.unmodifiableList(Arrays.asList(
            OPEN_FOOD_FACTS,
            OPEN_PET_FOOD_FACTS,
            OPEN_BEAUTY_FACTS,
            OPEN_PRODUCTS_FACTS
    ));

    private final String baseUrl;
    private final String displayName;
    private final boolean nonFood;

    OpenFactsSource(@NonNull String baseUrl, @NonNull String displayName, boolean nonFood) {
        this.baseUrl = baseUrl;
        this.displayName = displayName;
        this.nonFood = nonFood;
    }

    @NonNull
    public String getBaseUrl() {
        return baseUrl;
    }

    @NonNull
    public String getDisplayName() {
        return displayName;
    }

    /**
     * @return {@code true} for non-food catalogs (Open Beauty Facts, Open Products Facts)
     *         where expiry date should default to "no expiry".
     */
    public boolean isNonFood() {
        return nonFood;
    }

    @NonNull
    public static List<OpenFactsSource> fallbackOrder() {
        return FALLBACK_ORDER;
    }
}
