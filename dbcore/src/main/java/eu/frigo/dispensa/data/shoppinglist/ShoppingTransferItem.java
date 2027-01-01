package eu.frigo.dispensa.data.shoppinglist;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

import eu.frigo.dispensa.data.storage.StorageLocation;

/**
 * Editable UI/transfer DTO representing a checked {@link ShoppingItem} being moved
 * into the pantry inventory (either immediately with no expiry date or via the
 * confirmation screen).
 */
public class ShoppingTransferItem {

    public int shoppingItemId;
    @Nullable
    public String shoppingItemSyncUuid;
    @NonNull
    public String name;
    @Nullable
    public String productKey;
    public int quantity;
    /**
     * Normalized expiry date timestamp in ms, or {@code 0L} / {@code null} for no expiry.
     */
    @Nullable
    public Long expiryDate;
    @Nullable
    public String storageLocationKey;
    @Nullable
    public String imageUrl;
    public boolean selected;

    public ShoppingTransferItem(
            int shoppingItemId,
            @Nullable String shoppingItemSyncUuid,
            @NonNull String name,
            @Nullable String productKey,
            int quantity,
            @Nullable Long expiryDate,
            @Nullable String storageLocationKey,
            @Nullable String imageUrl,
            boolean selected) {
        this.shoppingItemId = shoppingItemId;
        this.shoppingItemSyncUuid = shoppingItemSyncUuid;
        this.name = name;
        this.productKey = productKey;
        this.quantity = Math.max(1, quantity);
        this.expiryDate = expiryDate;
        this.storageLocationKey = storageLocationKey;
        this.imageUrl = imageUrl;
        this.selected = selected;
    }

    public static class LoadData {
        @NonNull
        public final List<ShoppingTransferItem> items;
        @NonNull
        public final List<StorageLocation> locations;
        @NonNull
        public final String defaultLocationKey;

        public LoadData(
                @NonNull List<ShoppingTransferItem> items,
                @NonNull List<StorageLocation> locations,
                @NonNull String defaultLocationKey) {
            this.items = items;
            this.locations = locations;
            this.defaultLocationKey = defaultLocationKey;
        }
    }
}
