package eu.frigo.dispensa.data.stocktarget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.UUID;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItem;

/**
 * Computes total stock across all lots of a logical product (by {@code product_key})
 * and idempotently reconciles the shopping list when stock drops below a configured target.
 * <p>
 * Rules:
 * - Opened packs count as 1 whole unit until consumed/deleted.
 * - Matches lots by canonical {@code product_key} (real barcode or deterministic {@code LOCAL_<12_HEX>}).
 * - Never duplicates an unchecked shopping item; updates its quantity to {@code target - currentStock}.
 * - Only invoked explicitly on consume actions, so manual shopping-list edits are preserved
 *   until the next consumption.
 */
public final class StockTargetReconciler {

    public interface ShoppingItemEventSink {
        void onUpsert(@NonNull ShoppingItem item);
    }

    private StockTargetReconciler() {
    }

    public static int calculateTotalStock(@Nullable List<Product> products, @NonNull String productKey) {
        if (products == null || products.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (Product p : products) {
            if (p == null || p.getQuantity() <= 0) {
                continue;
            }
            String key = ProductStockTarget.resolveProductKey(p);
            if (productKey.equals(key)) {
                total += p.getQuantity();
            }
        }
        return total;
    }

    /**
     * Reconciles the shopping list for the product identified by {@code productKey} in {@code dispensaId}.
     * Must be called inside a Room transaction on a background thread.
     *
     * @return the added/updated {@link ShoppingItem}, or {@code null} if no target exists or stock is sufficient.
     */
    @Nullable
    public static ShoppingItem reconcileOnConsume(
            @NonNull AppDatabase db,
            int dispensaId,
            @Nullable String productKey,
            long now,
            @Nullable ShoppingItemEventSink eventSink) {
        if (productKey == null || productKey.trim().isEmpty()) {
            return null;
        }
        String key = productKey.trim();
        ProductStockTarget target = db.productStockTargetDao().getByProductKeySync(dispensaId, key);
        if (target == null || target.targetQuantity <= 0) {
            return null;
        }

        List<Product> activeProducts = db.productDao().getActiveProductsByDispensaSync(dispensaId);
        int currentStock = calculateTotalStock(activeProducts, key);
        int missing = target.targetQuantity - currentStock;
        if (missing <= 0) {
            return null;
        }

        ShoppingItem existing = db.shoppingItemDao().getUncheckedItemByProductKeySync(key, dispensaId);
        if (existing == null) {
            // Fallback: link an existing unchecked manual item with the same normalized name
            String normalizedTargetName = SyntheticBarcodeGenerator.normalizeName(target.displayName);
            if (!normalizedTargetName.isEmpty()) {
                List<ShoppingItem> unchecked = db.shoppingItemDao().getUncheckedItemsSync(dispensaId);
                if (unchecked != null) {
                    for (ShoppingItem candidate : unchecked) {
                        if (candidate == null) continue;
                        if (candidate.productKey != null && !candidate.productKey.trim().isEmpty()) {
                            continue;
                        }
                        if (normalizedTargetName.equals(SyntheticBarcodeGenerator.normalizeName(candidate.getName()))) {
                            existing = candidate;
                            break;
                        }
                    }
                }
            }
        }

        if (existing != null) {
            if (existing.syncUuid == null || existing.syncUuid.trim().isEmpty()) {
                existing.syncUuid = UUID.randomUUID().toString();
            }
            existing.productKey = key;
            existing.setQuantity(missing);
            existing.lastModified = now;
            db.shoppingItemDao().update(existing);
            if (eventSink != null) {
                eventSink.onUpsert(existing);
            }
            return existing;
        } else {
            ShoppingItem created = new ShoppingItem(target.displayName, missing, false);
            created.dispensaId = dispensaId;
            created.productKey = key;
            created.lastModified = now;
            long id = db.shoppingItemDao().insert(created);
            created.setId((int) id);
            if (eventSink != null) {
                eventSink.onUpsert(created);
            }
            return created;
        }
    }
}
