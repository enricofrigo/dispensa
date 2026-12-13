package eu.frigo.dispensa.deeplink;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.data.storage.StorageLocation;

import static org.junit.Assert.assertEquals;

public class LocationResolverTest {

    private List<StorageLocation> buildLocations() {
        List<StorageLocation> list = new ArrayList<>(PredefinedData.getInitialStorageLocations(1));
        StorageLocation cellar = new StorageLocation("Cantina", "CUSTOM_CELLAR_1", 3, false, false);
        cellar.dispensaId = 1;
        list.add(cellar);
        return list;
    }

    @Test
    public void resolveInternalKey_matchesInternalKeyCaseInsensitively() {
        assertEquals(PredefinedData.LOCATION_FRIDGE,
                LocationResolver.resolveInternalKey(null, "fridge", buildLocations()));
        assertEquals(PredefinedData.LOCATION_FREEZER,
                LocationResolver.resolveInternalKey(null, "FREEZER", buildLocations()));
    }

    @Test
    public void resolveInternalKey_matchesAliasesAndCustomLocations() {
        assertEquals(PredefinedData.LOCATION_FRIDGE,
                LocationResolver.resolveInternalKey(null, "Frigorifero", buildLocations()));
        assertEquals(PredefinedData.LOCATION_FRIDGE,
                LocationResolver.resolveInternalKey(null, "Kühlschrank", buildLocations()));
        assertEquals("CUSTOM_CELLAR_1",
                LocationResolver.resolveInternalKey(null, "  cantina ", buildLocations()));
    }

    @Test
    public void resolveInternalKey_fallsBackToDefaultLocation() {
        assertEquals(PredefinedData.LOCATION_PANTRY,
                LocationResolver.resolveInternalKey(null, "Sconosciuta", buildLocations()));
        assertEquals(PredefinedData.LOCATION_PANTRY,
                LocationResolver.resolveInternalKey(null, null, buildLocations()));
    }
}
