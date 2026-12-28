package eu.frigo.dispensa.util;

import org.junit.Test;

import java.util.Calendar;

import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.storage.StorageLocation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class CategoryShelfLifeHelperTest {

    @Test
    public void resolveStorageType_prefersExplicitTypeAndFallsBackToPredefinedKey() {
        StorageLocation customFreezer = new StorageLocation("Garage", "custom_garage", 3, false, false);
        customFreezer.storageType = StorageLocation.TYPE_FREEZER;
        assertEquals(StorageLocation.TYPE_FREEZER, CategoryShelfLifeHelper.resolveStorageType(customFreezer));

        StorageLocation predefinedFridge = new StorageLocation("FRIDGE", "FRIDGE", 1, false, true);
        assertEquals(StorageLocation.TYPE_FRIDGE, CategoryShelfLifeHelper.resolveStorageType(predefinedFridge));

        StorageLocation untypedCustom = new StorageLocation("Cantina", "custom_cellar", 4, false, false);
        assertNull(CategoryShelfLifeHelper.resolveStorageType(untypedCustom));
    }

    @Test
    public void resolveShelfLifeDays_returnsMatchingDurationPerStorageType() {
        CategoryDefinition meat = new CategoryDefinition("en:meat");
        meat.freezerShelfLifeDays = 180;
        meat.fridgeShelfLifeDays = 4;
        meat.pantryShelfLifeDays = null;

        StorageLocation freezer = new StorageLocation("Pozzetto", "custom_1", 1, false, false);
        freezer.storageType = StorageLocation.TYPE_FREEZER;

        StorageLocation fridge = new StorageLocation("Frigo 2", "custom_2", 2, false, false);
        fridge.storageType = StorageLocation.TYPE_FRIDGE;

        StorageLocation pantry = new StorageLocation("Dispensa", "PANTRY", 0, true, true);

        assertEquals(Integer.valueOf(180), CategoryShelfLifeHelper.resolveShelfLifeDays(meat, freezer));
        assertEquals(Integer.valueOf(4), CategoryShelfLifeHelper.resolveShelfLifeDays(meat, fridge));
        assertNull(CategoryShelfLifeHelper.resolveShelfLifeDays(meat, pantry));
    }

    @Test
    public void computeExpiryDateMillis_addsDaysAtStartOfDay() {
        Calendar base = Calendar.getInstance();
        base.set(2026, Calendar.JANUARY, 10, 15, 45, 30);
        base.set(Calendar.MILLISECOND, 123);

        long result = CategoryShelfLifeHelper.computeExpiryDateMillis(base.getTimeInMillis(), 90);
        Calendar expected = Calendar.getInstance();
        expected.setTimeInMillis(result);

        assertEquals(2026, expected.get(Calendar.YEAR));
        assertEquals(Calendar.APRIL, expected.get(Calendar.MONTH));
        assertEquals(10, expected.get(Calendar.DAY_OF_MONTH));
        assertEquals(0, expected.get(Calendar.HOUR_OF_DAY));
        assertEquals(0, expected.get(Calendar.MINUTE));
        assertEquals(0, expected.get(Calendar.SECOND));
    }

    @Test
    public void stripLanguagePrefix_removesPrefixWhenPresent() {
        assertEquals("bakery", CategoryShelfLifeHelper.stripLanguagePrefix("en:bakery"));
        assertEquals("pasta", CategoryShelfLifeHelper.stripLanguagePrefix("it:pasta"));
        assertEquals("custom", CategoryShelfLifeHelper.stripLanguagePrefix("custom"));
        assertEquals("", CategoryShelfLifeHelper.stripLanguagePrefix(null));
    }
}
