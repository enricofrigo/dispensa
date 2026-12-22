package eu.frigo.dispensa.data.stocktarget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.google.gson.annotations.SerializedName;

import java.util.UUID;

import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;

@Entity(tableName = "product_stock_targets", indices = {
        @Index(value = { "dispensa_id", "product_key" }, unique = true),
        @Index(value = { "dispensa_id", "sync_uuid" })
})
public class ProductStockTarget {

    @SerializedName("id")
    @PrimaryKey(autoGenerate = true)
    public int id;

    @SerializedName("sync_uuid")
    @ColumnInfo(name = "sync_uuid")
    public String syncUuid;

    @SerializedName("dispensa_id")
    @ColumnInfo(name = "dispensa_id", defaultValue = "1")
    public int dispensaId;

    @SerializedName("product_key")
    @ColumnInfo(name = "product_key")
    @NonNull
    public String productKey;

    @SerializedName("barcode")
    @ColumnInfo(name = "barcode")
    @Nullable
    public String barcode;

    @SerializedName("display_name")
    @ColumnInfo(name = "display_name")
    @NonNull
    public String displayName;

    @SerializedName("target_quantity")
    @ColumnInfo(name = "target_quantity")
    public int targetQuantity;

    @SerializedName("last_modified")
    @ColumnInfo(name = "last_modified", defaultValue = "0")
    public long lastModified = 0L;

    public ProductStockTarget() {
        this.syncUuid = UUID.randomUUID().toString();
        this.productKey = "";
        this.displayName = "";
    }

    @Ignore
    public ProductStockTarget(int dispensaId, @NonNull String productKey, @Nullable String barcode,
                              @NonNull String displayName, int targetQuantity) {
        this.syncUuid = UUID.randomUUID().toString();
        this.dispensaId = dispensaId;
        this.productKey = productKey;
        this.barcode = barcode;
        this.displayName = displayName;
        this.targetQuantity = targetQuantity;
        this.lastModified = System.currentTimeMillis();
    }

    /**
     * Resolves the canonical cross-device key for a product:
     * - trimmed barcode if non-blank (covers both real EAN/UPC and {@code LOCAL_<12_HEX>} synthetic barcodes)
     * - deterministic synthetic barcode generated from normalized {@code productName} otherwise.
     */
    @Nullable
    public static String resolveProductKey(@Nullable String barcode, @Nullable String productName) {
        if (barcode != null && !barcode.trim().isEmpty()) {
            return barcode.trim();
        }
        String normalized = SyntheticBarcodeGenerator.normalizeName(productName);
        if (!normalized.isEmpty()) {
            return SyntheticBarcodeGenerator.generate(productName);
        }
        return null;
    }

    @Nullable
    public static String resolveProductKey(@Nullable Product product) {
        if (product == null) {
            return null;
        }
        return resolveProductKey(product.getBarcode(), product.getProductName());
    }

    public static String resolveDisplayName(@Nullable Product product) {
        if (product == null) {
            return "";
        }
        if (product.getProductName() != null && !product.getProductName().trim().isEmpty()) {
            return product.getProductName().trim();
        }
        if (product.getBarcode() != null && !product.getBarcode().trim().isEmpty()) {
            return product.getBarcode().trim();
        }
        return "";
    }
}
