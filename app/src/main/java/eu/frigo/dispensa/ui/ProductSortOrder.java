package eu.frigo.dispensa.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.data.product.Product;

/**
 * Defines supported sort orders for product lists, along with pure,
 * deterministic comparators and SharedPreferences key mapping.
 */
public enum ProductSortOrder {
    EXPIRY_ASC("expiry_asc"),
    NAME_ASC("name_asc"),
    REMAINING_ASC("remaining_asc"),
    QUANTITY_ASC("quantity_asc");

    public static final String PREF_KEY = "product_sort_order";

    private final String prefValue;

    ProductSortOrder(@NonNull String prefValue) {
        this.prefValue = prefValue;
    }

    @NonNull
    public String getPrefValue() {
        return prefValue;
    }

    @NonNull
    public static ProductSortOrder fromPrefValue(@Nullable String rawValue) {
        if (rawValue != null) {
            for (ProductSortOrder order : values()) {
                if (order.prefValue.equalsIgnoreCase(rawValue.trim())) {
                    return order;
                }
            }
        }
        return EXPIRY_ASC;
    }

    public void sort(@NonNull List<ProductWithCategoryDefinitions> items) {
        sort(items, Locale.getDefault());
    }

    public void sort(@NonNull List<ProductWithCategoryDefinitions> items, @NonNull Locale locale) {
        items.sort(comparator(locale));
    }

    @NonNull
    public Comparator<ProductWithCategoryDefinitions> comparator(@NonNull Locale locale) {
        return (a, b) -> {
            Product pa = a != null ? a.product : null;
            Product pb = b != null ? b.product : null;
            if (pa == pb) return 0;
            if (pa == null) return 1;
            if (pb == null) return -1;

            int cmp;
            switch (this) {
                case NAME_ASC:
                    cmp = compareNames(pa, pb, locale);
                    if (cmp != 0) return cmp;
                    return compareExpiry(pa, pb);
                case REMAINING_ASC:
                    cmp = Integer.compare(pa.getRemainingPercentage(), pb.getRemainingPercentage());
                    if (cmp != 0) return cmp;
                    cmp = compareExpiry(pa, pb);
                    if (cmp != 0) return cmp;
                    return compareNames(pa, pb, locale);
                case QUANTITY_ASC:
                    cmp = Integer.compare(pa.getQuantity(), pb.getQuantity());
                    if (cmp != 0) return cmp;
                    cmp = compareExpiry(pa, pb);
                    if (cmp != 0) return cmp;
                    return compareNames(pa, pb, locale);
                case EXPIRY_ASC:
                default:
                    cmp = compareExpiry(pa, pb);
                    if (cmp != 0) return cmp;
                    return compareNames(pa, pb, locale);
            }
        };
    }

    private static int compareExpiry(@NonNull Product a, @NonNull Product b) {
        Long expA = normalizeExpiry(a.getActualExpiryTimestamp());
        Long expB = normalizeExpiry(b.getActualExpiryTimestamp());
        if (expA == null && expB == null) return 0;
        if (expA == null) return 1;
        if (expB == null) return -1;
        return Long.compare(expA, expB);
    }

    @Nullable
    private static Long normalizeExpiry(@Nullable Long ts) {
        return (ts != null && ts > 0) ? ts : null;
    }

    private static int compareNames(@NonNull Product a, @NonNull Product b, @NonNull Locale locale) {
        String nameA = normalizeName(a.getProductName(), locale);
        String nameB = normalizeName(b.getProductName(), locale);
        if (nameA == null && nameB == null) return 0;
        if (nameA == null) return 1;
        if (nameB == null) return -1;
        return nameA.compareTo(nameB);
    }

    @Nullable
    private static String normalizeName(@Nullable String name, @NonNull Locale locale) {
        if (name == null) return null;
        String trimmed = name.trim();
        return trimmed.isEmpty() ? null : trimmed.toLowerCase(locale);
    }
}
