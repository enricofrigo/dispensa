package eu.frigo.dispensa.util;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.data.storage.StorageLocation;

public class LocationFormatter {

    public static final String HIERARCHY_SEPARATOR = " > ";

    public static String getDisplayLocationName(Context context, String locationKey) {
        return switch (locationKey) {
            case PredefinedData.LOCATION_FRIDGE -> context.getString(R.string.default_location_fridge_entry);
            case PredefinedData.LOCATION_FREEZER -> context.getString(R.string.default_location_freezer_entry);
            case PredefinedData.LOCATION_PANTRY -> context.getString(R.string.default_location_pantry_entry);
            case PredefinedData.LOCATION_ALL -> context.getString(R.string.tab_title_all_products);
            default -> null;
        };
    }

    public static Integer getDisplayLocationIcon(String internalKey) {
        return switch (internalKey) {
            case PredefinedData.LOCATION_ALL -> R.drawable.location_home_24px;
            case PredefinedData.LOCATION_PANTRY -> R.drawable.pantry_24px;
            case PredefinedData.LOCATION_FRIDGE -> R.drawable.ic_fridge;
            case PredefinedData.LOCATION_FREEZER -> R.drawable.freezer_24;
            default -> null;
        };
    }

    public static String getLocalizedName(Context context, StorageLocation location) {
        if (location.isPredefined()) {
            return getDisplayLocationName(context, location.getInternalKey());
        } else {
            return location.getName();
        }
    }

    public static Integer getIcon(StorageLocation location) {
        if (location == null) {
            return null;
        }
        Integer customIcon = LocationIconCatalog.resolveIconRes(location.getIconKey());
        if (customIcon != null) {
            return customIcon;
        }
        if (location.isPredefined()) {
            return getDisplayLocationIcon(location.getInternalKey());
        }
        return null;
    }

    @Nullable
    public static String getEffectiveParentKey(@Nullable StorageLocation location, @Nullable List<StorageLocation> allLocations) {
        if (location == null || !location.isSubLocation() || allLocations == null) {
            return null;
        }
        String parentKey = location.getParentKey();
        if (parentKey.equals(location.getInternalKey())) {
            return null;
        }
        for (StorageLocation candidate : allLocations) {
            if (candidate != null
                    && parentKey.equals(candidate.getInternalKey())
                    && !candidate.isSubLocation()) {
                return parentKey;
            }
        }
        return null;
    }

    @Nullable
    public static StorageLocation findParent(@Nullable StorageLocation location, @Nullable List<StorageLocation> allLocations) {
        String effectiveParentKey = getEffectiveParentKey(location, allLocations);
        if (effectiveParentKey == null || allLocations == null) {
            return null;
        }
        for (StorageLocation candidate : allLocations) {
            if (candidate != null && effectiveParentKey.equals(candidate.getInternalKey())) {
                return candidate;
            }
        }
        return null;
    }

    @NonNull
    public static String getHierarchicalName(
            @NonNull Context context,
            @NonNull StorageLocation location,
            @Nullable List<StorageLocation> allLocations) {
        String ownName = getLocalizedName(context, location);
        StorageLocation parent = findParent(location, allLocations);
        if (parent != null) {
            String parentName = getLocalizedName(context, parent);
            if (parentName != null && !parentName.isEmpty()) {
                return parentName + HIERARCHY_SEPARATOR + (ownName != null ? ownName : "");
            }
        }
        return ownName != null ? ownName : "";
    }

    @NonNull
    public static List<StorageLocation> getTopLevelLocations(@Nullable List<StorageLocation> allLocations) {
        List<StorageLocation> result = new ArrayList<>();
        if (allLocations == null) {
            return result;
        }
        for (StorageLocation loc : allLocations) {
            if (loc != null && getEffectiveParentKey(loc, allLocations) == null) {
                result.add(loc);
            }
        }
        return result;
    }

    @NonNull
    public static List<StorageLocation> getChildLocations(
            @Nullable String parentKey,
            @Nullable List<StorageLocation> allLocations) {
        List<StorageLocation> result = new ArrayList<>();
        if (parentKey == null || allLocations == null) {
            return result;
        }
        for (StorageLocation loc : allLocations) {
            if (loc != null
                    && parentKey.equals(loc.getParentKey())
                    && parentKey.equals(getEffectiveParentKey(loc, allLocations))) {
                result.add(loc);
            }
        }
        return result;
    }

    public static boolean hasChildren(@Nullable String parentKey, @Nullable List<StorageLocation> allLocations) {
        if (parentKey == null || allLocations == null) {
            return false;
        }
        for (StorageLocation loc : allLocations) {
            if (loc != null
                    && parentKey.equals(loc.getParentKey())
                    && parentKey.equals(getEffectiveParentKey(loc, allLocations))) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    public static List<StorageLocation> getOrderedHierarchically(@Nullable List<StorageLocation> allLocations) {
        List<StorageLocation> result = new ArrayList<>();
        if (allLocations == null || allLocations.isEmpty()) {
            return result;
        }
        List<StorageLocation> topLevel = getTopLevelLocations(allLocations);
        Map<String, List<StorageLocation>> childrenByParent = new HashMap<>();
        Set<String> topKeys = new HashSet<>();
        for (StorageLocation top : topLevel) {
            if (top.getInternalKey() != null) {
                topKeys.add(top.getInternalKey());
            }
        }
        for (StorageLocation loc : allLocations) {
            if (loc == null) continue;
            String pKey = getEffectiveParentKey(loc, allLocations);
            if (pKey != null && topKeys.contains(pKey)) {
                childrenByParent.computeIfAbsent(pKey, k -> new ArrayList<>()).add(loc);
            }
        }
        for (StorageLocation top : topLevel) {
            result.add(top);
            if (top.getInternalKey() != null) {
                List<StorageLocation> children = childrenByParent.get(top.getInternalKey());
                if (children != null) {
                    result.addAll(children);
                }
            }
        }
        return result;
    }
}
