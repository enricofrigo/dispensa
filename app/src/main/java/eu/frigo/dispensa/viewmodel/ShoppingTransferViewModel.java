package eu.frigo.dispensa.viewmodel;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import eu.frigo.dispensa.data.Repository;
import eu.frigo.dispensa.data.shoppinglist.ShoppingTransferItem;
import eu.frigo.dispensa.data.storage.StorageLocation;

public class ShoppingTransferViewModel extends AndroidViewModel {

    private final Repository repository;
    private final MutableLiveData<List<ShoppingTransferItem>> items = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<StorageLocation>> locations = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Boolean> loaded = new MutableLiveData<>(false);
    private boolean loadStarted = false;

    public ShoppingTransferViewModel(@NonNull Application application) {
        super(application);
        this.repository = Repository.getInstance(application);
    }

    public void loadIfNeeded() {
        if (loadStarted) {
            return;
        }
        loadStarted = true;
        repository.loadCheckedShoppingTransferItemsAsync(loadData -> {
            locations.postValue(loadData.locations);
            items.postValue(loadData.items);
            loaded.postValue(true);
        });
    }

    public LiveData<List<ShoppingTransferItem>> getItems() {
        return items;
    }

    public LiveData<List<StorageLocation>> getLocations() {
        return locations;
    }

    public LiveData<Boolean> isLoaded() {
        return loaded;
    }

    public void setExpiryDate(int position, @Nullable Long expiryDateMs) {
        List<ShoppingTransferItem> current = items.getValue();
        if (current == null || position < 0 || position >= current.size()) {
            return;
        }
        current.get(position).expiryDate = (expiryDateMs != null && expiryDateMs > 0L) ? expiryDateMs : 0L;
        items.setValue(current);
    }

    public void setQuantity(int position, int quantity) {
        List<ShoppingTransferItem> current = items.getValue();
        if (current == null || position < 0 || position >= current.size()) {
            return;
        }
        current.get(position).quantity = Math.max(1, quantity);
        items.setValue(current);
    }

    public void setLocation(int position, @NonNull String locationKey) {
        List<ShoppingTransferItem> current = items.getValue();
        if (current == null || position < 0 || position >= current.size()) {
            return;
        }
        current.get(position).storageLocationKey = locationKey;
        items.setValue(current);
    }

    public void setSelected(int position, boolean selected) {
        List<ShoppingTransferItem> current = items.getValue();
        if (current == null || position < 0 || position >= current.size()) {
            return;
        }
        current.get(position).selected = selected;
        items.setValue(current);
    }

    public int getSelectedCount() {
        List<ShoppingTransferItem> current = items.getValue();
        if (current == null) {
            return 0;
        }
        int count = 0;
        for (ShoppingTransferItem item : current) {
            if (item != null && item.selected) {
                count++;
            }
        }
        return count;
    }

    public void confirmTransfer(@NonNull Consumer<Integer> callback) {
        repository.transferShoppingItemsToInventoryAsync(items.getValue(), callback);
    }
}
