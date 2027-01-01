package eu.frigo.dispensa.viewmodel;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import eu.frigo.dispensa.data.Repository;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItem;

public class ShoppingListViewModel extends AndroidViewModel {

    private final Repository repository;
    private final LiveData<List<ShoppingItem>> allItems;
    private final LiveData<Integer> uncheckedCount;
    private final LiveData<List<String>> allItemNames;
    private final LiveData<String> currentDispensaName;
    private final MediatorLiveData<Map<String, String>> itemThumbnails = new MediatorLiveData<>();

    public ShoppingListViewModel(@NonNull Application application) {
        super(application);
        repository = Repository.getInstance(application);
        allItems = repository.getAllShoppingItems();
        uncheckedCount = repository.getUncheckedShoppingCount();
        allItemNames = repository.getAllShoppingItemNames();
        currentDispensaName = repository.getCurrentDispensaName();

        itemThumbnails.setValue(Collections.emptyMap());
        itemThumbnails.addSource(allItems, items -> refreshThumbnails(items));
        itemThumbnails.addSource(repository.getAllProducts(), products -> refreshThumbnails(allItems.getValue()));
    }

    private void refreshThumbnails(@Nullable List<ShoppingItem> items) {
        repository.resolveShoppingItemThumbnails(items, itemThumbnails::postValue);
    }

    public LiveData<Map<String, String>> getItemThumbnails() {
        return itemThumbnails;
    }

    public LiveData<List<ShoppingItem>> getAllItems() {
        return allItems;
    }

    public LiveData<Integer> getUncheckedCount() {
        return uncheckedCount;
    }

    public LiveData<List<String>> getAllItemNames() {
        return allItemNames;
    }

    public LiveData<String> getCurrentDispensaName() {
        return currentDispensaName;
    }

    public LiveData<List<eu.frigo.dispensa.data.stocktarget.ProductStockTarget>> getAllStockTargets() {
        return repository.getAllStockTargets();
    }

    public void updateOrDeleteStockTarget(
            eu.frigo.dispensa.data.stocktarget.ProductStockTarget target,
            int targetQuantity) {
        repository.updateOrDeleteStockTarget(target, targetQuantity);
    }

    public void addItem(String productName) {
        repository.addToShoppingList(productName);
    }

    public void addItem(String productName, int quantity) {
        repository.addToShoppingList(productName, quantity);
    }

    public void addItem(String productName, int quantity, @Nullable String productKey) {
        repository.addToShoppingList(productName, quantity, productKey);
    }

    public void removeItem(String productName) {
        repository.removeFromShoppingList(productName);
    }

    public void decrementOrRemoveItem(String productName, int quantity) {
        repository.decrementOrRemoveFromShoppingList(productName, quantity);
    }

    public void toggleChecked(ShoppingItem item) {
        item.setChecked(!item.isChecked());
        repository.updateShoppingItem(item);
    }

    public void updateItem(ShoppingItem item) {
        repository.updateShoppingItem(item);
    }

    public void deleteItem(ShoppingItem item) {
        repository.deleteShoppingItem(item);
    }

    public void clearChecked() {
        repository.clearCheckedShoppingItems();
    }

    public void moveCheckedToInventoryWithoutExpiry(@NonNull java.util.function.Consumer<Integer> callback) {
        repository.loadCheckedShoppingTransferItemsAsync(loadData ->
                repository.transferShoppingItemsToInventoryAsync(loadData.items, callback));
    }
}
