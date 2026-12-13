package eu.frigo.dispensa.viewmodel;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import android.util.Log;

import java.util.List;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.Repository;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;

public class ProductViewModel extends AndroidViewModel {

    private Repository repository;
    private LiveData<List<ProductWithCategoryDefinitions>> allProducts;
    private final MutableLiveData<String> searchQuery = new MutableLiveData<>(""); // Inizializza con stringa vuota


    public ProductViewModel(@NonNull Application application) {
        super(application);
        repository = Repository.getInstance(application); // Usa il tuo Repository
        allProducts = repository.getAllProducts();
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
    public void setSearchQuery(String query) {searchQuery.setValue(query);}
    public LiveData<String> getSearchQuery() {return searchQuery;}
    public LiveData<List<ProductWithCategoryDefinitions>> getAllProductsWithCategories() {
        return repository.getAllProducts();
    }
    public LiveData<List<ProductWithCategoryDefinitions>> getProductsByLocationInternalKey(String locationInternalKeyFilter) {
        return repository.getProductsByLocationInternalKey(locationInternalKeyFilter);
    }

    public void getProductsByBarcodeAsync(String barcode, java.util.function.Consumer<List<Product>> callback) {
        eu.frigo.dispensa.data.AppDatabase.databaseWriteExecutor.execute(() -> {
            List<Product> products = repository.getProductsByBarcodeSync(barcode);
            if (callback != null) {
                callback.accept(products);
            }
        });
    }

    public void findActiveProductsByQueryAsync(String query, java.util.function.Consumer<List<Product>> callback) {
        repository.findActiveProductsByQueryAsync(query, callback);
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
}