package eu.frigo.dispensa.data.storage;

import java.util.ArrayList;
import java.util.List;

public class PredefinedData {

    public static final String LOCATION_FRIDGE = "FRIDGE";
    public static final String LOCATION_FREEZER = "FREEZER";
    public static final String LOCATION_PANTRY = "PANTRY";
    public static final String LOCATION_ALL = "all_products_key";

    public static List<StorageLocation> getInitialStorageLocations(int dispensaId) {
        List<StorageLocation> locations = new ArrayList<>();

        StorageLocation fridge = new StorageLocation(LOCATION_FRIDGE, LOCATION_FRIDGE, 1, false, true);
        fridge.dispensaId = dispensaId;
        fridge.storageType = StorageLocation.TYPE_FRIDGE;
        locations.add(fridge);

        StorageLocation freezer = new StorageLocation(LOCATION_FREEZER, LOCATION_FREEZER, 2, false, true);
        freezer.dispensaId = dispensaId;
        freezer.storageType = StorageLocation.TYPE_FREEZER;
        locations.add(freezer);

        StorageLocation pantry = new StorageLocation(LOCATION_PANTRY, LOCATION_PANTRY, 0, true, true);
        pantry.dispensaId = dispensaId;
        pantry.storageType = StorageLocation.TYPE_PANTRY;
        locations.add(pantry); // Dispensa come default, ordine 0

        return locations;
    }
}
