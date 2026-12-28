package eu.frigo.dispensa.data.sync;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.category.ProductCategoryLink;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItem;
import eu.frigo.dispensa.data.stocktarget.ProductStockTarget;
import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.sync.core.engine.PantryDataBridge;
import eu.frigo.dispensa.sync.core.engine.PantryOutboxItem;
import eu.frigo.dispensa.sync.core.model.PantryEvent;

public class RoomPantryDataBridge implements PantryDataBridge {
    private final AppDatabase db;
    private final Gson gson;

    public RoomPantryDataBridge(AppDatabase db) {
        this.db = db;
        this.gson = new Gson();
    }

    private static class SnapshotDto {
        @com.google.gson.annotations.SerializedName("timestamp")
        public long timestamp;
        @com.google.gson.annotations.SerializedName("products")
        public List<Product> products;
        @com.google.gson.annotations.SerializedName("locations")
        public List<StorageLocation> locations;
        @com.google.gson.annotations.SerializedName(value = "shoppingItems", alternate = {"shopping_items"})
        public List<ShoppingItem> shoppingItems;
        @com.google.gson.annotations.SerializedName(value = "stockTargets", alternate = {"stock_targets"})
        public List<ProductStockTarget> stockTargets;
    }

    @Override
    public List<PantryOutboxItem> getPendingOutboxEvents(int dispensaId) {
        List<SyncOutbox> entries = db.syncOutboxDao().getPendingChangesSync(dispensaId);
        List<PantryOutboxItem> items = new ArrayList<>();
        for (SyncOutbox entry : entries) {
            String payload = entry.payload;
            if (PantryEvent.ACTION_UPSERT_PRODUCT.equals(entry.dataType) && payload != null) {
                try {
                    Product p = gson.fromJson(payload, Product.class);
                    if (p != null) {
                        if (p.categoryTags == null && p.id > 0) {
                            p.categoryTags = loadCategoryTagsForProduct(p.id);
                        }
                        payload = gson.toJson(p.createExportCopy());
                    }
                } catch (Exception ignored) {}
            }
            items.add(new PantryOutboxItem(entry.syncId, entry.dataType, payload, entry.timestamp));
        }
        return items;
    }

    @Override
    public void markEventsAsSynced(List<String> syncIds) {
        db.syncOutboxDao().markAsSynced(syncIds);
    }

    @Override
    public String createSnapshotJson(int dispensaId) {
        SnapshotDto dto = new SnapshotDto();
        dto.timestamp = System.currentTimeMillis();
        List<Product> rawProducts = db.productDao().getAllProductsListStatic(dispensaId);
        List<Product> snapshotProducts = new ArrayList<>();
        if (rawProducts != null) {
            for (Product p : rawProducts) {
                Product exportCopy = p.createExportCopy();
                exportCopy.categoryTags = loadCategoryTagsForProduct(p.id);
                snapshotProducts.add(exportCopy);
            }
        }
        dto.products = snapshotProducts;
        dto.locations = db.storageLocationDao().getAllLocationsSortedSync(dispensaId);
        dto.shoppingItems = db.shoppingItemDao().getAllItemsSync(dispensaId);
        dto.stockTargets = db.productStockTargetDao().getAllByDispensaSync(dispensaId);
        return gson.toJson(dto);
    }

    @Override
    public void applySnapshotJson(String snapshotJson, int dispensaId) {
        SnapshotDto snapshot = gson.fromJson(snapshotJson, SnapshotDto.class);
        if (snapshot == null) return;

        db.runInTransaction(() -> {
            List<SyncOutbox> pendingChanges = db.syncOutboxDao().getPendingChangesSync(dispensaId);
            java.util.List<Product> pendingDeletedProducts = new ArrayList<>();
            java.util.Set<String> pendingDeletedLocationKeys = new java.util.HashSet<>();
            java.util.Set<String> pendingDeletedShoppingUuids = new java.util.HashSet<>();
            java.util.Set<String> pendingDeletedShoppingNames = new java.util.HashSet<>();
            java.util.Set<String> pendingDeletedTargetUuids = new java.util.HashSet<>();
            java.util.Set<String> pendingDeletedTargetKeys = new java.util.HashSet<>();

            if (pendingChanges != null) {
                for (SyncOutbox entry : pendingChanges) {
                    if (entry.payload == null) continue;
                    try {
                        if (PantryEvent.ACTION_DELETE_PRODUCT.equals(entry.dataType)) {
                            Product delP = gson.fromJson(entry.payload, Product.class);
                            if (delP != null) {
                                pendingDeletedProducts.add(delP);
                            }
                        } else if (PantryEvent.ACTION_DELETE_LOCATION.equals(entry.dataType)) {
                            StorageLocation delL = gson.fromJson(entry.payload, StorageLocation.class);
                            if (delL != null && delL.internalKey != null) {
                                pendingDeletedLocationKeys.add(delL.internalKey);
                            }
                        } else if (PantryEvent.ACTION_DELETE_SHOPPING_ITEM.equals(entry.dataType)) {
                            ShoppingItem delS = gson.fromJson(entry.payload, ShoppingItem.class);
                            if (delS != null) {
                                if (delS.syncUuid != null && !delS.syncUuid.trim().isEmpty()) {
                                    pendingDeletedShoppingUuids.add(delS.syncUuid.trim());
                                }
                                if (delS.name != null) {
                                    pendingDeletedShoppingNames.add(delS.name.trim().toLowerCase());
                                }
                            }
                        } else if (PantryEvent.ACTION_DELETE_STOCK_TARGET.equals(entry.dataType)) {
                            ProductStockTarget delT = gson.fromJson(entry.payload, ProductStockTarget.class);
                            if (delT != null) {
                                if (delT.syncUuid != null && !delT.syncUuid.trim().isEmpty()) {
                                    pendingDeletedTargetUuids.add(delT.syncUuid.trim());
                                }
                                if (delT.productKey != null && !delT.productKey.trim().isEmpty()) {
                                    pendingDeletedTargetKeys.add(delT.productKey.trim());
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }

            if (snapshot.locations != null) {
                for (StorageLocation remote : snapshot.locations) {
                    if (remote.internalKey != null && pendingDeletedLocationKeys.contains(remote.internalKey)) {
                        continue;
                    }
                    remote.dispensaId = dispensaId;
                    StorageLocation local = db.storageLocationDao().getLocationByInternalKeySync(remote.internalKey, dispensaId);
                    if (local == null || remote.lastModified > local.lastModified) {
                        remote.id = (local != null) ? local.id : 0;
                        db.storageLocationDao().insert(remote);
                    }
                }
            }
            if (snapshot.products != null) {
                for (Product p : snapshot.products) {
                    if (isPendingDeletedProduct(p, pendingDeletedProducts)) {
                        continue;
                    }
                    upsertRemoteProduct(p, dispensaId);
                }
            }
            if (snapshot.shoppingItems != null) {
                for (ShoppingItem s : snapshot.shoppingItems) {
                    if ((s.syncUuid != null && pendingDeletedShoppingUuids.contains(s.syncUuid.trim()))
                            || (s.name != null && pendingDeletedShoppingNames.contains(s.name.trim().toLowerCase()))) {
                        continue;
                    }
                    upsertRemoteShoppingItem(s, dispensaId);
                }
            }
            if (snapshot.stockTargets != null) {
                for (ProductStockTarget t : snapshot.stockTargets) {
                    if ((t.syncUuid != null && pendingDeletedTargetUuids.contains(t.syncUuid.trim()))
                            || (t.productKey != null && pendingDeletedTargetKeys.contains(t.productKey.trim()))) {
                        continue;
                    }
                    upsertRemoteStockTarget(t, dispensaId);
                }
            }
        });
    }

    private boolean isPendingDeletedProduct(Product remote, List<Product> pendingDeletedProducts) {
        if (remote == null || pendingDeletedProducts == null) return false;
        for (Product del : pendingDeletedProducts) {
            if (isSameProductIdentity(del, remote)) {
                return true;
            }
        }
        return false;
    }

    private boolean isSameProductIdentity(Product a, Product b) {
        if (a == null || b == null) return false;
        boolean aHasUuid = a.syncUuid != null && !a.syncUuid.trim().isEmpty() && !a.syncUuid.startsWith("prod_");
        boolean bHasUuid = b.syncUuid != null && !b.syncUuid.trim().isEmpty() && !b.syncUuid.startsWith("prod_");
        if (aHasUuid && bHasUuid) {
            return a.syncUuid.trim().equals(b.syncUuid.trim());
        }
        boolean sameBarcode = java.util.Objects.equals(a.barcode, b.barcode);
        boolean sameExpiry = java.util.Objects.equals(a.expiryDate, b.expiryDate);
        boolean sameLocation = java.util.Objects.equals(a.getStorageLocation(), b.getStorageLocation());
        if (sameBarcode && sameExpiry && sameLocation) {
            if (b.barcode == null || b.barcode.trim().isEmpty()) {
                return a.getProductName() != null && b.getProductName() != null
                        && a.getProductName().equalsIgnoreCase(b.getProductName());
            }
            return true;
        }
        return false;
    }

    private boolean hasNewerPendingDeleteForProduct(Product remote, int dispensaId, long remoteEventTimestamp) {
        List<SyncOutbox> pendingChanges = db.syncOutboxDao().getPendingChangesSync(dispensaId);
        if (pendingChanges == null) return false;
        long remoteModified = Math.max(remoteEventTimestamp, remote.lastModified);
        for (SyncOutbox entry : pendingChanges) {
            if (PantryEvent.ACTION_DELETE_PRODUCT.equals(entry.dataType) && entry.payload != null) {
                try {
                    Product delP = gson.fromJson(entry.payload, Product.class);
                    if (delP != null && isSameProductIdentity(delP, remote)) {
                        long delTs = Math.max(entry.timestamp, delP.lastModified);
                        if (delTs >= remoteModified) {
                            return true;
                        }
                    }
                } catch (Exception ignored) {}
            }
        }
        return false;
    }

    @Override
    public void applyEvent(String action, String payloadJson, long eventTimestamp, int dispensaId) {
        db.runInTransaction(() -> {
            if (payloadJson == null) return;
            switch (action) {
                case PantryEvent.ACTION_UPSERT_PRODUCT:
                    Product remoteP = gson.fromJson(payloadJson, Product.class);
                    if (remoteP != null) {
                        if (!hasNewerPendingDeleteForProduct(remoteP, dispensaId, eventTimestamp)) {
                            upsertRemoteProduct(remoteP, dispensaId);
                        }
                    }
                    break;
                case PantryEvent.ACTION_DELETE_PRODUCT:
                    Product toDelete = gson.fromJson(payloadJson, Product.class);
                    if (toDelete != null) {
                        Product localDel = findLocalProduct(toDelete, dispensaId);
                        if (localDel != null && eventTimestamp >= localDel.lastModified) {
                            db.productDao().delete(localDel);
                        }
                    }
                    break;
                case PantryEvent.ACTION_UPSERT_LOCATION:
                    StorageLocation remoteL = gson.fromJson(payloadJson, StorageLocation.class);
                    if (remoteL != null) {
                        remoteL.dispensaId = dispensaId;
                        StorageLocation localL = db.storageLocationDao().getLocationByInternalKeySync(remoteL.internalKey, dispensaId);
                        if (localL == null || remoteL.lastModified > localL.lastModified) {
                            remoteL.id = (localL != null) ? localL.id : 0;
                            db.storageLocationDao().insert(remoteL);
                        }
                    }
                    break;
                case PantryEvent.ACTION_DELETE_LOCATION:
                    StorageLocation locToDelete = gson.fromJson(payloadJson, StorageLocation.class);
                    if (locToDelete != null && locToDelete.internalKey != null) {
                        StorageLocation localLoc = db.storageLocationDao().getLocationByInternalKeySync(locToDelete.internalKey, dispensaId);
                        if (localLoc != null && eventTimestamp >= localLoc.lastModified) {
                            StorageLocation defaultLoc = db.storageLocationDao().getDefaultLocationSync(dispensaId);
                            String fallbackKey = defaultLoc != null ? defaultLoc.internalKey : PredefinedData.LOCATION_ALL;
                            db.productDao().updateProductLocation(localLoc.internalKey, fallbackKey, dispensaId);
                            db.storageLocationDao().delete(localLoc);
                        }
                    }
                    break;
                case PantryEvent.ACTION_UPSERT_SHOPPING_ITEM:
                    ShoppingItem remoteS = gson.fromJson(payloadJson, ShoppingItem.class);
                    if (remoteS != null) {
                        upsertRemoteShoppingItem(remoteS, dispensaId);
                    }
                    break;
                case PantryEvent.ACTION_DELETE_SHOPPING_ITEM:
                    ShoppingItem shopToDelete = gson.fromJson(payloadJson, ShoppingItem.class);
                    if (shopToDelete != null) {
                        ShoppingItem localShop = findLocalShoppingItem(shopToDelete, dispensaId);
                        if (localShop != null && eventTimestamp >= localShop.lastModified) {
                            db.shoppingItemDao().delete(localShop);
                        }
                    }
                    break;
                case PantryEvent.ACTION_UPSERT_STOCK_TARGET:
                    ProductStockTarget remoteT = gson.fromJson(payloadJson, ProductStockTarget.class);
                    if (remoteT != null) {
                        if (!hasNewerPendingDeleteForStockTarget(remoteT, dispensaId, eventTimestamp)) {
                            upsertRemoteStockTarget(remoteT, dispensaId);
                        }
                    }
                    break;
                case PantryEvent.ACTION_DELETE_STOCK_TARGET:
                    ProductStockTarget targetToDelete = gson.fromJson(payloadJson, ProductStockTarget.class);
                    if (targetToDelete != null) {
                        ProductStockTarget localTarget = findLocalStockTarget(targetToDelete, dispensaId);
                        if (localTarget != null && eventTimestamp >= localTarget.lastModified) {
                            db.productStockTargetDao().delete(localTarget);
                        }
                    }
                    break;
            }
        });
    }

    private Product findLocalProduct(Product remote, int dispensaId) {
        boolean remoteHasUuid = remote.syncUuid != null && !remote.syncUuid.trim().isEmpty();
        if (remoteHasUuid) {
            Product byUuid = db.productDao().getProductBySyncUuidSync(remote.syncUuid.trim(), dispensaId);
            if (byUuid != null) {
                return byUuid;
            }
        }
        Product byLot = db.productDao().getProductByLotKeySync(remote.barcode, remote.expiryDate, remote.getStorageLocation(), dispensaId);
        if (byLot != null) {
            boolean localHasRealUuid = byLot.syncUuid != null
                    && !byLot.syncUuid.trim().isEmpty()
                    && !byLot.syncUuid.startsWith("prod_");
            if (remoteHasUuid && localHasRealUuid && !remote.syncUuid.trim().equals(byLot.syncUuid.trim())) {
                return null;
            }
            if ((remote.barcode == null || remote.barcode.trim().isEmpty())
                    && remote.getProductName() != null
                    && byLot.getProductName() != null
                    && !remote.getProductName().equalsIgnoreCase(byLot.getProductName())) {
                return null;
            }
        }
        return byLot;
    }

    private void upsertRemoteProduct(Product remoteP, int dispensaId) {
        remoteP.dispensaId = dispensaId;
        if (remoteP.hasCustomLocalImage()) {
            remoteP.setImageUrl(null);
        }
        remoteP.validateImageUrlExistence();

        Product localP = findLocalProduct(remoteP, dispensaId);
        if (localP == null || remoteP.lastModified > localP.lastModified) {
            remoteP.id = (localP != null) ? localP.id : 0;
            if (remoteP.syncUuid == null || remoteP.syncUuid.trim().isEmpty()) {
                remoteP.syncUuid = (localP != null && localP.syncUuid != null && !localP.syncUuid.trim().isEmpty())
                        ? localP.syncUuid
                        : UUID.randomUUID().toString();
            }
            long savedId = db.productDao().upsertPreservingLinks(remoteP);
            int targetProductId = (int) savedId;
            if (remoteP.categoryTags != null) {
                syncCategoryLinksForProduct(targetProductId, remoteP.categoryTags);
            }
        }
    }

    private ShoppingItem findLocalShoppingItem(ShoppingItem remote, int dispensaId) {
        boolean remoteHasUuid = remote.syncUuid != null && !remote.syncUuid.trim().isEmpty();
        if (remoteHasUuid) {
            ShoppingItem byUuid = db.shoppingItemDao().getItemBySyncUuidSync(remote.syncUuid.trim(), dispensaId);
            if (byUuid != null) {
                return byUuid;
            }
        }
        if (remote.name != null) {
            ShoppingItem byName = db.shoppingItemDao().getItemByNameSync(remote.name, dispensaId);
            if (byName != null) {
                boolean localHasRealUuid = byName.syncUuid != null
                        && !byName.syncUuid.trim().isEmpty()
                        && !byName.syncUuid.startsWith("shop_");
                if (remoteHasUuid && localHasRealUuid && !remote.syncUuid.trim().equals(byName.syncUuid.trim())) {
                    return null;
                }
            }
            return byName;
        }
        return null;
    }

    private void upsertRemoteShoppingItem(ShoppingItem remoteS, int dispensaId) {
        remoteS.dispensaId = dispensaId;
        ShoppingItem localS = findLocalShoppingItem(remoteS, dispensaId);
        if (localS == null || remoteS.lastModified > localS.lastModified) {
            remoteS.id = (localS != null) ? localS.id : 0;
            if (remoteS.syncUuid == null || remoteS.syncUuid.trim().isEmpty()) {
                remoteS.syncUuid = (localS != null && localS.syncUuid != null && !localS.syncUuid.trim().isEmpty())
                        ? localS.syncUuid
                        : UUID.randomUUID().toString();
            }
            if (remoteS.id > 0) {
                db.shoppingItemDao().update(remoteS);
            } else {
                db.shoppingItemDao().insert(remoteS);
            }
        }
    }

    private ProductStockTarget findLocalStockTarget(ProductStockTarget remote, int dispensaId) {
        if (remote == null) return null;
        if (remote.syncUuid != null && !remote.syncUuid.trim().isEmpty()) {
            ProductStockTarget byUuid = db.productStockTargetDao().getBySyncUuidSync(dispensaId, remote.syncUuid.trim());
            if (byUuid != null) {
                return byUuid;
            }
        }
        if (remote.productKey != null && !remote.productKey.trim().isEmpty()) {
            return db.productStockTargetDao().getByProductKeySync(dispensaId, remote.productKey.trim());
        }
        return null;
    }

    private boolean hasNewerPendingDeleteForStockTarget(ProductStockTarget remote, int dispensaId, long remoteEventTimestamp) {
        List<SyncOutbox> pendingChanges = db.syncOutboxDao().getPendingChangesSync(dispensaId);
        if (pendingChanges == null) return false;
        long remoteModified = Math.max(remoteEventTimestamp, remote.lastModified);
        for (SyncOutbox entry : pendingChanges) {
            if (PantryEvent.ACTION_DELETE_STOCK_TARGET.equals(entry.dataType) && entry.payload != null) {
                try {
                    ProductStockTarget delT = gson.fromJson(entry.payload, ProductStockTarget.class);
                    if (delT == null) continue;
                    boolean sameUuid = delT.syncUuid != null && remote.syncUuid != null
                            && !delT.syncUuid.trim().isEmpty()
                            && delT.syncUuid.trim().equals(remote.syncUuid.trim());
                    boolean sameKey = delT.productKey != null && remote.productKey != null
                            && !delT.productKey.trim().isEmpty()
                            && delT.productKey.trim().equals(remote.productKey.trim());
                    if (sameUuid || sameKey) {
                        long delTs = Math.max(entry.timestamp, delT.lastModified);
                        if (delTs >= remoteModified) {
                            return true;
                        }
                    }
                } catch (Exception ignored) {}
            }
        }
        return false;
    }

    private void upsertRemoteStockTarget(ProductStockTarget remoteT, int dispensaId) {
        if (remoteT == null || remoteT.productKey == null || remoteT.productKey.trim().isEmpty()) {
            return;
        }
        remoteT.dispensaId = dispensaId;
        remoteT.productKey = remoteT.productKey.trim();
        if (remoteT.displayName == null) {
            remoteT.displayName = remoteT.productKey;
        }
        ProductStockTarget localT = findLocalStockTarget(remoteT, dispensaId);
        if (localT == null || remoteT.lastModified > localT.lastModified) {
            remoteT.id = (localT != null) ? localT.id : 0;
            if (remoteT.syncUuid == null || remoteT.syncUuid.trim().isEmpty()) {
                remoteT.syncUuid = (localT != null && localT.syncUuid != null && !localT.syncUuid.trim().isEmpty())
                        ? localT.syncUuid
                        : UUID.randomUUID().toString();
            }
            if (remoteT.id > 0) {
                db.productStockTargetDao().update(remoteT);
            } else {
                db.productStockTargetDao().insert(remoteT);
            }
        }
    }

    private List<String> loadCategoryTagsForProduct(int productId) {
        List<String> tags = new ArrayList<>();
        List<ProductCategoryLink> allLinks = db.productCategoryLinkDao().getAllProductCategoryLinksSync();
        if (allLinks != null) {
            for (ProductCategoryLink link : allLinks) {
                if (link.productIdFk == productId) {
                    CategoryDefinition def = db.categoryDefinitionDao().getCategoryDefinitionById(link.categoryIdFk);
                    if (def != null && def.tagName != null && !def.tagName.trim().isEmpty()) {
                        tags.add(def.tagName.trim());
                    }
                }
            }
        }
        return tags;
    }

    private void syncCategoryLinksForProduct(int productId, List<String> categoryTags) {
        db.productCategoryLinkDao().deleteByProductId(productId);
        if (categoryTags == null || categoryTags.isEmpty()) {
            return;
        }
        List<ProductCategoryLink> linksToInsert = new ArrayList<>();
        for (String tag : categoryTags) {
            if (tag == null || tag.trim().isEmpty()) continue;
            String cleanTag = tag.trim();
            CategoryDefinition existing = db.categoryDefinitionDao().getCategoryByTagName(cleanTag);
            int catId;
            if (existing == null) {
                CategoryDefinition newDef = new CategoryDefinition(cleanTag);
                if (cleanTag.contains(":")) {
                    newDef.setLanguageCode(cleanTag.split(":")[0]);
                }
                long insertedId = db.categoryDefinitionDao().insertIgnore(newDef);
                if (insertedId == -1) {
                    CategoryDefinition reloaded = db.categoryDefinitionDao().getCategoryByTagName(cleanTag);
                    catId = reloaded != null ? reloaded.categoryId : -1;
                } else {
                    catId = (int) insertedId;
                }
            } else {
                catId = existing.categoryId;
            }
            if (catId > 0) {
                linksToInsert.add(new ProductCategoryLink(productId, catId));
            }
        }
        if (!linksToInsert.isEmpty()) {
            db.productCategoryLinkDao().insertAll(linksToInsert);
        }
    }

    @Override
    public void runInTransaction(Runnable action) {
        db.runInTransaction(action);
    }

    @Override
    public String getPantryName(int dispensaId) {
        try {
            Dispensa disp = db.dispensaDao().getDispensaByIdSync(dispensaId);
            if (disp != null && disp.getName() != null && !disp.getName().trim().isEmpty()) {
                return disp.getName();
            }
        } catch (Exception ignored) {}
        return "Dispensa";
    }

    @Override
    public boolean isPantryOwner(int dispensaId, String currentDeviceId) {
        try {
            Dispensa disp = db.dispensaDao().getDispensaByIdSync(dispensaId);
            if (disp != null) {
                if (disp.deviceOwnerId == null || disp.deviceOwnerId.trim().isEmpty()) {
                    JoinedPantryConfig config = db.joinedPantryConfigDao().getConfigByDispensaId(dispensaId);
                    if (config != null) {
                        return false;
                    }
                    return true;
                }
                return disp.deviceOwnerId.equals(currentDeviceId);
            }
        } catch (Exception ignored) {}
        return false;
    }
}
