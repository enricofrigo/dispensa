package eu.frigo.dispensa.ui;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import eu.frigo.dispensa.data.product.Product;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ConsumeLotSelectorTest {

    private Product createProduct(int id, int dispensaId, Long expiryDate, int quantity, int remainingPercentage, long openedDate) {
        Product p = new Product("8001234567890", quantity, expiryDate, "Latte", null, "fridge", openedDate, -1);
        p.setId(id);
        p.dispensaId = dispensaId;
        p.setRemainingPercentage(remainingPercentage);
        return p;
    }

    @Test
    public void testEmptyAndNullInput() {
        assertTrue(ConsumeLotSelector.sortAndPrepareCandidates(null, null, 1, null).isEmpty());
        assertTrue(ConsumeLotSelector.sortAndPrepareCandidates(Collections.emptyList(), null, 1, null).isEmpty());
    }

    @Test
    public void testPriorityOrder_ocrMatch_currentDispensa_opened_earliestExpiry() {
        Map<Integer, String> dispense = new HashMap<>();
        dispense.put(1, "Casa");
        dispense.put(2, "Ufficio");

        Product otherDispensaSealed = createProduct(1, 2, 1000L, 1, 100, 0L);
        Product currentDispensaSealedLate = createProduct(2, 1, 3000L, 2, 100, 0L);
        Product currentDispensaOpened50 = createProduct(3, 1, 4000L, 1, 50, 100L);
        Product currentDispensaOpened25 = createProduct(4, 1, 5000L, 1, 25, 200L);
        Product otherDispensaOcrMatch = createProduct(5, 2, 9999L, 1, 100, 0L);

        List<ConsumeLotCandidate> result = ConsumeLotSelector.sortAndPrepareCandidates(
                Arrays.asList(
                        otherDispensaSealed,
                        currentDispensaSealedLate,
                        currentDispensaOpened50,
                        currentDispensaOpened25,
                        otherDispensaOcrMatch
                ),
                dispense,
                1,
                9999L
        );

        assertEquals(5, result.size());
        // 1. OCR date match wins first
        assertEquals(5, result.get(0).product.getId());
        assertTrue(result.get(0).matchesScannedDate);
        assertEquals("Ufficio", result.get(0).dispensaName);
        assertFalse(result.get(0).isCurrentDispensa);

        // 2. Current dispensa, opened with lowest percentage (25%)
        assertEquals(4, result.get(1).product.getId());
        assertTrue(result.get(1).isCurrentDispensa);
        assertTrue(result.get(1).isOpened());
        assertEquals("Casa", result.get(1).dispensaName);

        // 3. Current dispensa, opened with 50%
        assertEquals(3, result.get(2).product.getId());

        // 4. Current dispensa, sealed
        assertEquals(2, result.get(3).product.getId());
        assertFalse(result.get(3).isOpened());

        // 5. Other dispensa, sealed
        assertEquals(1, result.get(4).product.getId());
    }

    @Test
    public void testNullExpiryDatesPlacedLast() {
        Product nullExpiry = createProduct(1, 1, null, 1, 100, 0L);
        Product earlyExpiry = createProduct(2, 1, 1000L, 1, 100, 0L);
        Product lateExpiry = createProduct(3, 1, 2000L, 1, 100, 0L);

        List<ConsumeLotCandidate> result = ConsumeLotSelector.sortAndPrepareCandidates(
                Arrays.asList(nullExpiry, lateExpiry, earlyExpiry),
                Collections.singletonMap(1, "Casa"),
                1,
                null
        );

        assertEquals(2, result.get(0).product.getId());
        assertEquals(3, result.get(1).product.getId());
        assertEquals(1, result.get(2).product.getId());
    }
}
