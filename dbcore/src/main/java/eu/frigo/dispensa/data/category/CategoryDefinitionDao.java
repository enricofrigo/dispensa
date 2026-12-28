package eu.frigo.dispensa.data.category;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface CategoryDefinitionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(CategoryDefinition categoryDefinition);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertIgnore(CategoryDefinition categoryDefinition);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<CategoryDefinition> categoryDefinition);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertAllIgnore(List<CategoryDefinition> categoryDefinitions);

    @Update
    void update(CategoryDefinition categoryDefinition);

    @Delete
    void delete(CategoryDefinition categoryDefinition);

    @Query("DELETE FROM categories_definitions")
    void deleteAllCategoryDefinitions();

    @Query("SELECT * FROM categories_definitions ORDER BY is_predefined DESC, tag_name ASC")
    LiveData<List<CategoryDefinition>> getAllCategoryDefinitions();

    @Query("SELECT * FROM categories_definitions WHERE category_id = :categoryDefinitionId")
    CategoryDefinition getCategoryDefinitionById(int categoryDefinitionId);

    @Query("SELECT * FROM categories_definitions WHERE tag_name = :apiTag")
    CategoryDefinition getCategoryByTagName(String apiTag);

    @Query("SELECT * FROM categories_definitions ORDER BY is_predefined DESC, tag_name ASC")
    List<CategoryDefinition> getAllCategoryDefinitionsSync();

    @Query("SELECT COUNT(*) FROM product_category_links WHERE category_id_fk = :categoryId")
    int countProductLinksForCategory(int categoryId);

    @Query("SELECT COUNT(*) FROM categories_definitions WHERE is_predefined = 1")
    int countPredefinedCategories();
}
