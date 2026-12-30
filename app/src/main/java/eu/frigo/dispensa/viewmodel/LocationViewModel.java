package eu.frigo.dispensa.viewmodel;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.Repository;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.util.LocationFormatter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LocationViewModel extends AndroidViewModel {

    private Repository repository;
    private MediatorLiveData<List<StorageLocation>> locationsForTabs;
    private LiveData<List<StorageLocation>> dbRealLocationsSorted;
    private LiveData<StorageLocation> defaultLocation;
    private final Map<String, String> activeSubLocationByParent = new HashMap<>();
    public static final String ALL_PRODUCTS_INTERNAL_KEY = "all_products_key";
    public static final int ALL_PRODUCTS_TAB_ID = -1;

    public LocationViewModel(@NonNull Application application) {
        super(application);
        repository = Repository.getInstance(application);
        defaultLocation = repository.getDefaultLocation();
        locationsForTabs = new MediatorLiveData<>();
        dbRealLocationsSorted = repository.getAllLocationsSorted();
        locationsForTabs.addSource(dbRealLocationsSorted, realLocations -> {
            List<StorageLocation> displayList = new ArrayList<>();

            StorageLocation allTab = new StorageLocation();
            allTab.setInternalKey(ALL_PRODUCTS_INTERNAL_KEY);
            allTab.setId(ALL_PRODUCTS_TAB_ID);
            allTab.setPredefined(true);
            allTab.setName(application.getString(R.string.tab_title_all_products));
            if (realLocations != null && !realLocations.isEmpty()) {
                allTab.dispensaId = realLocations.get(0).dispensaId;
            }
            displayList.add(allTab);
            if (realLocations != null) {
                displayList.addAll(LocationFormatter.getTopLevelLocations(realLocations));
            }

            locationsForTabs.setValue(displayList);
        });
    }

    public void setActiveSubLocation(@Nullable String parentKey, @Nullable String subLocationKey) {
        if (parentKey == null) return;
        if (subLocationKey == null) {
            activeSubLocationByParent.remove(parentKey);
        } else {
            activeSubLocationByParent.put(parentKey, subLocationKey);
        }
    }

    @Nullable
    public String getActiveSubLocation(@Nullable String parentKey) {
        if (parentKey == null) return null;
        return activeSubLocationByParent.get(parentKey);
    }

    @NonNull
    public String getEffectiveLocationKeyForCreation(@Nullable String topLevelTabKey) {
        if (topLevelTabKey == null) return ALL_PRODUCTS_INTERNAL_KEY;
        String activeSub = activeSubLocationByParent.get(topLevelTabKey);
        return activeSub != null ? activeSub : topLevelTabKey;
    }
    public LiveData<List<StorageLocation>> getLocationsForTabs() {
        return locationsForTabs;
    }
    public LiveData<List<StorageLocation>> getAllLocationsSorted() {
        return dbRealLocationsSorted;
    }

    public LiveData<StorageLocation> getDefaultLocation() {
        return defaultLocation;
    }

    public void insert(StorageLocation location) {
        repository.insertLocation(location);
    }

    public void update(StorageLocation location) {
        repository.updateLocation(location);
    }

    public void delete(StorageLocation location) {
        repository.deleteLocation(location);
    }

    public void setAsDefault(StorageLocation location) {
        if (location != null) {
            repository.setLocationAsDefault(location.internalKey);
        }
    }
    public void updateOrder(List<StorageLocation> orderedLocations) {
        List<StorageLocation> realLocationsToOrder = new ArrayList<>();
        if (orderedLocations != null) {
            for (StorageLocation loc : orderedLocations) {
                if (loc.getId() != ALL_PRODUCTS_TAB_ID) {
                    realLocationsToOrder.add(loc);
                }
            }
        }
        if (!realLocationsToOrder.isEmpty()) {
            repository.updateLocationOrder(realLocationsToOrder);
        }
    }
}
