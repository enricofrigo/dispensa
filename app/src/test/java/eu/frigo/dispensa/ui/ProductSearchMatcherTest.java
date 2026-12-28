package eu.frigo.dispensa.ui;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.data.product.Product;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ProductSearchMatcherTest {

    private ProductWithCategoryDefinitions buildItem(
            String name,
            String barcode,
            CategoryDefinition... categories) {
        Product product = new Product();
        product.setProductName(name);
        product.setBarcode(barcode);
        ProductWithCategoryDefinitions item = new ProductWithCategoryDefinitions();
        item.product = product;
        item.categoryDefinitions = categories == null ? null : Arrays.asList(categories);
        return item;
    }

    private CategoryDefinition tag(String tagName, String displayNameIt) {
        CategoryDefinition def = new CategoryDefinition(tagName);
        def.setDisplayNameIt(displayNameIt);
        return def;
    }

    @Test
    public void emptyOrBlankQueryMatchesEverything() {
        ProductWithCategoryDefinitions item = buildItem("Milk", "123456");
        assertTrue(ProductSearchMatcher.matches(item, "", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, "   ", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, null, Locale.ENGLISH));
    }

    @Test
    public void matchesByNameAndBarcodeCaseInsensitive() {
        ProductWithCategoryDefinitions item = buildItem("Oat Milk", "8001234567890");
        assertTrue(ProductSearchMatcher.matches(item, "milk", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, "  OAT  ", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, "12345", Locale.ENGLISH));
        assertFalse(ProductSearchMatcher.matches(item, "cheese", Locale.ENGLISH));
    }

    @Test
    public void matchesByTagNameWithAndWithoutLanguagePrefix() {
        ProductWithCategoryDefinitions item = buildItem(
                "Mozzarella",
                "800999",
                tag("en:dairy", null),
                tag("ca:pizza", null)
        );
        assertTrue(ProductSearchMatcher.matches(item, "dairy", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, "DAIRY", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, "en:dairy", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, "en:", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, "pizza", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, "ca:pizza", Locale.ENGLISH));
        assertFalse(ProductSearchMatcher.matches(item, "gluten", Locale.ENGLISH));
    }

    @Test
    public void doesNotMatchLanguagePrefixAloneWithoutColon() {
        ProductWithCategoryDefinitions item = buildItem(
                "Pasta",
                "111",
                tag("it:primi", null),
                tag("en:dry", null)
        );
        assertFalse(ProductSearchMatcher.matches(item, "it", Locale.ENGLISH));
        assertFalse(ProductSearchMatcher.matches(item, "en", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, "it:", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(item, "en:", Locale.ENGLISH));
    }

    @Test
    public void matchesByDisplayNameIt() {
        ProductWithCategoryDefinitions item = buildItem(
                "Yogurt",
                "222",
                tag("en:dairy", "Latticini")
        );
        assertTrue(ProductSearchMatcher.matches(item, "latticini", Locale.ITALIAN));
        assertTrue(ProductSearchMatcher.matches(item, "LATT", Locale.ITALIAN));
    }

    @Test
    public void handlesNullItemProductAndEmptyCategoriesSafely() {
        assertFalse(ProductSearchMatcher.matches(null, "milk", Locale.ENGLISH));
        ProductWithCategoryDefinitions empty = new ProductWithCategoryDefinitions();
        assertFalse(ProductSearchMatcher.matches(empty, "milk", Locale.ENGLISH));

        ProductWithCategoryDefinitions noCats = buildItem("Rice", "333");
        noCats.categoryDefinitions = Collections.emptyList();
        assertFalse(ProductSearchMatcher.matches(noCats, "grain", Locale.ENGLISH));
        assertTrue(ProductSearchMatcher.matches(noCats, "rice", Locale.ENGLISH));
    }
}
