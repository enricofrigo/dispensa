package eu.frigo.dispensa.data.product;

import android.app.Application;
import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;

import java.util.List;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.dispensa.Dispensa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

@RunWith(AndroidJUnit4.class)
@Config(application = Application.class, sdk = 34)
public class NoExpiryProductTest {

    private AppDatabase db;
    private ProductDao productDao;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        Dispensa dispensa = new Dispensa();
        dispensa.id = 1;
        dispensa.name = "Casa";
        db.dispensaDao().insert(dispensa);
        productDao = db.productDao();
    }

    @After
    public void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    @Test
    public void getAllProductsListStatic_sortsNullAndZeroExpiryLast() {
        long now = System.currentTimeMillis();
        long expired = now - 5L * 24 * 60 * 60 * 1000L;
        long future = now + 10L * 24 * 60 * 60 * 1000L;

        Product noExpiryNull = new Product("9100000112688", 1, null, "Carta igienica", null, "pantry", 0L, -1);
        noExpiryNull.dispensaId = 1;
        Product noExpiryZero = new Product("LOCAL_SCOTTEX", 2, 0L, "Scottex", null, "pantry", 0L, -1);
        noExpiryZero.dispensaId = 1;
        Product futureProduct = new Product("8001505005707", 1, future, "Nocciolata", null, "pantry", 0L, -1);
        futureProduct.dispensaId = 1;
        Product expiredProduct = new Product("1234567890123", 1, expired, "Latte scaduto", null, "fridge", 0L, -1);
        expiredProduct.dispensaId = 1;

        productDao.insert(noExpiryNull);
        productDao.insert(noExpiryZero);
        productDao.insert(futureProduct);
        productDao.insert(expiredProduct);

        List<Product> sorted = productDao.getAllProductsListStatic(1);
        assertEquals(4, sorted.size());
        assertEquals("Latte scaduto", sorted.get(0).getProductName());
        assertEquals("Nocciolata", sorted.get(1).getProductName());

        // Last two entries must be the two items without expiry date
        assertNull(sorted.get(2).getExpiryDate());
        assertEquals(Long.valueOf(0L), sorted.get(3).getExpiryDate());
    }

    @Test
    public void getProductByLotKeySync_matchesNullExpiryDate() {
        Product p = new Product("9100000112688", 3, null, "Carta igienica", null, "pantry", 0L, -1);
        p.dispensaId = 1;
        productDao.insert(p);

        Product loaded = productDao.getProductByLotKeySync("9100000112688", null, "pantry", 1);
        assertEquals("Carta igienica", loaded.getProductName());
        assertNull(loaded.getExpiryDate());
        assertEquals(Long.valueOf(0L), loaded.getActualExpiryTimestamp());
    }
}
