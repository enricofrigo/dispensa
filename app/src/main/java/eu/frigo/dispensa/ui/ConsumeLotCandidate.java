package eu.frigo.dispensa.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import eu.frigo.dispensa.data.product.Product;

/**
 * Immutable presentation model for a single product lot shown in the consume BottomSheet.
 */
public class ConsumeLotCandidate {

    @NonNull
    public final Product product;
    @Nullable
    public final String dispensaName;
    @Nullable
    public final String locationDisplayName;
    public final boolean isCurrentDispensa;
    public final boolean matchesScannedDate;

    public ConsumeLotCandidate(
            @NonNull Product product,
            @Nullable String dispensaName,
            boolean isCurrentDispensa,
            boolean matchesScannedDate) {
        this(product, dispensaName, null, isCurrentDispensa, matchesScannedDate);
    }

    public ConsumeLotCandidate(
            @NonNull Product product,
            @Nullable String dispensaName,
            @Nullable String locationDisplayName,
            boolean isCurrentDispensa,
            boolean matchesScannedDate) {
        this.product = product;
        this.dispensaName = dispensaName;
        this.locationDisplayName = locationDisplayName;
        this.isCurrentDispensa = isCurrentDispensa;
        this.matchesScannedDate = matchesScannedDate;
    }

    public boolean isOpened() {
        return product.getRemainingPercentage() < 100 || product.getOpenedDate() > 0L;
    }
}
