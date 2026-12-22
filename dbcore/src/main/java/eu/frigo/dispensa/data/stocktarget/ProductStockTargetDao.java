package eu.frigo.dispensa.data.stocktarget;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface ProductStockTargetDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(ProductStockTarget target);

    @Update
    void update(ProductStockTarget target);

    @Delete
    void delete(ProductStockTarget target);

    @Query("DELETE FROM product_stock_targets WHERE dispensa_id = :dispensaId")
    void deleteAllByDispensaId(int dispensaId);

    @Query("DELETE FROM product_stock_targets WHERE dispensa_id NOT IN (SELECT id FROM dispense)")
    void deleteOrphans();

    @Query("SELECT * FROM product_stock_targets WHERE dispensa_id = :dispensaId ORDER BY display_name ASC")
    LiveData<List<ProductStockTarget>> getAllByDispensa(int dispensaId);

    @Query("SELECT * FROM product_stock_targets WHERE dispensa_id = :dispensaId ORDER BY display_name ASC")
    List<ProductStockTarget> getAllByDispensaSync(int dispensaId);

    @Query("SELECT * FROM product_stock_targets WHERE dispensa_id = :dispensaId AND product_key = :productKey LIMIT 1")
    ProductStockTarget getByProductKeySync(int dispensaId, String productKey);

    @Query("SELECT * FROM product_stock_targets WHERE dispensa_id = :dispensaId AND sync_uuid = :syncUuid LIMIT 1")
    ProductStockTarget getBySyncUuidSync(int dispensaId, String syncUuid);
}
