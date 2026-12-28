package eu.frigo.dispensa.util;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import eu.frigo.dispensa.R;

public final class LocationIconCatalog {

    public static final class IconOption {
        public final String key;
        @DrawableRes
        public final int drawableRes;

        public IconOption(String key, @DrawableRes int drawableRes) {
            this.key = key;
            this.drawableRes = drawableRes;
        }
    }

    private static final List<IconOption> OPTIONS = Collections.unmodifiableList(Arrays.asList(
            // Existing
            new IconOption("pantry", R.drawable.pantry_24px),
            new IconOption("fridge", R.drawable.ic_fridge),
            new IconOption("freezer", R.drawable.freezer_24),
            new IconOption("home", R.drawable.location_home_24px),
            // Kitchen & Home
            new IconOption("kitchen", R.drawable.ic_loc_kitchen_24),
            new IconOption("cellar", R.drawable.ic_loc_cellar_24),
            new IconOption("box", R.drawable.ic_loc_box_24),
            new IconOption("cabinet", R.drawable.ic_loc_cabinet_24),
            new IconOption("garage", R.drawable.ic_loc_garage_24),
            new IconOption("basement", R.drawable.ic_loc_basement_24),
            new IconOption("balcony", R.drawable.ic_loc_balcony_24),
            new IconOption("cleaning", R.drawable.ic_loc_cleaning_24),
            new IconOption("bathroom", R.drawable.ic_loc_bathroom_24),
            new IconOption("pets", R.drawable.ic_loc_pets_24),
            // Extra / Non-food
            new IconOption("pharmacy", R.drawable.ic_loc_pharmacy_24),
            new IconOption("car", R.drawable.ic_loc_car_24),
            new IconOption("tools", R.drawable.ic_loc_tools_24),
            new IconOption("backpack", R.drawable.ic_loc_backpack_24),
            new IconOption("luggage", R.drawable.ic_loc_luggage_24),
            new IconOption("work", R.drawable.ic_loc_work_24)
    ));

    private LocationIconCatalog() {
    }

    public static List<IconOption> getAll() {
        return OPTIONS;
    }

    @Nullable
    public static Integer resolveIconRes(@Nullable String iconKey) {
        if (iconKey == null || iconKey.trim().isEmpty()) {
            return null;
        }
        String normalized = iconKey.trim().toLowerCase(java.util.Locale.ROOT);
        for (IconOption option : OPTIONS) {
            if (option.key.equals(normalized)) {
                return option.drawableRes;
            }
        }
        return null;
    }
}
