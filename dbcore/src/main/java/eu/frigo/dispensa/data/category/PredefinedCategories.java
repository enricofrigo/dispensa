package eu.frigo.dispensa.data.category;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Default built-in categories seeded once with conservative shelf-life
 * recommendations (in days) for FREEZER, FRIDGE, and PANTRY storage types.
 */
public final class PredefinedCategories {

    public static final String TAG_BAKERY = "en:bakery";
    public static final String TAG_MINCED_MEAT = "en:minced-meat";
    public static final String TAG_POULTRY = "en:poultry";
    public static final String TAG_MEAT = "en:meat";
    public static final String TAG_FISH = "en:fish";
    public static final String TAG_VEGETABLES = "en:vegetables";
    public static final String TAG_FRUITS = "en:fruits";
    public static final String TAG_PREPARED_MEALS = "en:prepared-meals";

    private PredefinedCategories() {
    }

    @NonNull
    public static List<CategoryDefinition> getDefaults() {
        List<CategoryDefinition> list = new ArrayList<>();
        list.add(create(TAG_BAKERY, "Pane e prodotti da forno", "#D4A373", 90, null, 4));
        list.add(create(TAG_MINCED_MEAT, "Carne macinata", "#C86D51", 90, 2, null));
        list.add(create(TAG_POULTRY, "Pollame", "#E09F3E", 180, 3, null));
        list.add(create(TAG_MEAT, "Carne", "#B54848", 180, 4, null));
        list.add(create(TAG_FISH, "Pesce", "#3D6373", 120, 2, null));
        list.add(create(TAG_VEGETABLES, "Verdure", "#2E6B4E", 240, 5, null));
        list.add(create(TAG_FRUITS, "Frutta", "#6A994E", 240, 6, null));
        list.add(create(TAG_PREPARED_MEALS, "Piatti pronti", "#7F5539", 90, 3, null));
        return list;
    }

    @Nullable
    public static CategoryDefinition findDefaultByTag(@Nullable String tagName) {
        if (tagName == null) {
            return null;
        }
        for (CategoryDefinition def : getDefaults()) {
            if (tagName.equalsIgnoreCase(def.tagName)) {
                return def;
            }
        }
        return null;
    }

    public static void seedIfMissing(@NonNull CategoryDefinitionDao dao) {
        for (CategoryDefinition def : getDefaults()) {
            CategoryDefinition existing = dao.getCategoryByTagName(def.tagName);
            if (existing == null) {
                dao.insertIgnore(def);
            } else if (!existing.isPredefined) {
                existing.isPredefined = true;
                if (existing.colorHex == null || existing.colorHex.trim().isEmpty()) {
                    existing.colorHex = def.colorHex;
                }
                if (existing.freezerShelfLifeDays == null) {
                    existing.freezerShelfLifeDays = def.freezerShelfLifeDays;
                }
                if (existing.fridgeShelfLifeDays == null) {
                    existing.fridgeShelfLifeDays = def.fridgeShelfLifeDays;
                }
                if (existing.pantryShelfLifeDays == null) {
                    existing.pantryShelfLifeDays = def.pantryShelfLifeDays;
                }
                dao.update(existing);
            }
        }
    }

    private static CategoryDefinition create(
            String tagName,
            String displayNameIt,
            String colorHex,
            Integer freezerDays,
            Integer fridgeDays,
            Integer pantryDays
    ) {
        CategoryDefinition def = new CategoryDefinition(tagName);
        def.displayNameIt = displayNameIt;
        def.languageCode = "en";
        def.colorHex = colorHex;
        def.freezerShelfLifeDays = freezerDays;
        def.fridgeShelfLifeDays = fridgeDays;
        def.pantryShelfLifeDays = pantryDays;
        def.isPredefined = true;
        return def;
    }
}
