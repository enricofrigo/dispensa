package eu.frigo.dispensa.data.shoppinglist;

import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheEntity;
import eu.frigo.dispensa.data.product.Product;

public class ShoppingItemThumbnailResolverTest {

    @Test
    public void prefersExactProductKeyMatchOverNameMatch() {
        ShoppingItem item = new ShoppingItem("Latte", 1, false);
        item.productKey = "800222";

        Product byName = makeProduct("800111", "Latte", "https://example.com/by-name.jpg");
        Product byKey = makeProduct("800222", "Latte Scremato", "https://example.com/by-key.jpg");

        Map<String, String> result = ShoppingItemThumbnailResolver.resolveThumbnails(
                Collections.singletonList(item),
                Arrays.asList(byName, byKey),
                Collections.emptyList());

        Assert.assertEquals(
                "https://example.com/by-key.jpg",
                result.get(ShoppingItemThumbnailResolver.itemKey(item)));
    }

    @Test
    public void fallsBackToOpenFoodFactsCacheByBarcodeWhenProductHasNoImage() {
        ShoppingItem item = new ShoppingItem("Yogurt", 2, false);
        item.productKey = "800333";

        Product productWithoutImage = makeProduct("800333", "Yogurt", "   ");
        OpenFoodFactCacheEntity cache = new OpenFoodFactCacheEntity(
                "800333", "Yogurt Bianco", "/data/cache/yogurt.jpg", "", 1000L);

        Map<String, String> result = ShoppingItemThumbnailResolver.resolveThumbnails(
                Collections.singletonList(item),
                Collections.singletonList(productWithoutImage),
                Collections.singletonList(cache));

        Assert.assertEquals(
                "/data/cache/yogurt.jpg",
                result.get(ShoppingItemThumbnailResolver.itemKey(item)));
    }

    @Test
    public void fallsBackToNormalizedNameInProductsThenCache() {
        ShoppingItem fromProduct = new ShoppingItem("  latte   intero  ", 1, false);
        ShoppingItem fromCache = new ShoppingItem("PASSATA DI POMODORO", 1, false);
        ShoppingItem missing = new ShoppingItem("Pane fresco", 1, false);

        Product product = makeProduct("800444", "Latte Intero", "https://example.com/milk.jpg");
        OpenFoodFactCacheEntity cache = new OpenFoodFactCacheEntity(
                "800555", "Passata di pomodoro", "/data/cache/passata.jpg", "", 1000L);

        Map<String, String> result = ShoppingItemThumbnailResolver.resolveThumbnails(
                Arrays.asList(fromProduct, fromCache, missing),
                Collections.singletonList(product),
                Collections.singletonList(cache));

        Assert.assertEquals(
                "https://example.com/milk.jpg",
                result.get(ShoppingItemThumbnailResolver.itemKey(fromProduct)));
        Assert.assertEquals(
                "/data/cache/passata.jpg",
                result.get(ShoppingItemThumbnailResolver.itemKey(fromCache)));
        Assert.assertNull(result.get(ShoppingItemThumbnailResolver.itemKey(missing)));
    }

    @Test
    public void returnsEmptyMapForNullOrEmptyItems() {
        Assert.assertTrue(ShoppingItemThumbnailResolver.resolveThumbnails(
                null, Collections.emptyList(), Collections.emptyList()).isEmpty());
        Assert.assertTrue(ShoppingItemThumbnailResolver.resolveThumbnails(
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList()).isEmpty());
    }

    private static Product makeProduct(String barcode, String name, String imageUrl) {
        Product p = new Product();
        p.setBarcode(barcode);
        p.setProductName(name);
        p.setImageUrl(imageUrl);
        return p;
    }
}
