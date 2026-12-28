package eu.frigo.dispensa.ui;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.data.product.Product;

import static org.junit.Assert.assertEquals;

public class ProductSortOrderTest {

    private ProductWithCategoryDefinitions item(
            String name,
            Long expiryDate,
            Long openedDate,
            int shelfLifeAfterOpening,
            int remainingPct,
            int qty) {
        Product p = new Product();
        p.setProductName(name);
        p.setExpiryDate(expiryDate);
        if (openedDate != null) {
            p.setOpenedDate(openedDate);
        }
        p.setShelfLifeAfterOpeningDays(shelfLifeAfterOpening);
        p.setRemainingPercentage(remainingPct);
        p.setQuantity(qty);
        ProductWithCategoryDefinitions wrapper = new ProductWithCategoryDefinitions();
        wrapper.product = p;
        return wrapper;
    }

    private List<String> names(List<ProductWithCategoryDefinitions> list) {
        List<String> out = new ArrayList<>();
        for (ProductWithCategoryDefinitions w : list) {
            out.add(w.product.getProductName());
        }
        return out;
    }

    @Test
    public void parsesPrefValuesWithSafeDefault() {
        assertEquals(ProductSortOrder.EXPIRY_ASC, ProductSortOrder.fromPrefValue("expiry_asc"));
        assertEquals(ProductSortOrder.NAME_ASC, ProductSortOrder.fromPrefValue("name_asc"));
        assertEquals(ProductSortOrder.REMAINING_ASC, ProductSortOrder.fromPrefValue("remaining_asc"));
        assertEquals(ProductSortOrder.QUANTITY_ASC, ProductSortOrder.fromPrefValue("quantity_asc"));
        assertEquals(ProductSortOrder.EXPIRY_ASC, ProductSortOrder.fromPrefValue("unknown"));
        assertEquals(ProductSortOrder.EXPIRY_ASC, ProductSortOrder.fromPrefValue(null));
    }

    @Test
    public void sortsByActualExpiryWithMissingDatesLast() {
        long day = 86_400_000L;
        long base = 1_700_000_000_000L;

        // "Opened Milk" has a later printed expiry (base + 20d) but opened at base with 2d shelf life -> base + 2d
        ProductWithCategoryDefinitions openedMilk = item("Opened Milk", base + 20 * day, base, 2, 50, 1);
        ProductWithCategoryDefinitions yogurt = item("Yogurt", base + 5 * day, null, 0, 100, 2);
        ProductWithCategoryDefinitions apples = item("Apples", base + 5 * day, null, 0, 100, 3);
        ProductWithCategoryDefinitions salt = item("Salt", null, null, 0, 100, 1);

        List<ProductWithCategoryDefinitions> list = new ArrayList<>(Arrays.asList(salt, yogurt, apples, openedMilk));
        ProductSortOrder.EXPIRY_ASC.sort(list, Locale.ENGLISH);

        assertEquals(Arrays.asList("Opened Milk", "Apples", "Yogurt", "Salt"), names(list));
    }

    @Test
    public void sortsByNameAlphabeticallyCaseInsensitive() {
        long base = 1_700_000_000_000L;
        ProductWithCategoryDefinitions banana = item("banana", base + 100, null, 0, 100, 1);
        ProductWithCategoryDefinitions apple = item("Apple", base + 200, null, 0, 100, 1);
        ProductWithCategoryDefinitions unnamed = item("   ", base + 50, null, 0, 100, 1);
        ProductWithCategoryDefinitions cherry = item("Cherry", base + 50, null, 0, 100, 1);

        List<ProductWithCategoryDefinitions> list = new ArrayList<>(Arrays.asList(cherry, unnamed, banana, apple));
        ProductSortOrder.NAME_ASC.sort(list, Locale.ENGLISH);

        assertEquals(Arrays.asList("Apple", "banana", "Cherry", "   "), names(list));
    }

    @Test
    public void sortsByRemainingPercentageAscendingThenExpiry() {
        long base = 1_700_000_000_000L;
        ProductWithCategoryDefinitions full = item("Full", base + 100, null, 0, 100, 1);
        ProductWithCategoryDefinitions halfLate = item("Half Late", base + 500, null, 0, 50, 1);
        ProductWithCategoryDefinitions halfEarly = item("Half Early", base + 200, null, 0, 50, 1);
        ProductWithCategoryDefinitions low = item("Low", base + 900, null, 0, 15, 1);

        List<ProductWithCategoryDefinitions> list = new ArrayList<>(Arrays.asList(full, halfLate, low, halfEarly));
        ProductSortOrder.REMAINING_ASC.sort(list, Locale.ENGLISH);

        assertEquals(Arrays.asList("Low", "Half Early", "Half Late", "Full"), names(list));
    }

    @Test
    public void sortsByQuantityAscendingThenExpiryAndName() {
        long base = 1_700_000_000_000L;
        ProductWithCategoryDefinitions qty3 = item("Pasta", base + 100, null, 0, 100, 3);
        ProductWithCategoryDefinitions qty1B = item("Zucchini", base + 200, null, 0, 100, 1);
        ProductWithCategoryDefinitions qty1A = item("Apples", base + 200, null, 0, 100, 1);
        ProductWithCategoryDefinitions qty2 = item("Milk", base + 50, null, 0, 100, 2);

        List<ProductWithCategoryDefinitions> list = new ArrayList<>(Arrays.asList(qty3, qty1B, qty2, qty1A));
        ProductSortOrder.QUANTITY_ASC.sort(list, Locale.ENGLISH);

        assertEquals(Arrays.asList("Apples", "Zucchini", "Milk", "Pasta"), names(list));
    }
}
