package eu.frigo.dispensa.util;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Calendar;
import java.util.Locale;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.category.PredefinedCategories;
import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.data.storage.StorageLocation;

/**
 * Pure helper methods for category display naming, storage-type resolution,
 * and shelf-life expiry date calculations.
 */
public final class CategoryShelfLifeHelper {

    public static final String[] COLOR_PRESETS = {
            "#2E6B4E", // Primary green
            "#6A994E", // Olive green
            "#3D6373", // Slate blue
            "#C86D51", // Terracotta
            "#B54848", // Deep red
            "#E09F3E", // Amber
            "#D4A373", // Sand
            "#7F5539", // Brown
            "#5E548E", // Muted purple
            "#6C757D"  // Neutral gray
    };

    private CategoryShelfLifeHelper() {
    }

    @Nullable
    public static String resolveStorageType(@Nullable StorageLocation location) {
        if (location == null) {
            return null;
        }
        if (location.storageType != null && !location.storageType.trim().isEmpty()) {
            return location.storageType.trim().toUpperCase(Locale.ROOT);
        }
        if (PredefinedData.LOCATION_FREEZER.equals(location.internalKey)) {
            return StorageLocation.TYPE_FREEZER;
        }
        if (PredefinedData.LOCATION_FRIDGE.equals(location.internalKey)) {
            return StorageLocation.TYPE_FRIDGE;
        }
        if (PredefinedData.LOCATION_PANTRY.equals(location.internalKey)) {
            return StorageLocation.TYPE_PANTRY;
        }
        return null;
    }

    @Nullable
    public static Integer resolveShelfLifeDays(@Nullable CategoryDefinition category, @Nullable StorageLocation location) {
        if (category == null) {
            return null;
        }
        return category.getShelfLifeDaysForStorageType(resolveStorageType(location));
    }

    public static long computeExpiryDateMillis(long baseTimestampMillis, int shelfLifeDays) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(baseTimestampMillis);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_YEAR, shelfLifeDays);
        return cal.getTimeInMillis();
    }

    @NonNull
    public static String getLocalizedDisplayName(@NonNull Context context, @NonNull CategoryDefinition category) {
        if (category.tagName != null) {
            switch (category.tagName.toLowerCase(Locale.ROOT)) {
                case PredefinedCategories.TAG_BAKERY:
                    return context.getString(R.string.category_preset_bakery);
                case PredefinedCategories.TAG_MINCED_MEAT:
                    return context.getString(R.string.category_preset_minced_meat);
                case PredefinedCategories.TAG_POULTRY:
                    return context.getString(R.string.category_preset_poultry);
                case PredefinedCategories.TAG_MEAT:
                    return context.getString(R.string.category_preset_meat);
                case PredefinedCategories.TAG_FISH:
                    return context.getString(R.string.category_preset_fish);
                case PredefinedCategories.TAG_VEGETABLES:
                    return context.getString(R.string.category_preset_vegetables);
                case PredefinedCategories.TAG_FRUITS:
                    return context.getString(R.string.category_preset_fruits);
                case PredefinedCategories.TAG_PREPARED_MEALS:
                    return context.getString(R.string.category_preset_prepared_meals);
                default:
                    break;
            }
        }
        if (category.displayNameIt != null && !category.displayNameIt.trim().isEmpty()) {
            return category.displayNameIt.trim();
        }
        return stripLanguagePrefix(category.tagName);
    }

    @NonNull
    public static String stripLanguagePrefix(@Nullable String tagName) {
        if (tagName == null) {
            return "";
        }
        int colonIdx = tagName.indexOf(':');
        if (colonIdx > 0 && colonIdx + 1 < tagName.length()) {
            return tagName.substring(colonIdx + 1).trim();
        }
        return tagName.trim();
    }

    @NonNull
    public static String formatShelfLifeShort(@NonNull Context context, int days) {
        if (days > 0 && days % 30 == 0) {
            int months = days / 30;
            return context.getString(R.string.category_shelf_life_months_short, months);
        }
        return context.getString(R.string.category_shelf_life_days_short, days);
    }
}
