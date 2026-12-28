package eu.frigo.dispensa.data.category;

import com.google.gson.annotations.SerializedName;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "categories_definitions", indices = { @Index(value = "tag_name", unique = true) })
public class CategoryDefinition {
    @SerializedName("category_id")
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "category_id")
    public int categoryId;

    @SerializedName("tag_name")
    @ColumnInfo(name = "tag_name") // es. "en:dairy"
    public String tagName;

    @SerializedName("display_name_it")
    @ColumnInfo(name = "display_name_it")
    public String displayNameIt; // Opzionale, per UI

    @SerializedName("language_code")
    @ColumnInfo(name = "language_code")
    public String languageCode; // Opzionale

    @SerializedName("color_hex")
    @ColumnInfo(name = "color_hex")
    public String colorHex; // Opzionale

    @SerializedName("freezer_shelf_life_days")
    @ColumnInfo(name = "freezer_shelf_life_days")
    public Integer freezerShelfLifeDays; // Opzionale

    @SerializedName("fridge_shelf_life_days")
    @ColumnInfo(name = "fridge_shelf_life_days")
    public Integer fridgeShelfLifeDays; // Opzionale

    @SerializedName("pantry_shelf_life_days")
    @ColumnInfo(name = "pantry_shelf_life_days")
    public Integer pantryShelfLifeDays; // Opzionale

    @SerializedName("is_predefined")
    @ColumnInfo(name = "is_predefined", defaultValue = "0")
    public boolean isPredefined;

    public CategoryDefinition(String tagName) {
        this.tagName = tagName;
    }

    public int getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(int categoryId) {
        this.categoryId = categoryId;
    }

    public String getTagName() {
        return tagName;
    }

    public void setTagName(String tagName) {
        this.tagName = tagName;
    }

    public String getDisplayNameIt() {
        return displayNameIt;
    }

    public void setDisplayNameIt(String displayNameIt) {
        this.displayNameIt = displayNameIt;
    }

    public String getLanguageCode() {
        return languageCode;
    }

    public void setLanguageCode(String languageCode) {
        this.languageCode = languageCode;
    }

    public String getColorHex() {
        return colorHex;
    }

    public void setColorHex(String colorHex) {
        this.colorHex = colorHex;
    }

    public Integer getFreezerShelfLifeDays() {
        return freezerShelfLifeDays;
    }

    public void setFreezerShelfLifeDays(Integer freezerShelfLifeDays) {
        this.freezerShelfLifeDays = freezerShelfLifeDays;
    }

    public Integer getFridgeShelfLifeDays() {
        return fridgeShelfLifeDays;
    }

    public void setFridgeShelfLifeDays(Integer fridgeShelfLifeDays) {
        this.fridgeShelfLifeDays = fridgeShelfLifeDays;
    }

    public Integer getPantryShelfLifeDays() {
        return pantryShelfLifeDays;
    }

    public void setPantryShelfLifeDays(Integer pantryShelfLifeDays) {
        this.pantryShelfLifeDays = pantryShelfLifeDays;
    }

    public boolean isPredefined() {
        return isPredefined;
    }

    public void setPredefined(boolean predefined) {
        isPredefined = predefined;
    }

    public Integer getShelfLifeDaysForStorageType(String storageType) {
        if (storageType == null) {
            return null;
        }
        switch (storageType) {
            case "FREEZER":
                return freezerShelfLifeDays;
            case "FRIDGE":
                return fridgeShelfLifeDays;
            case "PANTRY":
                return pantryShelfLifeDays;
            default:
                return null;
        }
    }

    @Override
    public String toString() {
        return "CategoryDefinition{" +
                "categoryId=" + categoryId +
                ", tagName='" + tagName + '\'' +
                ", displayNameIt='" + displayNameIt + '\'' +
                ", languageCode='" + languageCode + '\'' +
                ", colorHex='" + colorHex + '\'' +
                ", freezerShelfLifeDays=" + freezerShelfLifeDays +
                ", fridgeShelfLifeDays=" + fridgeShelfLifeDays +
                ", pantryShelfLifeDays=" + pantryShelfLifeDays +
                ", isPredefined=" + isPredefined +
                '}';
    }
}
