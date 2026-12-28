package eu.frigo.dispensa.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;

/**
 * Pure helper that evaluates whether a product matches a search query by
 * name, barcode, or attached category tags.
 */
public final class ProductSearchMatcher {

    private static final Pattern LANG_PREFIX_PATTERN = Pattern.compile("^[a-z]{2}:");

    private ProductSearchMatcher() {
    }

    public static boolean matches(@Nullable ProductWithCategoryDefinitions item, @Nullable String rawQuery) {
        return matches(item, rawQuery, Locale.getDefault());
    }

    public static boolean matches(
            @Nullable ProductWithCategoryDefinitions item,
            @Nullable String rawQuery,
            @NonNull Locale locale) {
        String query = rawQuery == null ? "" : rawQuery.trim().toLowerCase(locale);
        if (query.isEmpty()) {
            return true;
        }
        if (item == null || item.product == null) {
            return false;
        }

        if (containsIgnoreCase(item.product.getProductName(), query, locale)) {
            return true;
        }
        if (containsIgnoreCase(item.product.getBarcode(), query, locale)) {
            return true;
        }
        return matchesCategories(item.categoryDefinitions, query, locale);
    }

    private static boolean matchesCategories(
            @Nullable List<CategoryDefinition> categories,
            @NonNull String normalizedQuery,
            @NonNull Locale locale) {
        if (categories == null || categories.isEmpty()) {
            return false;
        }
        boolean queryHasPrefixSeparator = normalizedQuery.contains(":");
        for (CategoryDefinition category : categories) {
            if (category == null) {
                continue;
            }
            if (category.getTagName() != null) {
                String tagLower = category.getTagName().trim().toLowerCase(locale);
                String candidate = queryHasPrefixSeparator
                        ? tagLower
                        : LANG_PREFIX_PATTERN.matcher(tagLower).replaceFirst("");
                if (candidate.contains(normalizedQuery)) {
                    return true;
                }
            }
            if (containsIgnoreCase(category.getDisplayNameIt(), normalizedQuery, locale)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsIgnoreCase(
            @Nullable String value,
            @NonNull String normalizedQuery,
            @NonNull Locale locale) {
        return value != null && value.toLowerCase(locale).contains(normalizedQuery);
    }
}
