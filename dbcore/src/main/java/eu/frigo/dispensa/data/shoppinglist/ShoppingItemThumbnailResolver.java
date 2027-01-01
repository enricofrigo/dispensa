package eu.frigo.dispensa.data.shoppinglist;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheEntity;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;
import eu.frigo.dispensa.data.stocktarget.ProductStockTarget;

/**
 * Resolves thumbnail image URLs/paths for {@link ShoppingItem} rows dynamically from
 * the current pantry's {@link Product} rows and the local {@link OpenFoodFactCacheEntity} table,
 * avoiding any schema migration or image URL duplication.
 * <p>
 * Priority order for each shopping item:
 * <ol>
 *   <li>Exact {@code product_key} match in pantry products</li>
 *   <li>Exact {@code product_key} (barcode) match in OpenFoodFacts cache</li>
 *   <li>Normalized product name match in pantry products</li>
 *   <li>Normalized product name match in OpenFoodFacts cache</li>
 * </ol>
 */
public final class ShoppingItemThumbnailResolver {

    private ShoppingItemThumbnailResolver() {
    }

    @NonNull
    public static String itemKey(@NonNull ShoppingItem item) {
        if (item.syncUuid != null && !item.syncUuid.trim().isEmpty()) {
            return item.syncUuid.trim();
        }
        return "id:" + item.getId();
    }

    @NonNull
    public static Map<String, String> resolveThumbnails(
            @Nullable List<ShoppingItem> items,
            @Nullable List<Product> products,
            @Nullable List<OpenFoodFactCacheEntity> cacheEntries) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<String, String> productImageByKey = new HashMap<>();
        Map<String, String> productImageByName = new HashMap<>();
        if (products != null) {
            for (Product product : products) {
                if (product == null) {
                    continue;
                }
                String imageUrl = trimToNull(product.getImageUrl());
                if (imageUrl == null) {
                    continue;
                }
                String key = trimToNull(ProductStockTarget.resolveProductKey(product));
                if (key != null) {
                    productImageByKey.putIfAbsent(key, imageUrl);
                }
                String normalizedName = SyntheticBarcodeGenerator.normalizeName(product.getProductName());
                if (!normalizedName.isEmpty()) {
                    productImageByName.putIfAbsent(normalizedName, imageUrl);
                }
            }
        }

        Map<String, String> cacheImageByBarcode = new HashMap<>();
        Map<String, String> cacheImageByName = new HashMap<>();
        if (cacheEntries != null) {
            for (OpenFoodFactCacheEntity entry : cacheEntries) {
                if (entry == null) {
                    continue;
                }
                String imagePath = trimToNull(entry.imageLocalPath);
                if (imagePath == null) {
                    continue;
                }
                String barcode = trimToNull(entry.barcode);
                if (barcode != null) {
                    cacheImageByBarcode.putIfAbsent(barcode, imagePath);
                }
                String normalizedName = SyntheticBarcodeGenerator.normalizeName(entry.productName);
                if (!normalizedName.isEmpty()) {
                    cacheImageByName.putIfAbsent(normalizedName, imagePath);
                }
            }
        }

        Map<String, String> resolved = new HashMap<>();
        for (ShoppingItem item : items) {
            if (item == null) {
                continue;
            }
            String image = resolveSingle(item, productImageByKey, cacheImageByBarcode, productImageByName, cacheImageByName);
            if (image != null) {
                resolved.put(itemKey(item), image);
            }
        }
        return resolved;
    }

    @Nullable
    private static String resolveSingle(
            @NonNull ShoppingItem item,
            @NonNull Map<String, String> productImageByKey,
            @NonNull Map<String, String> cacheImageByBarcode,
            @NonNull Map<String, String> productImageByName,
            @NonNull Map<String, String> cacheImageByName) {
        String productKey = trimToNull(item.productKey);
        if (productKey != null) {
            String fromProduct = productImageByKey.get(productKey);
            if (fromProduct != null) {
                return fromProduct;
            }
            String fromCache = cacheImageByBarcode.get(productKey);
            if (fromCache != null) {
                return fromCache;
            }
        }

        String normalizedName = SyntheticBarcodeGenerator.normalizeName(item.getName());
        if (!normalizedName.isEmpty()) {
            String fromProduct = productImageByName.get(normalizedName);
            if (fromProduct != null) {
                return fromProduct;
            }
            return cacheImageByName.get(normalizedName);
        }

        return null;
    }

    @Nullable
    private static String trimToNull(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
