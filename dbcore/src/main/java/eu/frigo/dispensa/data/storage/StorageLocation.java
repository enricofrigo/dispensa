package eu.frigo.dispensa.data.storage;

import com.google.gson.annotations.SerializedName;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "storage_locations", indices = { @Index(value = { "internal_key", "dispensa_id" }, unique = true),
        @Index(value = { "order_index" }),
        @Index(value = { "dispensa_id" }) })
public class StorageLocation {

    @SerializedName("id")
    @PrimaryKey(autoGenerate = true)
    public int id;

    @SerializedName("dispensa_id")
    @ColumnInfo(name = "dispensa_id", defaultValue = "1")
    public int dispensaId;

    @SerializedName("name")
    @ColumnInfo(name = "name")
    public String name; // Nome visualizzato dall'utente (es. "Frigo", "Dispensa", "Cantina")

    @SerializedName("internal_key")
    @ColumnInfo(name = "internal_key")
    public String internalKey; // Chiave univoca interna (es. "FRIDGE", "PANTRY", "CUSTOM_CELLAR_01")

    @SerializedName("order_index")
    @ColumnInfo(name = "order_index")
    public int orderIndex; // Per l'ordinamento dei tab

    @SerializedName("is_default")
    @ColumnInfo(name = "is_default", defaultValue = "0") // Default a false (0 per SQLite boolean)
    public boolean isDefault;

    @SerializedName("is_predefined")
    @ColumnInfo(name = "is_predefined", defaultValue = "0") // Per marcare le location predefinite
    public boolean isPredefined; // es. FRIDGE, FREEZER, PANTRY iniziali

    public static final String TYPE_FREEZER = "FREEZER";
    public static final String TYPE_FRIDGE = "FRIDGE";
    public static final String TYPE_PANTRY = "PANTRY";

    @SerializedName("last_modified")
    @ColumnInfo(name = "last_modified", defaultValue = "0")
    public long lastModified = 0L;

    @SerializedName("storage_type")
    @ColumnInfo(name = "storage_type")
    public String storageType; // Opzionale: "FREEZER", "FRIDGE", "PANTRY"

    @SerializedName("icon_key")
    @ColumnInfo(name = "icon_key")
    public String iconKey; // Opzionale: chiave icona personalizzata (es. "pharmacy", "car", "tools")

    @Ignore
    public StorageLocation() {
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }


    public void setName(String name) {
        this.name = name;
    }

    public String getInternalKey() {
        return internalKey;
    }

    public void setInternalKey(String internalKey) {
        this.internalKey = internalKey;
    }

    public int getOrderIndex() {
        return orderIndex;
    }

    public void setOrderIndex(int orderIndex) {
        this.orderIndex = orderIndex;
    }

    public boolean isDefault() {
        return isDefault;
    }

    public void setDefault(boolean aDefault) {
        isDefault = aDefault;
    }

    public boolean isPredefined() {
        return isPredefined;
    }

    public void setPredefined(boolean predefined) {
        isPredefined = predefined;
    }

    public String getStorageType() {
        return storageType;
    }

    public void setStorageType(String storageType) {
        this.storageType = storageType;
    }

    public String getIconKey() {
        return iconKey;
    }

    public void setIconKey(String iconKey) {
        this.iconKey = iconKey;
    }

    public StorageLocation(String name, String internalKey, int orderIndex, boolean isDefault, boolean isPredefined) {
        this.name = name;
        this.internalKey = internalKey;
        this.orderIndex = orderIndex;
        this.isDefault = isDefault;
        this.isPredefined = isPredefined;
    }


    @NonNull
    @Override
    public String toString() {
        return "StorageLocation{" +
                "id=" + id +
                ", name='" + name + '\'' +
                ", internalKey='" + internalKey + '\'' +
                ", orderIndex=" + orderIndex +
                ", isDefault=" + isDefault +
                ", isPredefined=" + isPredefined +
                '}';
    }
}
