package eu.frigo.dispensa.deeplink;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Immutable parsed representation of a {@code dispensa://} deep link action.
 */
public abstract class DeepLinkAction {

    private DeepLinkAction() {
    }

    public enum ScanMode {
        IN,
        OUT
    }

    /** {@code dispensa://shopping/add?item={nome}&qty={n}} (or open shopping list if item is omitted). */
    public static final class ShoppingAdd extends DeepLinkAction {
        @Nullable
        public final String itemName;
        public final int quantity;

        public ShoppingAdd(@Nullable String itemName, int quantity) {
            this.itemName = itemName;
            this.quantity = Math.max(1, quantity);
        }

        public boolean hasItem() {
            return itemName != null && !itemName.trim().isEmpty();
        }
    }

    /** {@code dispensa://pantry/scan?mode={in|out}} */
    public static final class PantryScan extends DeepLinkAction {
        @NonNull
        public final ScanMode mode;

        public PantryScan(@NonNull ScanMode mode) {
            this.mode = mode;
        }
    }

    /** {@code dispensa://pantry/consume?query={nome}} */
    public static final class PantryConsume extends DeepLinkAction {
        @NonNull
        public final String query;

        public PantryConsume(@NonNull String query) {
            this.query = query;
        }
    }

    /** {@code dispensa://pantry/add-manual?name={nome}&expiry={YYYY-MM-DD}&location={location}&qty={n}} */
    public static final class PantryVoiceAdd extends DeepLinkAction {
        public PantryVoiceAdd() {
        }
    }

    public static final class PantryAddManual extends DeepLinkAction {
        @NonNull
        public final String name;
        @Nullable
        public final Long expiryEpochMs;
        @Nullable
        public final String rawLocation;
        public final int quantity;
        public final boolean expiryInvalid;

        public PantryAddManual(
                @NonNull String name,
                @Nullable Long expiryEpochMs,
                @Nullable String rawLocation,
                int quantity,
                boolean expiryInvalid) {
            this.name = name;
            this.expiryEpochMs = expiryEpochMs;
            this.rawLocation = rawLocation;
            this.quantity = Math.max(1, quantity);
            this.expiryInvalid = expiryInvalid;
        }
    }
}
