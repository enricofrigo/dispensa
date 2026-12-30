package eu.frigo.dispensa.data.storage;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import androidx.room.Transaction;

import java.util.List;

@Dao
public interface StorageLocationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(StorageLocation location);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertAll(List<StorageLocation> locations);

    @Update
    void update(StorageLocation location);

    @Delete
    void delete(StorageLocation location);

    @Query("DELETE FROM storage_locations WHERE internal_key = :internalKey AND is_predefined = 0 AND dispensa_id = :dispensaId") // Non permette di cancellare quelle predefinite tramite questo metodo
    int deleteByInternalKeyIfNotPredefined(String internalKey, int dispensaId);

    @Query("SELECT * FROM storage_locations WHERE id = :id")
    LiveData<StorageLocation> getLocationById(int id);

    @Query("SELECT * FROM storage_locations WHERE internal_key = :internalKey AND dispensa_id = :dispensaId")
    LiveData<StorageLocation> getLocationByInternalKey(String internalKey, int dispensaId);

    @Query("SELECT * FROM storage_locations WHERE internal_key = :internalKey AND dispensa_id = :dispensaId")
    StorageLocation getLocationByInternalKeySync(String internalKey, int dispensaId); // Versione sincrona

    @Query("SELECT * FROM storage_locations WHERE dispensa_id = :dispensaId ORDER BY order_index ASC")
    LiveData<List<StorageLocation>> getAllLocationsSorted(int dispensaId);

    @Query("SELECT * FROM storage_locations WHERE dispensa_id = :dispensaId ORDER BY order_index ASC")
    List<StorageLocation> getAllLocationsSortedSync(int dispensaId); // Versione sincrona

    @Query("SELECT * FROM storage_locations WHERE parent_key = :parentKey AND dispensa_id = :dispensaId ORDER BY order_index ASC")
    List<StorageLocation> getChildLocationsSync(String parentKey, int dispensaId);

    @Query("UPDATE storage_locations SET parent_key = NULL, last_modified = :lastModified WHERE parent_key = :parentKey AND dispensa_id = :dispensaId")
    void clearParentKey(String parentKey, int dispensaId, long lastModified);

    @Query("SELECT * FROM storage_locations WHERE is_default = 1 AND dispensa_id = :dispensaId LIMIT 1")
    LiveData<StorageLocation> getDefaultLocation(int dispensaId);

    @Query("SELECT * FROM storage_locations WHERE is_default = 1 AND dispensa_id = :dispensaId LIMIT 1")
    StorageLocation getDefaultLocationSync(int dispensaId); // Versione sincrona

    @Query("UPDATE storage_locations SET is_default = 0 WHERE internal_key != :newDefaultInternalKey AND dispensa_id = :dispensaId")
    void clearOtherDefaults(String newDefaultInternalKey, int dispensaId);

    @Transaction // Esegui queste due operazioni come una singola transazione
    default void setAsDefault(String internalKey, int dispensaId) {
        clearOtherDefaults(internalKey, dispensaId);
        StorageLocation loc = getLocationByInternalKeySync(internalKey, dispensaId);
        if (loc != null) {
            loc.isDefault = true;
            update(loc);
        }
    }

    @Query("SELECT COUNT(*) FROM storage_locations WHERE dispensa_id = :dispensaId")
    int countLocations(int dispensaId);

    @Query("SELECT COUNT(*) FROM storage_locations")
    int countAllLocations();

    @Query("DELETE FROM storage_locations WHERE dispensa_id = :dispensaId")
    void deleteAllLocations(int dispensaId);

    @Query("DELETE FROM storage_locations WHERE dispensa_id NOT IN (SELECT id FROM dispense)")
    void deleteOrphans();

    @Query("SELECT MAX(order_index) FROM storage_locations WHERE dispensa_id = :dispensaId")
    Integer getMaxOrderIndex(int dispensaId);
}
