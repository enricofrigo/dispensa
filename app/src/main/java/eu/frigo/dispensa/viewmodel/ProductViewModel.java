package eu.frigo.dispensa.viewmodel;

import android.app.Application;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.preference.PreferenceManager;
import android.util.Log;

import java.util.List;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.Repository;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.ui.ProductSortOrder;

public class ProductViewModel extends AndroidViewModel {

    private Repository repository;
    private LiveData<List<ProductWithCategoryDefinitions>> allProducts;
    private final MutableLiveData<String> searchQuery = new MutableLiveData<>(""); // Inizializza con stringa vuota
    private final MutableLiveData<ProductSortOrder> sortOrder;


    public ProductViewModel(@NonNull Application application) {
        super(application);
        repository = Repository.getInstance(application); // Usa il tuo Repository
        allProducts = repository.getAllProducts();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(application);
        sortOrder = new MutableLiveData<>(ProductSortOrder.fromPrefValue(
                prefs.getString(ProductSortOrder.PREF_KEY, ProductSortOrder.EXPIRY_ASC.getPrefValue())));
    }

    public LiveData<List<ProductWithCategoryDefinitions>> getAllProducts() {
        return allProducts;
    }

    public void delete(Product selectedProduct) {
        repository.delete(selectedProduct);
    }

    public void refreshProducts() {
        Log.d("MainViewModel", "refreshProducts() chiamato.");
        repository.triggerDataRefresh();
    }

    public void update(Product updatedProduct) {
        repository.update(updatedProduct);
    }

    public void insert(Product product) {
        repository.insert(product);
    }

    public void splitProduct(Product originalProduct, int newPercentage) {
        repository.splitProduct(originalProduct, newPercentage);
    }

    public void splitProduct(Product originalProduct, int newPercentage, Long openedExpiryDateOverride) {
        repository.splitProduct(originalProduct, newPercentage, openedExpiryDateOverride);
    }
    public void setSearchQuery(String query) {searchQuery.setValue(query);}
    public LiveData<String> getSearchQuery() {return searchQuery;}

    public LiveData<ProductSortOrder> getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(@NonNull ProductSortOrder newOrder) {
        PreferenceManager.getDefaultSharedPreferences(getApplication())
                .edit()
                .putString(ProductSortOrder.PREF_KEY, newOrder.getPrefValue())
                .apply();
        sortOrder.setValue(newOrder);
    }
    public LiveData<List<ProductWithCategoryDefinitions>> getAllProductsWithCategories() {
        return repository.getAllProducts();
    }
    public LiveData<List<ProductWithCategoryDefinitions>> getProductsByLocationInternalKey(String locationInternalKeyFilter) {
        return repository.getProductsByLocationInternalKey(locationInternalKeyFilter);
    }

    public LiveData<List<ProductWithCategoryDefinitions>> getProductsByLocationInternalKeys(List<String> locationInternalKeys) {
        return repository.getProductsByLocationInternalKeys(locationInternalKeys);
    }

    public void getProductsByBarcodeAsync(String barcode, java.util.function.Consumer<List<Product>> callback) {
        eu.frigo.dispensa.data.AppDatabase.databaseWriteExecutor.execute(() -> {
            List<Product> products = repository.getProductsByBarcodeSync(barcode);
            if (callback != null) {
                callback.accept(products);
            }
        });
    }

    public interface ConsumeCandidatesCallback {
        void onResult(
                List<Product> products,
                java.util.Map<Integer, String> dispensaNamesById,
                java.util.Map<String, String> locationNamesByKey);
    }

    public void getConsumeCandidatesByBarcodeAsync(String barcode, ConsumeCandidatesCallback callback) {
        eu.frigo.dispensa.data.AppDatabase.databaseWriteExecutor.execute(() -> {
            List<Product> products = repository.getProductsByBarcodeSync(barcode);
            deliverConsumeCandidates(products, callback);
        });
    }

    public void getConsumeCandidatesByQueryAsync(String query, ConsumeCandidatesCallback callback) {
        eu.frigo.dispensa.data.AppDatabase.databaseWriteExecutor.execute(() -> {
            List<Product> products = repository.findActiveProductsByQuerySync(query);
            deliverConsumeCandidates(products, callback);
        });
    }

    private void deliverConsumeCandidates(List<Product> products, ConsumeCandidatesCallback callback) {
        java.util.Map<Integer, String> dispensaNamesById = new java.util.HashMap<>();
        List<eu.frigo.dispensa.data.dispensa.Dispensa> dispense = repository.getAllDispenseSync();
        if (dispense != null) {
            for (eu.frigo.dispensa.data.dispensa.Dispensa d : dispense) {
                if (d != null && d.name != null) {
                    dispensaNamesById.put(d.id, d.name);
                }
            }
        }
        java.util.Map<String, String> locationNamesByKey = new java.util.HashMap<>();
        if (products != null) {
            for (Product p : products) {
                if (p == null) continue;
                String rawLocation = p.getStorageLocation();
                if (rawLocation == null || rawLocation.trim().isEmpty()) continue;
                String key = eu.frigo.dispensa.ui.ConsumeLotSelector.locationLookupKey(p.dispensaId, rawLocation);
                if (!locationNamesByKey.containsKey(key)) {
                    eu.frigo.dispensa.data.storage.StorageLocation loc =
                            repository.getLocationByInternalKeySync(rawLocation, p.dispensaId);
                    if (loc != null && loc.getName() != null && !loc.getName().trim().isEmpty()) {
                        locationNamesByKey.put(key, loc.getName());
                    }
                }
            }
        }
        if (callback != null) {
            callback.onResult(products, dispensaNamesById, locationNamesByKey);
        }
    }

    public void insertOrIncrementManualProductAsync(
            String productName,
            String syntheticBarcode,
            Long expiryDate,
            int quantity,
            java.util.function.Function<List<eu.frigo.dispensa.data.storage.StorageLocation>, String> locationKeyResolver,
            java.util.function.Consumer<Repository.ManualInsertResult> callback) {
        repository.insertOrIncrementManualProductAsync(
                productName,
                syntheticBarcode,
                expiryDate,
                quantity,
                locationKeyResolver,
                callback
        );
    }

    public LiveData<List<eu.frigo.dispensa.data.stocktarget.ProductStockTarget>> getAllStockTargets() {
        return repository.getAllStockTargets();
    }

    public void getStockTargetForProductAsync(
            Product product,
            java.util.function.Consumer<eu.frigo.dispensa.data.stocktarget.ProductStockTarget> callback) {
        eu.frigo.dispensa.data.AppDatabase.databaseWriteExecutor.execute(() -> {
            eu.frigo.dispensa.data.stocktarget.ProductStockTarget target = repository.getStockTargetForProductSync(product);
            if (callback != null) {
                callback.accept(target);
            }
        });
    }

    public void setOrClearStockTarget(Product product, int targetQuantity) {
        repository.setOrClearStockTarget(product, targetQuantity);
    }

    public void reconcileStockTargetOnConsume(Product product) {
        repository.reconcileStockTargetOnConsume(product);
    }
}