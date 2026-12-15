package eu.frigo.dispensa.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import eu.frigo.dispensa.data.product.Product;

/**
 * Pure helper that builds and sorts consume lot candidates by relevance:
 * 1. Exact OCR scanned expiry date match
 * 2. Belongs to the currently active dispensa
 * 3. Already opened package (lowest remaining percentage first)
 * 4. Earliest expiry date (null dates last)
 * 5. Product ID ascending (deterministic tie-breaker)
 */
public final class ConsumeLotSelector {

    private ConsumeLotSelector() {
    }

    @NonNull
    public static String locationLookupKey(int dispensaId, @Nullable String internalKey) {
        return dispensaId + ":" + (internalKey != null ? internalKey : "");
    }

    @NonNull
    public static List<ConsumeLotCandidate> sortAndPrepareCandidates(
            @Nullable List<Product> products,
            @Nullable Map<Integer, String> dispensaNamesById,
            int currentDispensaId,
            @Nullable Long scannedDate) {
        return sortAndPrepareCandidates(products, dispensaNamesById, null, currentDispensaId, scannedDate);
    }

    @NonNull
    public static List<ConsumeLotCandidate> sortAndPrepareCandidates(
            @Nullable List<Product> products,
            @Nullable Map<Integer, String> dispensaNamesById,
            @Nullable Map<String, String> locationNamesByKey,
            int currentDispensaId,
            @Nullable Long scannedDate) {
        if (products == null || products.isEmpty()) {
            return Collections.emptyList();
        }

        List<ConsumeLotCandidate> candidates = new ArrayList<>(products.size());
        for (Product product : products) {
            if (product == null) {
                continue;
            }
            String dispensaName = dispensaNamesById != null ? dispensaNamesById.get(product.dispensaId) : null;
            String locationName = locationNamesByKey != null
                    ? locationNamesByKey.get(locationLookupKey(product.dispensaId, product.getStorageLocation()))
                    : null;
            boolean isCurrentDispensa = currentDispensaId > 0 && product.dispensaId == currentDispensaId;
            boolean matchesScannedDate = scannedDate != null
                    && product.getExpiryDate() != null
                    && product.getExpiryDate().equals(scannedDate);
            candidates.add(new ConsumeLotCandidate(
                    product, dispensaName, locationName, isCurrentDispensa, matchesScannedDate));
        }

        candidates.sort((a, b) -> {
            int cmp = Boolean.compare(b.matchesScannedDate, a.matchesScannedDate);
            if (cmp != 0) return cmp;

            cmp = Boolean.compare(b.isCurrentDispensa, a.isCurrentDispensa);
            if (cmp != 0) return cmp;

            boolean aOpened = a.isOpened();
            boolean bOpened = b.isOpened();
            cmp = Boolean.compare(bOpened, aOpened);
            if (cmp != 0) return cmp;

            if (aOpened) {
                cmp = Integer.compare(a.product.getRemainingPercentage(), b.product.getRemainingPercentage());
                if (cmp != 0) return cmp;
            }

            Long aExp = a.product.getExpiryDate();
            Long bExp = b.product.getExpiryDate();
            if (aExp != null && bExp != null) {
                cmp = Long.compare(aExp, bExp);
                if (cmp != 0) return cmp;
            } else if (aExp != null) {
                return -1;
            } else if (bExp != null) {
                return 1;
            }

            return Integer.compare(a.product.getId(), b.product.getId());
        });

        return candidates;
    }
}
