package eu.frigo.dispensa.deeplink;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;
import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.util.LocationFormatter;

/**
 * Resolves a human-spoken or deep-link location string (e.g. "Frigo", "Frigorifero", "FRIDGE",
 * "Cantina") to the matching {@link StorageLocation#internalKey} in the active pantry,
 * falling back to the pantry's default location.
 */
public final class LocationResolver {

    private static final Map<String, String> BUILTIN_ALIASES = new HashMap<>();

    static {
        // Fridge aliases (IT, EN, DE, PT, EL, RU, CS)
        BUILTIN_ALIASES.put("fridge", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_ALIASES.put("refrigerator", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_ALIASES.put("frigo", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_ALIASES.put("frigorifero", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_ALIASES.put("kuhlschrank", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_ALIASES.put("geladeira", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_ALIASES.put("lednice", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_ALIASES.put("lednicka", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_ALIASES.put("chladnicka", PredefinedData.LOCATION_FRIDGE);

        // Freezer aliases
        BUILTIN_ALIASES.put("freezer", PredefinedData.LOCATION_FREEZER);
        BUILTIN_ALIASES.put("congelatore", PredefinedData.LOCATION_FREEZER);
        BUILTIN_ALIASES.put("congelador", PredefinedData.LOCATION_FREEZER);
        BUILTIN_ALIASES.put("gefrierschrank", PredefinedData.LOCATION_FREEZER);
        BUILTIN_ALIASES.put("tiefkuhler", PredefinedData.LOCATION_FREEZER);
        BUILTIN_ALIASES.put("mrazak", PredefinedData.LOCATION_FREEZER);
        BUILTIN_ALIASES.put("mraznicka", PredefinedData.LOCATION_FREEZER);

        // Pantry aliases
        BUILTIN_ALIASES.put("pantry", PredefinedData.LOCATION_PANTRY);
        BUILTIN_ALIASES.put("dispensa", PredefinedData.LOCATION_PANTRY);
        BUILTIN_ALIASES.put("despensa", PredefinedData.LOCATION_PANTRY);
        BUILTIN_ALIASES.put("vorratskammer", PredefinedData.LOCATION_PANTRY);
        BUILTIN_ALIASES.put("speisekammer", PredefinedData.LOCATION_PANTRY);
        BUILTIN_ALIASES.put("spiz", PredefinedData.LOCATION_PANTRY);
        BUILTIN_ALIASES.put("spajz", PredefinedData.LOCATION_PANTRY);
    }

    private LocationResolver() {
    }

    @NonNull
    public static String resolveInternalKey(
            @Nullable Context context,
            @Nullable String rawLocation,
            @Nullable List<StorageLocation> availableLocations) {
        String normalizedInput = SyntheticBarcodeGenerator.normalizeName(rawLocation);
        if (!normalizedInput.isEmpty() && availableLocations != null && !availableLocations.isEmpty()) {
            // 1. Exact match on internalKey, custom name, or localized predefined name
            for (StorageLocation loc : availableLocations) {
                if (loc == null) continue;
                if (matchesLocation(context, loc, normalizedInput)) {
                    return loc.getInternalKey();
                }
            }
            // 2. Built-in multilingual voice aliases (e.g. "frigorifero" -> FRIDGE)
            String aliasKey = BUILTIN_ALIASES.get(normalizedInput);
            if (aliasKey != null) {
                for (StorageLocation loc : availableLocations) {
                    if (loc != null && aliasKey.equalsIgnoreCase(loc.getInternalKey())) {
                        return loc.getInternalKey();
                    }
                }
            }
        }

        return resolveDefaultInternalKey(availableLocations);
    }

    private static boolean matchesLocation(
            @Nullable Context context,
            @NonNull StorageLocation loc,
            @NonNull String normalizedInput) {
        if (normalizedInput.equals(SyntheticBarcodeGenerator.normalizeName(loc.getInternalKey()))) {
            return true;
        }
        if (normalizedInput.equals(SyntheticBarcodeGenerator.normalizeName(loc.getName()))) {
            return true;
        }
        if (context != null && loc.isPredefined()) {
            String localized = LocationFormatter.getLocalizedName(context, loc);
            if (normalizedInput.equals(SyntheticBarcodeGenerator.normalizeName(localized))) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    public static String resolveDefaultInternalKey(@Nullable List<StorageLocation> availableLocations) {
        if (availableLocations != null) {
            for (StorageLocation loc : availableLocations) {
                if (loc != null && loc.isDefault() && loc.getInternalKey() != null) {
                    return loc.getInternalKey();
                }
            }
            for (StorageLocation loc : availableLocations) {
                if (loc != null && PredefinedData.LOCATION_PANTRY.equals(loc.getInternalKey())) {
                    return PredefinedData.LOCATION_PANTRY;
                }
            }
            for (StorageLocation loc : availableLocations) {
                if (loc != null && loc.getInternalKey() != null) {
                    return loc.getInternalKey();
                }
            }
        }
        return PredefinedData.LOCATION_PANTRY;
    }
}
