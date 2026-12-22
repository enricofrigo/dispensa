package eu.frigo.dispensa.data.backup;

import java.util.List;

import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.category.ProductCategoryLink;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItem;
import eu.frigo.dispensa.data.stocktarget.ProductStockTarget;
import eu.frigo.dispensa.data.storage.StorageLocation;

public class BackupData {
    public int dbVersion;
    public int appVersion;
    public Dispensa dispensa; // La dispensa esportata
    public List<Product> products;
    public List<StorageLocation> locations;
    public List<CategoryDefinition> categories;
    public List<ProductCategoryLink> categoryLinks;
    public List<ShoppingItem> shoppingItems;
    public List<ProductStockTarget> stockTargets;

    public BackupData() {
    }

    public BackupData(int dbVersion, int appVersion, Dispensa dispensa, List<Product> products, List<StorageLocation> locations,
                      List<CategoryDefinition> categories, List<ProductCategoryLink> categoryLinks,
                      List<ShoppingItem> shoppingItems) {
        this(dbVersion, appVersion, dispensa, products, locations, categories, categoryLinks, shoppingItems, null);
    }

    public BackupData(int dbVersion, int appVersion, Dispensa dispensa, List<Product> products, List<StorageLocation> locations,
                      List<CategoryDefinition> categories, List<ProductCategoryLink> categoryLinks,
                      List<ShoppingItem> shoppingItems, List<ProductStockTarget> stockTargets) {
        this.dbVersion = dbVersion;
        this.appVersion = appVersion;
        this.dispensa = dispensa;
        this.products = products;
        this.locations = locations;
        this.categories = categories;
        this.categoryLinks = categoryLinks;
        this.shoppingItems = shoppingItems;
        this.stockTargets = stockTargets;
    }
}
