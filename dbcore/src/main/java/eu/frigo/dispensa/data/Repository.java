package eu.frigo.dispensa.data;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.category.CategoryDefinitionDao;
import eu.frigo.dispensa.data.category.ProductCategoryLink;
import eu.frigo.dispensa.data.category.ProductCategoryLinkDao;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.dispensa.DispensaDao;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.product.ProductDao;
import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;
import eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheEntity;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItem;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItemDao;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItemThumbnailResolver;
import eu.frigo.dispensa.data.shoppinglist.ShoppingTransferItem;
import eu.frigo.dispensa.data.stocktarget.ProductStockTarget;
import eu.frigo.dispensa.data.stocktarget.ProductStockTargetDao;
import eu.frigo.dispensa.data.stocktarget.StockTargetReconciler;
import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.data.storage.StorageLocationDao;
import eu.frigo.dispensa.data.sync.JoinedPantryConfig;
import eu.frigo.dispensa.data.sync.JoinedPantryConfigDao;
import eu.frigo.dispensa.data.sync.SyncOutbox;
import eu.frigo.dispensa.data.sync.SyncOutboxDao;
import eu.frigo.dispensa.sync.core.engine.InstallationIdProvider;
import eu.frigo.dispensa.sync.core.event.SyncBus;

import com.google.gson.Gson;
import java.util.UUID;

public class Repository {
    public static final String KEY_CURRENT_DISPENSA_ID = "current_dispensa_id";
    
    private static Repository INSTANCE;
    
    private final AppDatabase db;
    private final ProductDao productDao;
    private final CategoryDefinitionDao categoryDefinitionDao;
    private final ProductCategoryLinkDao productCategoryLinkDao;
    private final StorageLocationDao storageLocationDao;
    private final ShoppingItemDao shoppingItemDao;
    private final ProductStockTargetDao stockTargetDao;
    private final SyncOutboxDao syncOutboxDao;
    private final DispensaDao dispensaDao;
    private final JoinedPantryConfigDao joinedPantryConfigDao;
    private final Gson gson;
    private final SharedPreferences sharedPreferences;
    private final Application application;

    private final MutableLiveData<Integer> currentDispensaId = new MutableLiveData<>();
    private final LiveData<String> currentDispensaName;
    private final LiveData<List<ProductWithCategoryDefinitions>> allProducts;

    public static synchronized Repository getInstance(Application application) {
        if (INSTANCE == null) {
            INSTANCE = new Repository(application);
        }
        return INSTANCE;
    }

    public Repository(Application application) {
        this.db = AppDatabase.getDatabase(application);
        productDao = db.productDao();
        categoryDefinitionDao = db.categoryDefinitionDao();
        productCategoryLinkDao = db.productCategoryLinkDao();
        storageLocationDao = db.storageLocationDao();
        shoppingItemDao = db.shoppingItemDao();
        stockTargetDao = db.productStockTargetDao();
        syncOutboxDao = db.syncOutboxDao();
        dispensaDao = db.dispensaDao();
        joinedPantryConfigDao = db.joinedPantryConfigDao();
        gson = new Gson();
        this.application = application;
        sharedPreferences = application.getSharedPreferences("dispensa_prefs", Context.MODE_PRIVATE);

        // Inizializza sempre currentDispensaId con quella di default dal DB all'avvio
        AppDatabase.databaseWriteExecutor.execute(() -> {
            Dispensa def = dispensaDao.getDefaultDispensaSync();
            if (def != null) {
                currentDispensaId.postValue(def.id);
                sharedPreferences.edit().putInt(KEY_CURRENT_DISPENSA_ID, def.id).apply();
            }
        });

        allProducts = Transformations.switchMap(currentDispensaId, id -> 
                productDao.getAllProductsWithFullCategories(id));
        
        currentDispensaName = Transformations.switchMap(currentDispensaId, id -> 
                Transformations.map(dispensaDao.getDispensaById(id), d -> d != null ? d.getName() : "Dispensa"));
    }

    public void setCurrentDispensaId(int id) {
        currentDispensaId.postValue(id);
        sharedPreferences.edit().putInt(KEY_CURRENT_DISPENSA_ID, id).apply();
    }

    public LiveData<Integer> getCurrentDispensaId() {
        return currentDispensaId;
    }

    public LiveData<String> getCurrentDispensaName() {
        return currentDispensaName;
    }

    public LiveData<Dispensa> getCurrentDispensa() {
        return Transformations.switchMap(currentDispensaId, dispensaDao::getDispensaById);
    }

    public io.reactivex.rxjava3.core.Single<String> getCurrentDispensaNameSingle() {
        return io.reactivex.rxjava3.core.Single.fromCallable(() -> {
            Integer id = currentDispensaId.getValue();
            if (id != null) {
                Dispensa d = dispensaDao.getDispensaByIdSync(id);
                if (d != null) {
                    return d.getName();
                }
            }
            return "Dispensa";
        });
    }

    public io.reactivex.rxjava3.core.Single<Dispensa> getCurrentDispensaSingle() {
        return io.reactivex.rxjava3.core.Single.fromCallable(() -> {
            Integer id = currentDispensaId.getValue();
            if (id != null) {
                return dispensaDao.getDispensaByIdSync(id);
            }
            return dispensaDao.getDefaultDispensaSync();
        });
    }

    public LiveData<List<Dispensa>> getAllDispense() {
        return dispensaDao.getAllDispense();
    }

    public void insertDispensa(Dispensa dispensa, boolean setAsCurrent) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            insertDispensaSync(dispensa, setAsCurrent);
        });
    }

    public long insertDispensaSync(Dispensa dispensa, boolean setAsCurrent) {
        dispensa.lastModified = System.currentTimeMillis();
        if (dispensa.remoteId == null || dispensa.remoteId.trim().isEmpty()) {
            dispensa.remoteId = UUID.randomUUID().toString();
        }
        if (dispensa.deviceOwnerId == null) {
            dispensa.deviceOwnerId = InstallationIdProvider.getOrCreateInstallationId(application);
        }
        long id = dispensaDao.insert(dispensa);
        // Quando crei una dispensa, crea le locazioni predefinite
        storageLocationDao.insertAll(PredefinedData.getInitialStorageLocations((int) id));
        if (setAsCurrent) {
            setCurrentDispensaId((int) id);
        }
        return id;
    }

    public void updateDispensa(Dispensa dispensa) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            dispensa.lastModified = System.currentTimeMillis();
            dispensaDao.update(dispensa);
        });
    }

    public void deleteDispensa(Dispensa dispensa) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                // Cancelliamo la dispensa e tutti i dati associati (inclusi link categorie e lista della spesa)
                productCategoryLinkDao.deleteByDispensaId(dispensa.id);
                productDao.deleteAllProducts(dispensa.id);
                storageLocationDao.deleteAllLocations(dispensa.id);
                shoppingItemDao.deleteAllItems(dispensa.id);
                stockTargetDao.deleteAllByDispensaId(dispensa.id);
                syncOutboxDao.deleteAllByDispensaId(dispensa.id);
                joinedPantryConfigDao.deleteByDispensaId(dispensa.id);
                dispensaDao.delete(dispensa);

                // Se cancelliamo la corrente, torniamo a quella di default o alla prima disponibile
                Integer curId = currentDispensaId.getValue();
                int prefId = sharedPreferences.getInt(KEY_CURRENT_DISPENSA_ID, 0);
                if ((curId != null && curId == dispensa.id) || prefId == dispensa.id) {
                    Dispensa next = dispensaDao.getDefaultDispensaSync();
                    if (next == null) {
                        next = dispensaDao.getFirstAvailableDispensaSync();
                    }
                    if (next != null) {
                        setCurrentDispensaId(next.id);
                    }
                }
            });
        });
    }

    public void setDispensaAsDefault(int id) {
        AppDatabase.databaseWriteExecutor.execute(() -> dispensaDao.setAsDefault(id));
    }

    public void insertJoinedPantryConfig(JoinedPantryConfig config) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (config != null && config.password != null) {
                config.password = eu.frigo.dispensa.sync.core.crypto.CredentialCipher.encryptIfNeeded(config.password);
            }
            joinedPantryConfigDao.insert(config);
        });
    }

    public JoinedPantryConfig getJoinedPantryConfigSync(int dispensaId) {
        return joinedPantryConfigDao.getConfigByDispensaId(dispensaId);
    }

    public LiveData<List<JoinedPantryConfig>> getAllJoinedPantryConfigs() {
        return joinedPantryConfigDao.getAllConfigsLive();
    }

    public LiveData<JoinedPantryConfig> getJoinedPantryConfig(int dispensaId) {
        return joinedPantryConfigDao.getConfigByDispensaIdLive(dispensaId);
    }

    public void deleteJoinedPantryConfig(JoinedPantryConfig config) {
        AppDatabase.databaseWriteExecutor.execute(() -> joinedPantryConfigDao.delete(config));
    }

    public void deleteJoinedPantryConfigByDispensaId(int dispensaId) {
        AppDatabase.databaseWriteExecutor.execute(() -> joinedPantryConfigDao.deleteByDispensaId(dispensaId));
    }

    public void cleanOrphanData() {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                Log.d("Repository", "Avvio pulizia dati orfani...");
                productDao.deleteOrphans();
                storageLocationDao.deleteOrphans();
                shoppingItemDao.deleteOrphans();
                stockTargetDao.deleteOrphans();
                syncOutboxDao.deleteOrphans();
                joinedPantryConfigDao.deleteOrphans();
                Log.d("Repository", "Pulizia dati orfani completata.");
            });
        });
    }

    private void recordSyncEvent(String action, Object payload) {
        SyncOutbox entry = new SyncOutbox();
        entry.syncId = UUID.randomUUID().toString();
        entry.dispensaId = resolveEffectiveDispensaId();
        entry.dataType = action;
        Object payloadToSerialize = payload;
        if (payload instanceof Product) {
            Product p = (Product) payload;
            if (p.hasCustomLocalImage()) {
                payloadToSerialize = p.createExportCopy();
            }
        }
        entry.payload = gson.toJson(payloadToSerialize);
        entry.timestamp = System.currentTimeMillis();
        syncOutboxDao.insert(entry);
        
        Log.d("SyncFlow", "Event creato: " + action + " [ID: " + entry.syncId + "]");
        
        // Signal that a local change happened
        SyncBus.getInstance().post(new SyncBus.LocalChangeDetected());
    }

    public LiveData<List<ProductWithCategoryDefinitions>> getAllProducts() {
        return allProducts;
    }

    private void deleteLocalImageIfAny(String imageUrl) {
        if (imageUrl != null && imageUrl.startsWith("file://")) {
            if (productDao.countProductsByImageUrlSync(imageUrl) > 0) {
                Log.d("Repository", "Skipping deletion of shared local image file: " + imageUrl);
                return;
            }
            try {
                String path = android.net.Uri.parse(imageUrl).getPath();
                if (path != null) {
                    java.io.File file = new java.io.File(path);
                    if (file.exists() && !file.delete()) {
                        Log.w("Repository", "Failed to delete image file: " + path);
                    }
                }
            } catch (Exception e) {
                Log.e("Repository", "Error deleting image file", e);
            }
        }
    }

    private int resolveEffectiveDispensaId() {
        Integer dispId = currentDispensaId.getValue();
        if (dispId != null && dispId > 0) {
            return dispId;
        }
        int savedPrefId = sharedPreferences.getInt(KEY_CURRENT_DISPENSA_ID, 0);
        if (savedPrefId > 0) {
            return savedPrefId;
        }
        Dispensa def = dispensaDao.getDefaultDispensaSync();
        return def != null ? def.id : 1;
    }

    private List<String> getCategoryTagsForProductSync(int productId) {
        List<String> tags = new ArrayList<>();
        if (productId <= 0) return tags;
        List<ProductCategoryLink> allLinks = productCategoryLinkDao.getAllProductCategoryLinksSync();
        if (allLinks != null) {
            for (ProductCategoryLink link : allLinks) {
                if (link.productIdFk == productId) {
                    CategoryDefinition def = categoryDefinitionDao.getCategoryDefinitionById(link.categoryIdFk);
                    if (def != null && def.tagName != null && !def.tagName.trim().isEmpty()) {
                        tags.add(def.tagName.trim());
                    }
                }
            }
        }
        return tags;
    }

    public void insert(Product product) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                product.dispensaId = product.dispensaId > 0 ? product.dispensaId : resolveEffectiveDispensaId();
                if (product.syncUuid == null || product.syncUuid.trim().isEmpty()) {
                    product.syncUuid = UUID.randomUUID().toString();
                }
                product.lastModified = System.currentTimeMillis();
                long id = productDao.insert(product);
                product.setId((int) id);
                recordSyncEvent("UPSERT_PRODUCT", product);
            });
        });
    }

    public void splitProduct(Product originalProduct, int newPercentage) {
        splitProduct(originalProduct, newPercentage, null);
    }

    public void splitProduct(Product originalProduct, int newPercentage, @androidx.annotation.Nullable Long openedExpiryDateOverride) {
        if (originalProduct == null) return;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                long now = System.currentTimeMillis();
                Product dbOriginal = productDao.getProductByIdSync(originalProduct.getId());
                Product source = dbOriginal != null ? dbOriginal : originalProduct;
                int currentQty = source.getQuantity();
                if (currentQty <= 1) {
                    return;
                }

                int effectiveDispensaId = source.dispensaId > 0 ? source.dispensaId : resolveEffectiveDispensaId();
                List<ProductCategoryLink> sourceLinks = productCategoryLinkDao.getProductCategoryLinksByProductIdSync(source.getId());
                List<String> sourceTags = getCategoryTagsForProductSync(source.getId());

                Product updatedOriginal = source.copyWithNewQuantity(currentQty - 1);
                updatedOriginal.dispensaId = effectiveDispensaId;
                updatedOriginal.lastModified = now;
                productDao.update(updatedOriginal);
                updatedOriginal.categoryTags = sourceTags != null ? new ArrayList<>(sourceTags) : new ArrayList<>();
                recordSyncEventForDispensa(effectiveDispensaId, "UPSERT_PRODUCT", updatedOriginal);

                Product openedLot = new Product();
                openedLot.dispensaId = effectiveDispensaId;
                openedLot.barcode = source.barcode;
                openedLot.setProductName(source.getProductName());
                openedLot.setImageUrl(source.getImageUrl());
                openedLot.setStorageLocation(source.getStorageLocation());
                openedLot.setExpiryDate(openedExpiryDateOverride != null && openedExpiryDateOverride > 0
                        ? openedExpiryDateOverride
                        : source.getExpiryDate());
                openedLot.shelfLifeAfterOpeningDays = source.shelfLifeAfterOpeningDays;
                openedLot.setNote(source.getNote());
                openedLot.setQuantity(1);
                openedLot.setRemainingPercentage(newPercentage);
                openedLot.setOpenedDate(now);
                openedLot.lastModified = now;

                long openedId = productDao.insert(openedLot);
                openedLot.setId((int) openedId);

                if (sourceLinks != null && !sourceLinks.isEmpty()) {
                    List<ProductCategoryLink> copiedLinks = new ArrayList<>();
                    for (ProductCategoryLink link : sourceLinks) {
                        copiedLinks.add(new ProductCategoryLink(openedLot.getId(), link.categoryIdFk));
                    }
                    productCategoryLinkDao.insertAll(copiedLinks);
                }
                openedLot.categoryTags = sourceTags != null ? new ArrayList<>(sourceTags) : new ArrayList<>();
                recordSyncEventForDispensa(effectiveDispensaId, "UPSERT_PRODUCT", openedLot);
            });
        });
    }

    public void delete(Product selectedProduct) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            String imageUrlToClean = selectedProduct.getImageUrl();
            db.runInTransaction(() -> {
                selectedProduct.lastModified = System.currentTimeMillis();
                productDao.delete(selectedProduct);
                recordSyncEvent("DELETE_PRODUCT", selectedProduct);
            });
            deleteLocalImageIfAny(imageUrlToClean);
        });
    }

    public void update(Product product) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final String[] oldImageUrlToClean = { null };
            db.runInTransaction(() -> {
                product.dispensaId = product.dispensaId > 0 ? product.dispensaId : resolveEffectiveDispensaId();
                product.lastModified = System.currentTimeMillis();
                Product oldProduct = productDao.getProductByIdSync(product.getId());
                if (oldProduct != null) {
                    if (oldProduct.syncUuid != null && !oldProduct.syncUuid.trim().isEmpty()) {
                        product.syncUuid = oldProduct.syncUuid;
                    } else if (product.syncUuid == null || product.syncUuid.trim().isEmpty()) {
                        product.syncUuid = UUID.randomUUID().toString();
                    }
                    if (oldProduct.dispensaId > 0) {
                        product.dispensaId = oldProduct.dispensaId;
                    }
                    if (oldProduct.getImageUrl() != null && !oldProduct.getImageUrl().equals(product.getImageUrl())) {
                        oldImageUrlToClean[0] = oldProduct.getImageUrl();
                    }
                } else if (product.syncUuid == null || product.syncUuid.trim().isEmpty()) {
                    product.syncUuid = UUID.randomUUID().toString();
                }
                productDao.update(product);
                product.categoryTags = getCategoryTagsForProductSync(product.getId());
                recordSyncEvent("UPSERT_PRODUCT", product);
            });
            if (oldImageUrlToClean[0] != null) {
                deleteLocalImageIfAny(oldImageUrlToClean[0]);
            }
        });
    }

    public void triggerDataRefresh() {
        Log.d("ProductRepository", "triggerDataRefresh() chiamato.");
    }

    public List<Product> getProductsByBarcodeSync(String barcode) {
        return productDao.getProductsByBarcode(barcode);
    }

    public List<Dispensa> getAllDispenseSync() {
        return dispensaDao.getAllDispenseSync();
    }

    public StorageLocation getLocationByInternalKeySync(String internalKey, int dispensaId) {
        return storageLocationDao.getLocationByInternalKeySync(internalKey, dispensaId);
    }

    public LiveData<ProductWithCategoryDefinitions> getProductById(int currentProductId) {
        return productDao.getProductWithFullCategoriesById(currentProductId);
    }
    public LiveData<List<ProductWithCategoryDefinitions>> getProductByStorageLocation(String storageLocation) {
        return Transformations.switchMap(currentDispensaId, id -> 
                productDao.getProductWithFullCategoriesByLocation(storageLocation, id));
    }
    public void insertProductWithApiTags(Product product, List<String> apiTags) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                product.dispensaId = resolveEffectiveDispensaId();
                if (product.syncUuid == null || product.syncUuid.trim().isEmpty()) {
                    product.syncUuid = UUID.randomUUID().toString();
                }
                product.lastModified = System.currentTimeMillis();
                long productIdLong = productDao.insert(product);
                int productId = (int) productIdLong;
                product.setId(productId);

                if (apiTags != null && !apiTags.isEmpty()) {
                    List<ProductCategoryLink> linksToInsert = new ArrayList<>();
                    for (String apiTag : apiTags) {
                        CategoryDefinition existingCategory = categoryDefinitionDao.getCategoryByTagName(apiTag);
                        int categoryId;
                        if (existingCategory == null) {
                            CategoryDefinition newCategoryDef = new CategoryDefinition(apiTag);
                            newCategoryDef.setLanguageCode(apiTag.split(":")[0]);
                            long newCategoryIdLong = categoryDefinitionDao.insertIgnore(newCategoryDef);
                            if (newCategoryIdLong == -1) {
                                CategoryDefinition reloaded = categoryDefinitionDao.getCategoryByTagName(apiTag);
                                categoryId = reloaded != null ? reloaded.categoryId : -1;
                            } else {
                                categoryId = (int) newCategoryIdLong;
                            }
                        } else {
                            categoryId = existingCategory.categoryId;
                        }
                        if (categoryId > 0) {
                            linksToInsert.add(new ProductCategoryLink(productId, categoryId));
                        }
                    }
                    if (!linksToInsert.isEmpty()) {
                        productCategoryLinkDao.insertAll(linksToInsert);
                    }
                    product.categoryTags = new ArrayList<>(apiTags);
                } else {
                    product.categoryTags = new ArrayList<>();
                }
                recordSyncEvent("UPSERT_PRODUCT", product);
            });
        });
    }

    public void updateProductWithApiTags(Product product, List<String> apiTags) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final String[] oldImageUrlToClean = { null };
            db.runInTransaction(() -> {
                product.dispensaId = product.dispensaId > 0 ? product.dispensaId : resolveEffectiveDispensaId();
                product.lastModified = System.currentTimeMillis();
                Product oldProduct = productDao.getProductByIdSync(product.getId());
                if (oldProduct != null) {
                    if (oldProduct.syncUuid != null && !oldProduct.syncUuid.trim().isEmpty()) {
                        product.syncUuid = oldProduct.syncUuid;
                    } else if (product.syncUuid == null || product.syncUuid.trim().isEmpty()) {
                        product.syncUuid = UUID.randomUUID().toString();
                    }
                    if (oldProduct.dispensaId > 0) {
                        product.dispensaId = oldProduct.dispensaId;
                    }
                    if (oldProduct.getImageUrl() != null && !oldProduct.getImageUrl().equals(product.getImageUrl())) {
                        oldImageUrlToClean[0] = oldProduct.getImageUrl();
                    }
                } else if (product.syncUuid == null || product.syncUuid.trim().isEmpty()) {
                    product.syncUuid = UUID.randomUUID().toString();
                }

                productDao.update(product);
                int productId = product.getId();

                productCategoryLinkDao.deleteByProductId(productId);
                if (apiTags != null && !apiTags.isEmpty()) {
                    List<ProductCategoryLink> linksToInsert = new ArrayList<>();
                    for (String apiTag : apiTags) {
                        CategoryDefinition existingCategory = categoryDefinitionDao.getCategoryByTagName(apiTag);
                        int categoryId;
                        if (existingCategory == null) {
                            CategoryDefinition newCategoryDef = new CategoryDefinition(apiTag);
                            newCategoryDef.setLanguageCode(apiTag.split(":")[0]);
                            long newCategoryIdLong = categoryDefinitionDao.insertIgnore(newCategoryDef);
                            if (newCategoryIdLong == -1) {
                                CategoryDefinition reloaded = categoryDefinitionDao.getCategoryByTagName(apiTag);
                                categoryId = reloaded != null ? reloaded.categoryId : -1;
                            } else {
                                categoryId = (int) newCategoryIdLong;
                            }
                        } else {
                            categoryId = existingCategory.categoryId;
                        }
                        if (categoryId > 0) {
                            linksToInsert.add(new ProductCategoryLink(productId, categoryId));
                        }
                    }
                    if (!linksToInsert.isEmpty()) {
                        productCategoryLinkDao.insertAll(linksToInsert);
                    }
                    product.categoryTags = new ArrayList<>(apiTags);
                } else {
                    product.categoryTags = new ArrayList<>();
                }
                recordSyncEvent("UPSERT_PRODUCT", product);
            });
            if (oldImageUrlToClean[0] != null) {
                deleteLocalImageIfAny(oldImageUrlToClean[0]);
            }
        });
    }
    public LiveData<List<StorageLocation>> getAllLocationsSorted() {
        return Transformations.switchMap(currentDispensaId, id -> 
                storageLocationDao.getAllLocationsSorted(id));
    }

    public LiveData<StorageLocation> getDefaultLocation() {
        return Transformations.switchMap(currentDispensaId, id -> 
                storageLocationDao.getDefaultLocation(id));
    }

    public void insertLocation(StorageLocation location) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                int currentId = resolveEffectiveDispensaId();
                location.dispensaId = currentId;
                location.lastModified = System.currentTimeMillis();

                if (location.orderIndex <= 0) {
                    Integer maxIndex = storageLocationDao.getMaxOrderIndex(currentId);
                    location.orderIndex = (maxIndex != null ? maxIndex : -1) + 1;
                }

                storageLocationDao.insert(location);
                recordSyncEvent("UPSERT_LOCATION", location);
            });
        });
    }

    public void updateLocation(StorageLocation location) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                location.dispensaId = location.dispensaId > 0 ? location.dispensaId : resolveEffectiveDispensaId();
                location.lastModified = System.currentTimeMillis();
                storageLocationDao.update(location);
                recordSyncEvent("UPSERT_LOCATION", location);
            });
        });
    }
    public void deleteLocation(StorageLocation location) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                int currentId = resolveEffectiveDispensaId();
                long now = System.currentTimeMillis();
                location.lastModified = now;
                StorageLocation defaultLoc = storageLocationDao.getDefaultLocationSync(currentId);
                String fallbackKey = defaultLoc != null ? defaultLoc.internalKey : eu.frigo.dispensa.data.storage.PredefinedData.LOCATION_ALL;
                if (location.isSubLocation()) {
                    StorageLocation parent = storageLocationDao.getLocationByInternalKeySync(location.parentKey, currentId);
                    if (parent != null && parent.internalKey != null) {
                        fallbackKey = parent.internalKey;
                    }
                }

                // Se stiamo eliminando una location padre, promuoviamo eventuali figli a top-level
                List<StorageLocation> children = storageLocationDao.getChildLocationsSync(location.internalKey, currentId);
                if (children != null && !children.isEmpty()) {
                    storageLocationDao.clearParentKey(location.internalKey, currentId, now);
                    for (StorageLocation child : children) {
                        child.parentKey = null;
                        child.lastModified = now;
                        recordSyncEvent("UPSERT_LOCATION", child);
                    }
                }

                List<Product> affectedProducts = productDao.getProductsByLocationSync(location.internalKey, currentId);
                productDao.updateProductLocation(location.internalKey, fallbackKey, currentId);
                if (affectedProducts != null) {
                    for (Product moved : affectedProducts) {
                        moved.setStorageLocation(fallbackKey);
                        moved.lastModified = now;
                        if (moved.syncUuid == null || moved.syncUuid.trim().isEmpty()) {
                            moved.syncUuid = UUID.randomUUID().toString();
                        }
                        productDao.update(moved);
                        moved.categoryTags = getCategoryTagsForProductSync(moved.getId());
                        recordSyncEvent("UPSERT_PRODUCT", moved);
                    }
                }
                storageLocationDao.delete(location);
                recordSyncEvent("DELETE_LOCATION", location);
            });
        });
    }

    public void setLocationAsDefault(String internalKey) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            int dispId = resolveEffectiveDispensaId();
            storageLocationDao.setAsDefault(internalKey, dispId);
        });
    }

    public void updateLocationOrder(List<StorageLocation> orderedLocations) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                long now = System.currentTimeMillis();
                for (int i = 0; i < orderedLocations.size(); i++) {
                    StorageLocation loc = orderedLocations.get(i);
                    loc.orderIndex = i;
                    loc.lastModified = now;
                    storageLocationDao.update(loc);
                    recordSyncEvent("UPSERT_LOCATION", loc);
                }
            });
        });
    }

    public LiveData<List<ProductWithCategoryDefinitions>> getProductsByLocationInternalKey(String locationInternalKeyFilter) {
        return Transformations.switchMap(currentDispensaId, id -> 
                productDao.getProductWithFullCategoriesByLocationInternalKey(locationInternalKeyFilter, id));
    }

    public LiveData<List<ProductWithCategoryDefinitions>> getProductsByLocationInternalKeys(List<String> locationInternalKeys) {
        return Transformations.switchMap(currentDispensaId, id ->
                productDao.getProductWithFullCategoriesByLocationInternalKeys(locationInternalKeys, id));
    }
    public LiveData<List<StorageLocation>> getAllSelectableLocations() {
        return Transformations.switchMap(currentDispensaId, id -> 
                storageLocationDao.getAllLocationsSorted(id));
    }

    public static void cleanOrphanImages(android.content.Context context, java.util.function.Consumer<Integer> onComplete) {
        final android.content.Context appContext = context.getApplicationContext();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            java.io.File imagesDir = new java.io.File(appContext.getExternalFilesDir(null), "product_images");
            AppDatabase db = AppDatabase.getDatabase(appContext);
            cleanOrphanImages(db, imagesDir, appContext.getContentResolver(), onComplete);
        });
    }

    public static void cleanOrphanImages(AppDatabase db, java.io.File imagesDir, android.content.ContentResolver contentResolver, java.util.function.Consumer<Integer> onComplete) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            java.util.List<eu.frigo.dispensa.data.product.Product> products = 
                    db.productDao().getAllProductsListStatic();
            
            java.util.Set<String> validPaths = new java.util.HashSet<>();
            int countDbCleaned = 0;

            for (eu.frigo.dispensa.data.product.Product p : products) {
                if (p.getImageUrl() != null && p.hasCustomLocalImage()) {
                    String imgUrl = p.getImageUrl();
                    boolean exists = false;
                    try {
                        String filePath = null;
                        if (imgUrl.startsWith("file://")) {
                            filePath = android.net.Uri.parse(imgUrl).getPath();
                        } else if (imgUrl.startsWith("/")) {
                            filePath = imgUrl;
                        } else if (imgUrl.startsWith("content://") && contentResolver != null) {
                            try (java.io.InputStream is = contentResolver.openInputStream(android.net.Uri.parse(imgUrl))) {
                                if (is != null) exists = true;
                            } catch (Exception ignored) {}
                        }

                        if (filePath != null) {
                            java.io.File file = new java.io.File(filePath);
                            if (file.exists()) {
                                validPaths.add(file.getAbsolutePath());
                                exists = true;
                            }
                        }
                    } catch (Exception ignored) {}

                    if (!exists) {
                        // Riferimento nel DB presente ma file inesistente sul disco: resetta a default (null)
                        p.setImageUrl(null);
                        p.lastModified = System.currentTimeMillis();
                        db.productDao().update(p);
                        countDbCleaned++;
                    }
                }
            }

            int countFilesDeleted = 0;
            if (imagesDir != null && imagesDir.exists()) {
                java.io.File[] files = imagesDir.listFiles();
                if (files != null) {
                    for (java.io.File file : files) {
                        if (!validPaths.contains(file.getAbsolutePath())) {
                            if (file.delete()) countFilesDeleted++;
                        }
                    }
                }
            }
            
            if (onComplete != null) {
                onComplete.accept(countFilesDeleted + countDbCleaned);
            }
        });
    }

    // ---- Shopping List ----

    public LiveData<List<ShoppingItem>> getAllShoppingItems() {
        return Transformations.switchMap(currentDispensaId, id -> 
                shoppingItemDao.getAllItems(id));
    }

    public LiveData<Integer> getUncheckedShoppingCount() {
        return Transformations.switchMap(currentDispensaId, id -> 
                shoppingItemDao.getUncheckedCount(id));
    }

    public LiveData<List<String>> getAllShoppingItemNames() {
        return Transformations.switchMap(currentDispensaId, id -> 
                shoppingItemDao.getAllItemNames(id));
    }

    public void addToShoppingList(String productName) {
        addToShoppingList(productName, 1, null);
    }

    public void addToShoppingList(String productName, int quantity) {
        addToShoppingList(productName, quantity, null);
    }

    public void addToShoppingList(String productName, int quantity, @Nullable String productKey) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                int currentId = resolveEffectiveDispensaId();
                String normalizedKey = (productKey != null && !productKey.trim().isEmpty())
                        ? productKey.trim()
                        : null;
                ShoppingItem existing = shoppingItemDao.getItemByNameSync(productName, currentId);
                long now = System.currentTimeMillis();
                if (existing != null) {
                    if (existing.syncUuid == null || existing.syncUuid.trim().isEmpty()) {
                        existing.syncUuid = UUID.randomUUID().toString();
                    }
                    if (normalizedKey != null && (existing.productKey == null || existing.productKey.trim().isEmpty())) {
                        existing.productKey = normalizedKey;
                    }
                    existing.lastModified = now;
                    existing.setQuantity(existing.getQuantity() + quantity);
                    shoppingItemDao.update(existing);
                    recordSyncEvent("UPSERT_SHOPPING_ITEM", existing);
                } else {
                    ShoppingItem newItem = new ShoppingItem(productName, quantity, false);
                    newItem.dispensaId = currentId;
                    newItem.productKey = normalizedKey;
                    newItem.lastModified = now;
                    long id = shoppingItemDao.insert(newItem);
                    newItem.setId((int) id);
                    recordSyncEvent("UPSERT_SHOPPING_ITEM", newItem);
                }
            });
        });
    }

    public void resolveShoppingItemThumbnails(
            @Nullable List<ShoppingItem> items,
            @NonNull Consumer<Map<String, String>> callback) {
        if (items == null || items.isEmpty()) {
            callback.accept(Collections.emptyMap());
            return;
        }
        AppDatabase.databaseWriteExecutor.execute(() -> {
            int currentId = resolveEffectiveDispensaId();
            List<Product> products = productDao.getAllProductsListStatic(currentId);
            List<OpenFoodFactCacheEntity> cacheEntries = db.openFoodFactCacheDao().getAllOrderedByOldestSync();
            Map<String, String> result = ShoppingItemThumbnailResolver.resolveThumbnails(
                    items, products, cacheEntries);
            callback.accept(result);
        });
    }

    public void removeFromShoppingList(String productName) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                int currentId = resolveEffectiveDispensaId();
                ShoppingItem item = shoppingItemDao.getItemByNameSync(productName, currentId);
                if (item != null) {
                    item.lastModified = System.currentTimeMillis();
                    shoppingItemDao.deleteByName(productName, currentId);
                    recordSyncEvent("DELETE_SHOPPING_ITEM", item);
                }
            });
        });
    }

    public void decrementOrRemoveFromShoppingList(String productName, int quantityToSubtract) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                int currentId = resolveEffectiveDispensaId();
                ShoppingItem item = shoppingItemDao.getItemByNameSync(productName, currentId);
                if (item != null) {
                    long now = System.currentTimeMillis();
                    int remaining = item.getQuantity() - Math.max(1, quantityToSubtract);
                    item.lastModified = now;
                    if (remaining > 0) {
                        item.setQuantity(remaining);
                        shoppingItemDao.update(item);
                        recordSyncEvent("UPSERT_SHOPPING_ITEM", item);
                    } else {
                        shoppingItemDao.deleteByName(productName, currentId);
                        recordSyncEvent("DELETE_SHOPPING_ITEM", item);
                    }
                }
            });
        });
    }

    public void updateShoppingItem(ShoppingItem item) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                item.dispensaId = item.dispensaId > 0 ? item.dispensaId : resolveEffectiveDispensaId();
                if (item.syncUuid == null || item.syncUuid.trim().isEmpty()) {
                    ShoppingItem existing = item.getId() > 0 ? null : shoppingItemDao.getItemByNameSync(item.getName(), item.dispensaId);
                    item.syncUuid = (existing != null && existing.syncUuid != null) ? existing.syncUuid : UUID.randomUUID().toString();
                }
                item.lastModified = System.currentTimeMillis();
                shoppingItemDao.update(item);
                recordSyncEvent("UPSERT_SHOPPING_ITEM", item);
            });
        });
    }

    public void deleteShoppingItem(ShoppingItem item) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                item.lastModified = System.currentTimeMillis();
                shoppingItemDao.delete(item);
                recordSyncEvent("DELETE_SHOPPING_ITEM", item);
            });
        });
    }

    public void clearCheckedShoppingItems() {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                int currentId = resolveEffectiveDispensaId();
                List<ShoppingItem> checked = shoppingItemDao.getCheckedItemsSync(currentId);
                if (checked != null) {
                    long now = System.currentTimeMillis();
                    for (ShoppingItem item : checked) {
                        item.lastModified = now;
                        recordSyncEvent("DELETE_SHOPPING_ITEM", item);
                    }
                }
                shoppingItemDao.deleteChecked(currentId);
            });
        });
    }

    // ---- Stock Targets (issue #95) ----

    public LiveData<List<ProductStockTarget>> getAllStockTargets() {
        return Transformations.switchMap(currentDispensaId, stockTargetDao::getAllByDispensa);
    }

    public ProductStockTarget getStockTargetForProductSync(Product product) {
        if (product == null) return null;
        int dispensaId = product.dispensaId > 0 ? product.dispensaId : resolveEffectiveDispensaId();
        String productKey = ProductStockTarget.resolveProductKey(product);
        if (productKey == null) return null;
        return stockTargetDao.getByProductKeySync(dispensaId, productKey);
    }

    public void setOrClearStockTarget(Product product, int targetQuantity) {
        if (product == null) return;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                int dispensaId = product.dispensaId > 0 ? product.dispensaId : resolveEffectiveDispensaId();
                String productKey = ProductStockTarget.resolveProductKey(product);
                if (productKey == null) return;
                ProductStockTarget existing = stockTargetDao.getByProductKeySync(dispensaId, productKey);
                long now = System.currentTimeMillis();
                if (targetQuantity <= 0) {
                    if (existing != null) {
                        existing.lastModified = now;
                        stockTargetDao.delete(existing);
                        recordSyncEventForDispensa(dispensaId, "DELETE_STOCK_TARGET", existing);
                    }
                    return;
                }
                String barcode = (product.getBarcode() != null && !product.getBarcode().trim().isEmpty())
                        ? product.getBarcode().trim()
                        : null;
                String displayName = ProductStockTarget.resolveDisplayName(product);
                if (existing != null) {
                    existing.targetQuantity = targetQuantity;
                    if (!displayName.isEmpty()) {
                        existing.displayName = displayName;
                    }
                    if (existing.barcode == null && barcode != null) {
                        existing.barcode = barcode;
                    }
                    if (existing.syncUuid == null || existing.syncUuid.trim().isEmpty()) {
                        existing.syncUuid = UUID.randomUUID().toString();
                    }
                    existing.lastModified = now;
                    stockTargetDao.update(existing);
                    recordSyncEventForDispensa(dispensaId, "UPSERT_STOCK_TARGET", existing);
                } else {
                    ProductStockTarget created = new ProductStockTarget(
                            dispensaId,
                            productKey,
                            barcode,
                            displayName.isEmpty() ? productKey : displayName,
                            targetQuantity
                    );
                    created.lastModified = now;
                    long id = stockTargetDao.insert(created);
                    created.id = (int) id;
                    recordSyncEventForDispensa(dispensaId, "UPSERT_STOCK_TARGET", created);
                }
            });
        });
    }

    public void updateOrDeleteStockTarget(ProductStockTarget target, int targetQuantity) {
        if (target == null) return;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                int dispensaId = target.dispensaId > 0 ? target.dispensaId : resolveEffectiveDispensaId();
                ProductStockTarget existing = stockTargetDao.getByProductKeySync(dispensaId, target.productKey);
                if (existing == null) return;
                long now = System.currentTimeMillis();
                if (targetQuantity <= 0) {
                    existing.lastModified = now;
                    stockTargetDao.delete(existing);
                    recordSyncEventForDispensa(dispensaId, "DELETE_STOCK_TARGET", existing);
                } else {
                    existing.targetQuantity = targetQuantity;
                    existing.lastModified = now;
                    stockTargetDao.update(existing);
                    recordSyncEventForDispensa(dispensaId, "UPSERT_STOCK_TARGET", existing);
                }
            });
        });
    }

    public void reconcileStockTargetOnConsume(Product product) {
        if (product == null) return;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            db.runInTransaction(() -> {
                int dispensaId = product.dispensaId > 0 ? product.dispensaId : resolveEffectiveDispensaId();
                String productKey = ProductStockTarget.resolveProductKey(product);
                StockTargetReconciler.reconcileOnConsume(
                        db,
                        dispensaId,
                        productKey,
                        System.currentTimeMillis(),
                        item -> recordSyncEventForDispensa(dispensaId, "UPSERT_SHOPPING_ITEM", item)
                );
            });
        });
    }

    private void recordSyncEventForDispensa(int dispensaId, String action, Object payload) {
        SyncOutbox entry = new SyncOutbox();
        entry.syncId = UUID.randomUUID().toString();
        entry.dispensaId = dispensaId > 0 ? dispensaId : resolveEffectiveDispensaId();
        entry.dataType = action;
        Object payloadToSerialize = payload;
        if (payload instanceof Product) {
            Product p = (Product) payload;
            if (p.hasCustomLocalImage()) {
                payloadToSerialize = p.createExportCopy();
            }
        }
        entry.payload = gson.toJson(payloadToSerialize);
        entry.timestamp = System.currentTimeMillis();
        syncOutboxDao.insert(entry);
        SyncBus.getInstance().post(new SyncBus.LocalChangeDetected());
    }

    // ---- Deep Link & Voice Assistant Helpers ----

    public static class ManualInsertResult {
        public final Product savedProduct;
        public final Product previousProduct;
        public final boolean wasIncremented;
        public final String resolvedLocationKey;
        public final String resolvedLocationName;

        public ManualInsertResult(
                Product savedProduct,
                Product previousProduct,
                boolean wasIncremented,
                String resolvedLocationKey,
                String resolvedLocationName) {
            this.savedProduct = savedProduct;
            this.previousProduct = previousProduct;
            this.wasIncremented = wasIncremented;
            this.resolvedLocationKey = resolvedLocationKey;
            this.resolvedLocationName = resolvedLocationName;
        }
    }

    /**
     * Searches active products ({@code quantity > 0}) in the current pantry matching {@code rawQuery}
     * using accent- and case-insensitive normalization. Results are ordered by relevance
     * (exact match → startsWith → contains) and then by earliest expiry date.
     */
    public List<Product> findActiveProductsByQuerySync(String rawQuery) {
        String normalizedQuery = eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator.normalizeName(rawQuery);
        List<Product> results = new ArrayList<>();
        if (!normalizedQuery.isEmpty()) {
            int dispensaId = resolveEffectiveDispensaId();
            List<Product> activeProducts = productDao.getActiveProductsByDispensaSync(dispensaId);
            List<Product> exactMatches = new ArrayList<>();
            List<Product> prefixMatches = new ArrayList<>();
            List<Product> containsMatches = new ArrayList<>();
            if (activeProducts != null) {
                for (Product p : activeProducts) {
                    String normalizedProduct = eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator.normalizeName(p.getProductName());
                    if (normalizedProduct.isEmpty()) {
                        continue;
                    }
                    if (normalizedProduct.equals(normalizedQuery)) {
                        exactMatches.add(p);
                    } else if (normalizedProduct.startsWith(normalizedQuery)) {
                        prefixMatches.add(p);
                    } else if (normalizedProduct.contains(normalizedQuery)) {
                        containsMatches.add(p);
                    }
                }
            }
            results.addAll(exactMatches);
            results.addAll(prefixMatches);
            results.addAll(containsMatches);
        }
        return results;
    }

    public void findActiveProductsByQueryAsync(String rawQuery, java.util.function.Consumer<List<Product>> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            List<Product> results = findActiveProductsByQuerySync(rawQuery);
            if (callback != null) {
                callback.accept(results);
            }
        });
    }

    /**
     * Resolves the target storage location for the current pantry, then either increments an
     * existing identical lot ({@code barcode + expiryDate + storageLocation}) or inserts a new
     * manual product, recording the corresponding {@code UPSERT_PRODUCT} sync outbox event.
     */
    public void insertOrIncrementManualProductAsync(
            String productName,
            String syntheticBarcode,
            Long expiryDate,
            int quantity,
            java.util.function.Function<List<StorageLocation>, String> locationKeyResolver,
            java.util.function.Consumer<ManualInsertResult> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final ManualInsertResult[] holder = new ManualInsertResult[1];
            db.runInTransaction(() -> {
                int dispensaId = resolveEffectiveDispensaId();
                List<StorageLocation> locations = storageLocationDao.getAllLocationsSortedSync(dispensaId);
                String resolvedLocationKey = locationKeyResolver != null ? locationKeyResolver.apply(locations) : null;
                if (resolvedLocationKey == null || resolvedLocationKey.trim().isEmpty()) {
                    StorageLocation def = storageLocationDao.getDefaultLocationSync(dispensaId);
                    resolvedLocationKey = def != null ? def.getInternalKey() : PredefinedData.LOCATION_PANTRY;
                }
                String resolvedLocationName = null;
                if (locations != null) {
                    for (StorageLocation loc : locations) {
                        if (loc != null && resolvedLocationKey.equals(loc.getInternalKey())) {
                            resolvedLocationName = loc.getName();
                            break;
                        }
                    }
                }

                int safeQuantity = Math.max(1, quantity);
                Long normalizedExpiry = expiryDate != null ? expiryDate : 0L;
                long now = System.currentTimeMillis();
                Product existing = productDao.getProductByLotKeySync(syntheticBarcode, normalizedExpiry, resolvedLocationKey, dispensaId);
                if (existing != null) {
                    Product beforeSnapshot = existing.copyWithNewQuantity(existing.getQuantity());
                    existing.setQuantity(existing.getQuantity() + safeQuantity);
                    existing.lastModified = now;
                    productDao.update(existing);
                    recordSyncEvent("UPSERT_PRODUCT", existing);
                    holder[0] = new ManualInsertResult(existing, beforeSnapshot, true, resolvedLocationKey, resolvedLocationName);
                } else {
                    Product newProduct = new Product(
                            syntheticBarcode,
                            safeQuantity,
                            normalizedExpiry,
                            productName,
                            null,
                            resolvedLocationKey,
                            0L,
                            -1
                    );
                    newProduct.dispensaId = dispensaId;
                    newProduct.lastModified = now;
                    long insertedId = productDao.insert(newProduct);
                    newProduct.setId((int) insertedId);
                    recordSyncEvent("UPSERT_PRODUCT", newProduct);
                    holder[0] = new ManualInsertResult(newProduct, null, false, resolvedLocationKey, resolvedLocationName);
                }
            });
            if (callback != null) {
                callback.accept(holder[0]);
            }
        });
    }

    // ---- Shopping List -> Inventory Transfer (issue #112) ----

    public void loadCheckedShoppingTransferItemsAsync(
            @NonNull Consumer<ShoppingTransferItem.LoadData> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            int dispensaId = resolveEffectiveDispensaId();
            List<ShoppingItem> checkedItems = shoppingItemDao.getCheckedItemsSync(dispensaId);
            List<StorageLocation> locations = storageLocationDao.getAllLocationsSortedSync(dispensaId);
            if (locations == null) {
                locations = Collections.emptyList();
            }
            StorageLocation defaultLoc = storageLocationDao.getDefaultLocationSync(dispensaId);
            String defaultLocKey = defaultLoc != null
                    ? defaultLoc.getInternalKey()
                    : PredefinedData.LOCATION_PANTRY;

            List<Product> products = productDao.getAllProductsListStatic(dispensaId);
            List<OpenFoodFactCacheEntity> cacheEntries = db.openFoodFactCacheDao().getAllOrderedByOldestSync();
            Map<String, String> thumbnails = ShoppingItemThumbnailResolver.resolveThumbnails(
                    checkedItems, products, cacheEntries);

            List<ShoppingTransferItem> transferItems = new ArrayList<>();
            if (checkedItems != null) {
                for (ShoppingItem item : checkedItems) {
                    if (item == null || item.getName() == null || item.getName().trim().isEmpty()) {
                        continue;
                    }
                    Product template = findMatchingTemplateProduct(products, item.productKey, item.getName());
                    String suggestedLoc = (template != null && template.getStorageLocation() != null && !template.getStorageLocation().trim().isEmpty())
                            ? template.getStorageLocation().trim()
                            : defaultLocKey;
                    String imageUrl = thumbnails.get(ShoppingItemThumbnailResolver.itemKey(item));
                    transferItems.add(new ShoppingTransferItem(
                            item.getId(),
                            item.syncUuid,
                            item.getName().trim(),
                            item.productKey,
                            Math.max(1, item.getQuantity()),
                            0L,
                            suggestedLoc,
                            imageUrl,
                            true));
                }
            }
            callback.accept(new ShoppingTransferItem.LoadData(transferItems, locations, defaultLocKey));
        });
    }

    public void transferShoppingItemsToInventoryAsync(
            @Nullable List<ShoppingTransferItem> items,
            @Nullable Consumer<Integer> callback) {
        if (items == null || items.isEmpty()) {
            if (callback != null) {
                callback.accept(0);
            }
            return;
        }
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final int[] transferred = {0};
            db.runInTransaction(() -> {
                int dispensaId = resolveEffectiveDispensaId();
                StorageLocation defaultLoc = storageLocationDao.getDefaultLocationSync(dispensaId);
                String defaultLocKey = defaultLoc != null
                        ? defaultLoc.getInternalKey()
                        : PredefinedData.LOCATION_PANTRY;
                List<Product> existingProducts = productDao.getAllProductsListStatic(dispensaId);
                long now = System.currentTimeMillis();

                for (ShoppingTransferItem transferItem : items) {
                    if (transferItem == null || !transferItem.selected) {
                        continue;
                    }
                    String trimmedName = transferItem.name.trim();
                    if (trimmedName.isEmpty()) {
                        continue;
                    }

                    String barcode = (transferItem.productKey != null && !transferItem.productKey.trim().isEmpty())
                            ? transferItem.productKey.trim()
                            : SyntheticBarcodeGenerator.generate(trimmedName);

                    Product template = findMatchingTemplateProduct(existingProducts, transferItem.productKey, trimmedName);
                    String resolvedLocationKey = (transferItem.storageLocationKey != null && !transferItem.storageLocationKey.trim().isEmpty())
                            ? transferItem.storageLocationKey.trim()
                            : (template != null && template.getStorageLocation() != null && !template.getStorageLocation().trim().isEmpty()
                                    ? template.getStorageLocation().trim()
                                    : defaultLocKey);

                    String resolvedImageUrl = (transferItem.imageUrl != null && !transferItem.imageUrl.trim().isEmpty())
                            ? transferItem.imageUrl.trim()
                            : (template != null ? template.getImageUrl() : null);

                    Long normalizedExpiry = (transferItem.expiryDate != null && transferItem.expiryDate > 0L)
                            ? transferItem.expiryDate
                            : 0L;
                    int safeQuantity = Math.max(1, transferItem.quantity);

                    Product existingLot = productDao.getProductByLotKeySync(barcode, normalizedExpiry, resolvedLocationKey, dispensaId);
                    if (existingLot != null) {
                        existingLot.setQuantity(existingLot.getQuantity() + safeQuantity);
                        if ((existingLot.getImageUrl() == null || existingLot.getImageUrl().trim().isEmpty())
                                && resolvedImageUrl != null && !resolvedImageUrl.trim().isEmpty()) {
                            existingLot.setImageUrl(resolvedImageUrl);
                        }
                        existingLot.lastModified = now;
                        productDao.update(existingLot);
                        recordSyncEvent("UPSERT_PRODUCT", existingLot);
                    } else {
                        Product newProduct = new Product(
                                barcode,
                                safeQuantity,
                                normalizedExpiry,
                                trimmedName,
                                resolvedImageUrl,
                                resolvedLocationKey,
                                0L,
                                -1
                        );
                        newProduct.dispensaId = dispensaId;
                        newProduct.lastModified = now;
                        long insertedId = productDao.insert(newProduct);
                        newProduct.setId((int) insertedId);
                        if (template != null) {
                            List<ProductCategoryLink> templateLinks =
                                    productCategoryLinkDao.getProductCategoryLinksByProductIdSync(template.getId());
                            if (templateLinks != null && !templateLinks.isEmpty()) {
                                List<ProductCategoryLink> copied = new ArrayList<>(templateLinks.size());
                                for (ProductCategoryLink link : templateLinks) {
                                    copied.add(new ProductCategoryLink((int) insertedId, link.categoryIdFk));
                                }
                                productCategoryLinkDao.insertAll(copied);
                            }
                        }
                        recordSyncEvent("UPSERT_PRODUCT", newProduct);
                    }

                    // Remove corresponding shopping item atomically
                    ShoppingItem toDelete = null;
                    if (transferItem.shoppingItemSyncUuid != null && !transferItem.shoppingItemSyncUuid.trim().isEmpty()) {
                        toDelete = shoppingItemDao.getItemBySyncUuidSync(transferItem.shoppingItemSyncUuid.trim(), dispensaId);
                    }
                    if (toDelete == null) {
                        List<ShoppingItem> all = shoppingItemDao.getAllItemsSync(dispensaId);
                        if (all != null) {
                            for (ShoppingItem candidate : all) {
                                if (candidate != null && candidate.getId() == transferItem.shoppingItemId) {
                                    toDelete = candidate;
                                    break;
                                }
                            }
                        }
                    }
                    if (toDelete != null) {
                        toDelete.lastModified = now;
                        shoppingItemDao.delete(toDelete);
                        recordSyncEvent("DELETE_SHOPPING_ITEM", toDelete);
                    }
                    transferred[0]++;
                }
            });
            if (callback != null) {
                callback.accept(transferred[0]);
            }
        });
    }

    @Nullable
    private Product findMatchingTemplateProduct(
            @Nullable List<Product> products,
            @Nullable String productKey,
            @Nullable String name) {
        if (products == null || products.isEmpty()) {
            return null;
        }
        String trimmedKey = (productKey != null && !productKey.trim().isEmpty()) ? productKey.trim() : null;
        if (trimmedKey != null) {
            for (Product p : products) {
                if (p == null) continue;
                String candidateKey = ProductStockTarget.resolveProductKey(p);
                if (trimmedKey.equals(candidateKey)) {
                    return p;
                }
            }
        }
        String normalizedName = SyntheticBarcodeGenerator.normalizeName(name);
        if (!normalizedName.isEmpty()) {
            for (Product p : products) {
                if (p == null) continue;
                if (normalizedName.equals(SyntheticBarcodeGenerator.normalizeName(p.getProductName()))) {
                    return p;
                }
            }
        }
        return null;
    }
}
