package eu.frigo.dispensa.screenshots;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.PreferenceManager;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.activity.AddProductActivity;
import eu.frigo.dispensa.activity.MainActivity;
import eu.frigo.dispensa.activity.ManageDevicesActivity;
import eu.frigo.dispensa.activity.SettingsActivity;
import eu.frigo.dispensa.activity.SharedDispenseActivity;
import eu.frigo.dispensa.activity.ShoppingListActivity;
import eu.frigo.dispensa.activity.SyncOnboardingActivity;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.Repository;
import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.category.ProductCategoryLink;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItem;
import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.data.sync.JoinedPantryConfig;
import eu.frigo.dispensa.sync.QrCodeGenerator;
import eu.frigo.dispensa.sync.SyncFlavorInitializer;
import eu.frigo.dispensa.sync.core.engine.InstallationIdProvider;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.model.PantryDevice;
import eu.frigo.dispensa.sync.local.LocalSafSyncProviderLoader;
import eu.frigo.dispensa.ui.ProductListFragment;
import eu.frigo.dispensa.ui.SettingsFragment;
import eu.frigo.dispensa.util.LocaleHelper;
import eu.frigo.dispensa.util.ThemeHelper;

/**
 * Generates localized Fastlane phone screenshots (it-IT, en-US, de-DE, el-GR, pt-BR, ru-RU, cs-CZ, ca-ES)
 * in both Light and Dark themes for ALL defined Activities with realistic fake data on the JVM
 * using Robolectric Native Graphics.
 *
 * Run with:
 * JAVA_HOME=/Users/alicevangelista/Library/Java/JavaVirtualMachines/openjdk-23.0.1/Contents/Home \
 *   ./gradlew :app:testPlayDebugUnitTest --tests "eu.frigo.dispensa.screenshots.FastlaneScreenshotsTest" -Pfastlane.screenshots=true
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(application = Application.class, sdk = 34)
public class FastlaneScreenshotsTest {

    private static final int SCREEN_WIDTH_PX = 1080;
    private static final int SCREEN_HEIGHT_PX = 2340;

    private AppDatabase db;

    @Before
    public void setUp() throws Exception {
        Assume.assumeTrue(
                "Skipping Fastlane screenshot generation (pass -Pfastlane.screenshots=true to enable)",
                "true".equalsIgnoreCase(System.getProperty("fastlane.screenshots", "false"))
        );
        resetRepositorySingleton();
    }

    @After
    public void tearDown() throws Exception {
        resetRepositorySingleton();
        if (db != null) {
            db.close();
            AppDatabase.setTestInstance(null);
        }
    }

    private void resetRepositorySingleton() throws Exception {
        Field instanceField = Repository.class.getDeclaredField("INSTANCE");
        instanceField.setAccessible(true);
        instanceField.set(null, null);
    }

    private void initializeMlKitIfAvailable(Context context) {
        try {
            Class<?> mlKitContextClass = Class.forName("com.google.mlkit.common.sdkinternal.MlKitContext");
            Method zza = mlKitContextClass.getDeclaredMethod("zza", Context.class);
            zza.setAccessible(true);
            zza.invoke(null, context);
        } catch (Throwable ignored) {
            // ML Kit is only present in the 'play' flavor
        }
    }

    private static final class SampleCopy {
        final String homePantry;
        final String sharedPantry;
        final String officePantry;
        final String customFridge;
        final String customWine;
        final String subPantryPasta;
        final String subPantrySpices;
        final String p1Name;
        final String p1Note;
        final String p2Name;
        final String p2Note;
        final String p3Name;
        final String p3Note;
        final String p4Name;
        final String p4Note;
        final String catDairy;
        final String catOrganic;
        final String catBreakfast;
        final String shop1;
        final String shop2;
        final String shop3;
        final String shop4;
        final String shop5;
        final String editProductName;
        final String editProductNote;
        final String newShopItem;
        final String kitchenTablet;

        SampleCopy(
                String homePantry, String sharedPantry, String officePantry,
                String customFridge, String customWine,
                String subPantryPasta, String subPantrySpices,
                String p1Name, String p1Note,
                String p2Name, String p2Note,
                String p3Name, String p3Note,
                String p4Name, String p4Note,
                String catDairy, String catOrganic, String catBreakfast,
                String shop1, String shop2, String shop3, String shop4, String shop5,
                String editProductName, String editProductNote,
                String newShopItem, String kitchenTablet
        ) {
            this.homePantry = homePantry;
            this.sharedPantry = sharedPantry;
            this.officePantry = officePantry;
            this.customFridge = customFridge;
            this.customWine = customWine;
            this.subPantryPasta = subPantryPasta;
            this.subPantrySpices = subPantrySpices;
            this.p1Name = p1Name;
            this.p1Note = p1Note;
            this.p2Name = p2Name;
            this.p2Note = p2Note;
            this.p3Name = p3Name;
            this.p3Note = p3Note;
            this.p4Name = p4Name;
            this.p4Note = p4Note;
            this.catDairy = catDairy;
            this.catOrganic = catOrganic;
            this.catBreakfast = catBreakfast;
            this.shop1 = shop1;
            this.shop2 = shop2;
            this.shop3 = shop3;
            this.shop4 = shop4;
            this.shop5 = shop5;
            this.editProductName = editProductName;
            this.editProductNote = editProductNote;
            this.newShopItem = newShopItem;
            this.kitchenTablet = kitchenTablet;
        }

        static SampleCopy forLanguage(String languageCode) {
            switch (languageCode) {
                case "it":
                    return new SampleCopy(
                            "Dispensa Casa", "Casa al Mare (Condivisa)", "Snack Ufficio",
                            "Frigo Taverna", "Cantina Vini",
                            "Pasta e Cereali", "Conserve",
                            "Latte Fresco Intero", "Biologico, consumare entro 3gg dall'apertura",
                            "Rigatoni Trafilati al Bronzo", "Cottura 12 minuti",
                            "Passata di Pomodoro Rustica", "Pomodori 100% italiani",
                            "Bevanda Avena Barista", "Senza zuccheri aggiunti",
                            "Latticini", "Biologico", "Colazione",
                            "Olio Extravergine d'Oliva", "Uova Biologiche (x6)", "Farina Tipo 00 (1kg)",
                            "Caffè Macinato Moka", "Parmigiano Reggiano 24m",
                            "Latte Fresco Intero Bio", "Conservare in frigo a +4°C dopo l'apertura",
                            "Mozzarella di Bufala", "Tablet Cucina"
                    );
                case "de":
                    return new SampleCopy(
                            "Vorratskammer Zuhause", "Ferienhaus (Geteilt)", "Büro-Snacks",
                            "Kellerkühlschrank", "Weinkeller",
                            "Nudeln & Getreide", "Konserven",
                            "Frische Vollmilch", "Bio, nach dem Öffnen innerhalb von 3 Tagen verbrauchen",
                            "Rigatoni-Pasta", "Kochzeit 12 Minuten",
                            "Passierte Tomaten Rustikal", "100 % sonnengereifte Tomaten",
                            "Haferdrink Barista", "Ohne Zuckerzusatz",
                            "Milchprodukte", "Bio", "Frühstück",
                            "Natives Olivenöl Extra", "Bio-Eier (6 Stück)", "Weizenmehl Type 405 (1kg)",
                            "Gemahlener Espresso", "Parmesan 24 Monate",
                            "Bio-Vollmilch Frisch", "Nach dem Öffnen bei +4 °C im Kühlschrank lagern",
                            "Büffelmozzarella", "Küchen-Tablet"
                    );
                case "el":
                    return new SampleCopy(
                            "Ντουλάπι Σπιτιού", "Εξοχικό (Κοινόχρηστο)", "Σνακ Γραφείου",
                            "Ψυγείο Υπογείου", "Κάβα Κρασιών",
                            "Ζυμαρικά", "Κονσέρβες",
                            "Φρέσκο Πλήρες Γάλα", "Βιολογικό, κατανάλωση εντός 3 ημερών από το άνοιγμα",
                            "Ζυμαρικά Ριγκατόνι", "Χρόνος βρασμού 12 λεπτά",
                            "Πασάτα Ντομάτας", "100% ώριμες ντομάτες",
                            "Ρόφημα Βρώμης Barista", "Χωρίς προσθήκη ζάχαρης",
                            "Γαλακτοκομικά", "Βιολογικά", "Πρωινό",
                            "Εξαιρετικό Παρθένο Ελαιόλαδο", "Βιολογικά Αυγά (6 τμχ)", "Αλεύρι για Όλες τις Χρήσεις (1kg)",
                            "Αλεσμένος Καφές Espresso", "Παρμεζάνα 24 μηνών",
                            "Βιολογικό Φρέσκο Γάλα", "Διατηρείται στο ψυγείο στους +4°C μετά το άνοιγμα",
                            "Μοτσαρέλα", "Tablet Κουζίνας"
                    );
                case "pt-BR":
                    return new SampleCopy(
                            "Despensa de Casa", "Casa de Praia (Compartilhada)", "Lanches do Escritório",
                            "Geladeira da Adega", "Adega de Vinhos",
                            "Massas e Grãos", "Conservas",
                            "Leite Integral Fresco", "Orgânico, consumir em até 3 dias após abrir",
                            "Macarrão Rigatoni", "Tempo de cozimento 12 min",
                            "Passata de Tomate Rústica", "Tomates 100% selecionados",
                            "Bebida de Aveia Barista", "Sem adição de açúcares",
                            "Laticínios", "Orgânico", "Café da manhã",
                            "Azeite de Oliva Extravirgem", "Ovos Orgânicos (x6)", "Farinha de Trigo (1kg)",
                            "Café Moído Espresso", "Queijo Parmesão 24m",
                            "Leite Integral Orgânico", "Manter refrigerado a +4°C após abrir",
                            "Mussarela de Búfala", "Tablet da Cozinha"
                    );
                case "ru":
                    return new SampleCopy(
                            "Домашняя кладовая", "Дача (Общая)", "Перекусы в офисе",
                            "Холодильник в подвале", "Винный погреб",
                            "Паста и крупы", "Консервы",
                            "Свежее цельное молоко", "Органическое, употребить за 3 дня после вскрытия",
                            "Паста Ригатони", "Варить 12 минут",
                            "Томатная пассата", "100% спелые томаты",
                            "Овсяный напиток Barista", "Без добавления сахара",
                            "Молочные", "Органик", "Завтрак",
                            "Оливковое масло Extra Virgin", "Органические яйца (6 шт.)", "Пшеничная мука (1 кг)",
                            "Молотый кофе эспрессо", "Сыр Пармезан 24 мес.",
                            "Органическое свежее молоко", "Хранить в холодильнике при +4°C после вскрытия",
                            "Сыр Моцарелла", "Планшет на кухне"
                    );
                case "cs":
                    return new SampleCopy(
                            "Domácí spíž", "Chata (Sdílená)", "Kancelářské svačiny",
                            "Lednice ve sklepě", "Vinný sklep",
                            "Těstoviny", "Konzervy",
                            "Čerstvé plnotučné mléko", "Bio, spotřebovat do 3 dnů od otevření",
                            "Těstoviny Rigatoni", "Doba vaření 12 minut",
                            "Rajčatová passata", "100% zralá rajčata",
                            "Ovesný nápoj Barista", "Bez přidaného cukru",
                            "Mléčné", "Bio", "Snídaně",
                            "Extra panenský olivový olej", "Bio vejce (6 ks)", "Hladká mouka (1 kg)",
                            "Mletá káva Espresso", "Parmezán 24 měsíců",
                            "Čerstvé bio mléko", "Po otevření uchovávejte v lednici při +4 °C",
                            "Mozzarella", "Kuchyňský tablet"
                    );
                case "ca":
                    return new SampleCopy(
                            "Rebost de casa", "Casa de la platja (Compartit)", "Aperitius oficina",
                            "Nevera del celler", "Celler",
                            "Pasta i cereals", "Conserves",
                            "Llet fresca sencera", "Ecològica, consumir en 3 dies un cop oberta",
                            "Rigatoni artesans", "Temps de cocció 12 min",
                            "Salsa de tomàquet rústica", "100% tomàquets madurs",
                            "Beguda de civada Barista", "Sense sucres afegits",
                            "Lactis", "Ecològic", "Esmorzar",
                            "Oli d'oliva verge extra", "Ous ecològics (6 u.)", "Farina de blat (1 kg)",
                            "Cafè mòlt Espresso", "Formatge parmesà 24 mesos",
                            "Llet fresca ecològica", "Conservar a la nevera a +4 °C un cop oberta",
                            "Formatge mozzarella", "Tauleta de la cuina"
                    );
                default:
                    return new SampleCopy(
                            "Home Pantry", "Beach House (Shared)", "Office Snacks",
                            "Cellar Fridge", "Wine Cellar",
                            "Pasta & Grains", "Canned Goods",
                            "Fresh Whole Milk", "Organic, consume within 3d of opening",
                            "Bronze-Die Rigatoni Pasta", "Cooking time 12 mins",
                            "Rustic Tomato Passata", "100% Italian tomatoes",
                            "Oat Milk Barista Edition", "No added sugars",
                            "Dairy", "Organic", "Breakfast",
                            "Extra Virgin Olive Oil", "Organic Eggs (6 pack)", "All-Purpose Flour (1kg)",
                            "Ground Espresso Coffee", "Parmesan Cheese 24m",
                            "Organic Fresh Whole Milk", "Keep refrigerated at +4°C after opening",
                            "Mozzarella Cheese", "Kitchen Tablet"
                    );
            }
        }
    }

    private void prepareEnvironment(String languageCode, SampleCopy copy, boolean isDark) {
        Application app = ApplicationProvider.getApplicationContext();
        Locale locale = Locale.forLanguageTag(languageCode);
        Locale.setDefault(locale);
        LocaleHelper.setLocale(app, languageCode);
        AppCompatDelegate.setDefaultNightMode(
                isDark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
        );

        SyncFlavorInitializer.initialize(app);
        initializeMlKitIfAvailable(app);

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        prefs.edit()
                .putBoolean("main_hints_shown", true)
                .putBoolean(SettingsFragment.KEY_DEFUALT_ICON, true)
                .putString(app.getString(R.string.pref_key_theme), isDark ? ThemeHelper.DARK_MODE : ThemeHelper.LIGHT_MODE)
                .putString(ProductListFragment.PREF_LAYOUT_MANAGER_KEY, ProductListFragment.LAYOUT_GRID)
                .putString(SyncManager.KEY_WEBDAV_URL, "https://nextcloud.example.com/remote.php/dav/files/mario/")
                .putString(SyncManager.KEY_WEBDAV_USER, "mario.rossi")
                .putString(SyncManager.KEY_WEBDAV_PASS, "SuperSecretPassword123")
                .putString(SyncManager.KEY_WEBDAV_PATH, "/DispensaSync")
                .putBoolean(SyncManager.KEY_WEBDAV_MODE_SHARED, false)
                .putString(SyncManager.SYNC_WEBDAV_SYNCED_IDS, "1,2")
                .putString(LocalSafSyncProviderLoader.PREF_KEY_SAF_URI,
                        "content://com.android.externalstorage.documents/tree/primary%3ADispensaBackup")
                .commit();

        db = Room.inMemoryDatabaseBuilder(app, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        AppDatabase.setTestInstance(db);

        seedSampleData(app, copy);

        Repository repo = Repository.getInstance(app);
        repo.setCurrentDispensaId(1);
        waitForAsyncTasks();
    }

    private void seedSampleData(Context context, SampleCopy copy) {
        String ownerId = InstallationIdProvider.getOrCreateInstallationId(context);

        // 1. Dispense (Pantries)
        Dispensa homeDispensa = new Dispensa(copy.homePantry, true);
        homeDispensa.id = 1;
        homeDispensa.deviceOwnerId = ownerId;
        homeDispensa.deviceOwnerName = "Google Pixel 8 Pro";
        db.dispensaDao().insert(homeDispensa);

        Dispensa sharedDispensa = new Dispensa(copy.sharedPantry, false);
        sharedDispensa.id = 2;
        sharedDispensa.deviceOwnerId = "remote-owner-galaxy-s24";
        sharedDispensa.deviceOwnerName = "Samsung Galaxy S24";
        db.dispensaDao().insert(sharedDispensa);

        Dispensa officeDispensa = new Dispensa(copy.officePantry, false);
        officeDispensa.id = 3;
        officeDispensa.deviceOwnerId = ownerId;
        officeDispensa.deviceOwnerName = "Google Pixel 8 Pro";
        db.dispensaDao().insert(officeDispensa);

        // 2. Joined Pantry Configs (WebDAV & Local SAF)
        JoinedPantryConfig webdavConfig = new JoinedPantryConfig();
        webdavConfig.dispensaId = 2;
        webdavConfig.providerId = "webdav";
        webdavConfig.isShared = true;
        webdavConfig.url = "https://nextcloud.example.com/remote.php/dav/files/mario/";
        webdavConfig.username = "mario.rossi";
        webdavConfig.path = "/DispensaSync/CasaAlMare";
        db.joinedPantryConfigDao().insert(webdavConfig);

        JoinedPantryConfig safConfig = new JoinedPantryConfig();
        safConfig.dispensaId = 3;
        safConfig.providerId = "local_saf";
        safConfig.isShared = false;
        safConfig.path = "content://com.android.externalstorage.documents/tree/primary%3ADispensaBackup";
        db.joinedPantryConfigDao().insert(safConfig);

        // 3. Storage Locations (Predefined + Custom)
        List<StorageLocation> locations = PredefinedData.getInitialStorageLocations(1);
        for (StorageLocation loc : locations) {
            loc.isDefault = PredefinedData.LOCATION_PANTRY.equals(loc.getInternalKey());
        }
        StorageLocation customFridge = new StorageLocation(
                copy.customFridge,
                "CUSTOM_FRIGO_TAVERNA", 3, false, false
        );
        customFridge.dispensaId = 1;
        StorageLocation customWine = new StorageLocation(
                copy.customWine,
                "CUSTOM_CANTINA_VINI", 4, false, false
        );
        customWine.dispensaId = 1;
        // Nested sub-locations under the default Pantry tab so secondary tabs are visible in screenshots
        StorageLocation subPasta = new StorageLocation(
                copy.subPantryPasta,
                "CUSTOM_SUB_PASTA", 5, false, false
        );
        subPasta.dispensaId = 1;
        subPasta.parentKey = PredefinedData.LOCATION_PANTRY;
        subPasta.storageType = StorageLocation.TYPE_PANTRY;

        StorageLocation subCanned = new StorageLocation(
                copy.subPantrySpices,
                "CUSTOM_SUB_CANNED", 6, false, false
        );
        subCanned.dispensaId = 1;
        subCanned.parentKey = PredefinedData.LOCATION_PANTRY;
        subCanned.storageType = StorageLocation.TYPE_PANTRY;

        locations.add(customFridge);
        locations.add(customWine);
        locations.add(subPasta);
        locations.add(subCanned);
        db.storageLocationDao().insertAll(locations);

        // 4. Products + Categories
        long dayMs = 24L * 60L * 60L * 1000L;
        long now = System.currentTimeMillis();

        String milkImage = copyDummyProductImage(context, "dummy_milk.jpg");
        String rigatoniImage = copyDummyProductImage(context, "dummy_rigatoni.jpg");
        String passataImage = copyDummyProductImage(context, "dummy_passata.jpg");
        String oatMilkImage = copyDummyProductImage(context, "dummy_oat_milk.jpg");

        Product p1 = new Product(
                "8001120001234", 2, now + (2 * dayMs),
                copy.p1Name,
                milkImage, PredefinedData.LOCATION_PANTRY, now - dayMs, 3,
                copy.p1Note
        );
        p1.id = 1;
        p1.dispensaId = 1;

        Product p2 = new Product(
                "8001120005678", 4, now + (120 * dayMs),
                copy.p2Name,
                rigatoniImage, "CUSTOM_SUB_PASTA", 0L, -1,
                copy.p2Note
        );
        p2.id = 2;
        p2.dispensaId = 1;

        Product p3 = new Product(
                "8001120009012", 3, now + (240 * dayMs),
                copy.p3Name,
                passataImage, "CUSTOM_SUB_CANNED", 0L, 5,
                copy.p3Note
        );
        p3.id = 3;
        p3.dispensaId = 1;

        Product p4 = new Product(
                "8001120003456", 1, now + (45 * dayMs),
                copy.p4Name,
                oatMilkImage, PredefinedData.LOCATION_PANTRY, 0L, 5,
                copy.p4Note
        );
        p4.id = 4;
        p4.dispensaId = 1;

        db.productDao().insertAll(Arrays.asList(p1, p2, p3, p4));

        CategoryDefinition cat1 = new CategoryDefinition(copy.catDairy);
        long cat1Id = db.categoryDefinitionDao().insert(cat1);
        CategoryDefinition cat2 = new CategoryDefinition(copy.catOrganic);
        long cat2Id = db.categoryDefinitionDao().insert(cat2);
        db.productCategoryLinkDao().insert(new ProductCategoryLink(1, (int) cat1Id));
        db.productCategoryLinkDao().insert(new ProductCategoryLink(1, (int) cat2Id));

        // 5. Shopping List Items
        ShoppingItem s1 = new ShoppingItem(copy.shop1, 1, false);
        s1.dispensaId = 1;
        ShoppingItem s2 = new ShoppingItem(copy.shop2, 2, false);
        s2.dispensaId = 1;
        ShoppingItem s3 = new ShoppingItem(copy.shop3, 1, false);
        s3.dispensaId = 1;
        ShoppingItem s4 = new ShoppingItem(copy.shop4, 2, true);
        s4.dispensaId = 1;
        ShoppingItem s5 = new ShoppingItem(copy.shop5, 1, true);
        s5.dispensaId = 1;

        db.shoppingItemDao().insertAll(Arrays.asList(s1, s2, s3, s4, s5));
    }

    @Test
    @Config(qualifiers = "it-rIT-w411dp-h891dp-notnight-xxhdpi")
    public void captureItalianLightScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("it");
        prepareEnvironment("it", copy, false);
        captureAllActivitiesForLocale("it-IT", copy, "light");
    }

    @Test
    @Config(qualifiers = "it-rIT-w411dp-h891dp-night-xxhdpi")
    public void captureItalianDarkScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("it");
        prepareEnvironment("it", copy, true);
        captureAllActivitiesForLocale("it-IT", copy, "dark");
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-notnight-xxhdpi")
    public void captureEnglishLightScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("en");
        prepareEnvironment("en", copy, false);
        captureAllActivitiesForLocale("en-US", copy, "light");
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-night-xxhdpi")
    public void captureEnglishDarkScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("en");
        prepareEnvironment("en", copy, true);
        captureAllActivitiesForLocale("en-US", copy, "dark");
    }

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-notnight-xxhdpi")
    public void captureGermanLightScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("de");
        prepareEnvironment("de", copy, false);
        captureAllActivitiesForLocale("de-DE", copy, "light");
    }

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-night-xxhdpi")
    public void captureGermanDarkScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("de");
        prepareEnvironment("de", copy, true);
        captureAllActivitiesForLocale("de-DE", copy, "dark");
    }

    @Test
    @Config(qualifiers = "el-rGR-w411dp-h891dp-notnight-xxhdpi")
    public void captureGreekLightScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("el");
        prepareEnvironment("el", copy, false);
        captureAllActivitiesForLocale("el-GR", copy, "light");
    }

    @Test
    @Config(qualifiers = "el-rGR-w411dp-h891dp-night-xxhdpi")
    public void captureGreekDarkScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("el");
        prepareEnvironment("el", copy, true);
        captureAllActivitiesForLocale("el-GR", copy, "dark");
    }

    @Test
    @Config(qualifiers = "pt-rBR-w411dp-h891dp-notnight-xxhdpi")
    public void capturePortugueseBrLightScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("pt-BR");
        prepareEnvironment("pt-BR", copy, false);
        captureAllActivitiesForLocale("pt-BR", copy, "light");
    }

    @Test
    @Config(qualifiers = "pt-rBR-w411dp-h891dp-night-xxhdpi")
    public void capturePortugueseBrDarkScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("pt-BR");
        prepareEnvironment("pt-BR", copy, true);
        captureAllActivitiesForLocale("pt-BR", copy, "dark");
    }

    @Test
    @Config(qualifiers = "ru-rRU-w411dp-h891dp-notnight-xxhdpi")
    public void captureRussianLightScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("ru");
        prepareEnvironment("ru", copy, false);
        captureAllActivitiesForLocale("ru-RU", copy, "light");
    }

    @Test
    @Config(qualifiers = "ru-rRU-w411dp-h891dp-night-xxhdpi")
    public void captureRussianDarkScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("ru");
        prepareEnvironment("ru", copy, true);
        captureAllActivitiesForLocale("ru-RU", copy, "dark");
    }

    @Test
    @Config(qualifiers = "cs-rCZ-w411dp-h891dp-notnight-xxhdpi")
    public void captureCzechLightScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("cs");
        prepareEnvironment("cs", copy, false);
        captureAllActivitiesForLocale("cs-CZ", copy, "light");
    }

    @Test
    @Config(qualifiers = "cs-rCZ-w411dp-h891dp-night-xxhdpi")
    public void captureCzechDarkScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("cs");
        prepareEnvironment("cs", copy, true);
        captureAllActivitiesForLocale("cs-CZ", copy, "dark");
    }

    @Test
    @Config(qualifiers = "ca-rES-w411dp-h891dp-notnight-xxhdpi")
    public void captureCatalanLightScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("ca");
        prepareEnvironment("ca", copy, false);
        captureAllActivitiesForLocale("ca-ES", copy, "light");
    }

    @Test
    @Config(qualifiers = "ca-rES-w411dp-h891dp-night-xxhdpi")
    public void captureCatalanDarkScreenshots() throws Exception {
        SampleCopy copy = SampleCopy.forLanguage("ca");
        prepareEnvironment("ca", copy, true);
        captureAllActivitiesForLocale("ca-ES", copy, "dark");
    }

    private void captureAllActivitiesForLocale(String fastlaneLocaleDir, SampleCopy copy, String themeSuffix) throws Exception {
        // 1. MainActivity
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class)) {
            controller.setup();
            waitForAsyncTasks();
            ViewPager2 vp = controller.get().findViewById(R.id.viewPager);
            if (vp != null) {
                vp.setCurrentItem(1, false); // Select Dispensa/Pantry tab where sample products are stored
                waitForAsyncTasks();
            }
            MainActivity mainAct = controller.get();
            layoutRoot(mainAct);
            applyDummyProductImagesToMain(mainAct, copy);
            captureActivity(mainAct, fastlaneLocaleDir, "01_main_activity_" + themeSuffix + ".jpeg");
        }

        // 2. AddProductActivity (Populated with fake product data & category chips)
        Intent addIntent = new Intent(ApplicationProvider.getApplicationContext(), AddProductActivity.class);
        addIntent.putExtra(AddProductActivity.EXTRA_PRODUCT_ID, 1);
        try (ActivityController<AddProductActivity> controller = Robolectric.buildActivity(AddProductActivity.class, addIntent)) {
            controller.setup();
            waitForAsyncTasks();
            AddProductActivity act = controller.get();
            EditText etName = act.findViewById(R.id.editTextProductName);
            EditText etQty = act.findViewById(R.id.editTextQuantity);
            EditText etExpiry = act.findViewById(R.id.editTextExpiryDate);
            EditText etShelf = act.findViewById(R.id.editTextShelfLifeAfterOpening);
            EditText etNote = act.findViewById(R.id.editTextNote);
            ChipGroup chipGroup = act.findViewById(R.id.chipGroupCategories);

            if (etName != null) etName.setText(copy.editProductName);
            if (etQty != null) etQty.setText("2");
            if (etExpiry != null) {
                String dateStr = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                        .format(new Date(System.currentTimeMillis() + 5L * 86400000L));
                etExpiry.setText(dateStr);
            }
            if (etShelf != null) etShelf.setText("3");
            if (etNote != null) {
                etNote.setText(copy.editProductNote);
            }
            if (chipGroup != null && chipGroup.getChildCount() == 0) {
                for (String tag : new String[]{copy.catDairy, copy.catOrganic, copy.catBreakfast}) {
                    Chip chip = new Chip(act);
                    chip.setText(tag);
                    chip.setCloseIconVisible(true);
                    chipGroup.addView(chip);
                }
            }
            waitForAsyncTasks();
            ImageView productImageView = act.findViewById(R.id.imageViewProduct);
            if (productImageView != null) {
                Bitmap milkBitmap = loadDummyBitmap("dummy_milk.jpg");
                if (milkBitmap != null) {
                    productImageView.setImageBitmap(milkBitmap);
                    productImageView.setVisibility(View.VISIBLE);
                }
            }
            captureActivity(act, fastlaneLocaleDir, "02_add_product_activity_" + themeSuffix + ".jpeg");
        }

        // 3. ShoppingListActivity
        try (ActivityController<ShoppingListActivity> controller = Robolectric.buildActivity(ShoppingListActivity.class)) {
            controller.setup();
            waitForAsyncTasks();
            EditText etNewItem = controller.get().findViewById(R.id.editTextItemName);
            EditText etNewQty = controller.get().findViewById(R.id.editTextItemQuantity);
            if (etNewItem != null) etNewItem.setText(copy.newShopItem);
            if (etNewQty != null) etNewQty.setText("2");
            captureActivity(controller.get(), fastlaneLocaleDir, "03_shopping_list_activity_" + themeSuffix + ".jpeg");
        }

        // 4. SharedDispenseActivity
        try (ActivityController<SharedDispenseActivity> controller = Robolectric.buildActivity(SharedDispenseActivity.class)) {
            controller.setup();
            waitForAsyncTasks();
            captureActivity(controller.get(), fastlaneLocaleDir, "05_shared_dispense_activity_" + themeSuffix + ".jpeg");
        }

        Dispensa homeDispensa = db.dispensaDao().getDispensaByIdSync(1);

        // 5. ManageDevicesActivity (Dark only, used in Play Store curated set)
        if ("dark".equals(themeSuffix)) {
            Intent devicesIntent = new Intent(ApplicationProvider.getApplicationContext(), ManageDevicesActivity.class);
            devicesIntent.putExtra(ManageDevicesActivity.PANTRY_ID, homeDispensa);
            try (ActivityController<ManageDevicesActivity> controller = Robolectric.buildActivity(ManageDevicesActivity.class, devicesIntent)) {
                controller.setup();
                waitForAsyncTasks();
                ManageDevicesActivity act = controller.get();
                injectFakeDevices(act, copy);
                waitForAsyncTasks();
                captureActivity(act, fastlaneLocaleDir, "06_manage_devices_activity_" + themeSuffix + ".jpeg");
            }
        }

        // 6. SyncOnboardingActivity (Share mode with generated QR code)
        Intent onboardingIntent = new Intent(ApplicationProvider.getApplicationContext(), SyncOnboardingActivity.class);
        onboardingIntent.putExtra(SyncOnboardingActivity.EXTRA_MODE, SyncOnboardingActivity.MODE_SHARE);
        onboardingIntent.putExtra(ManageDevicesActivity.PANTRY_ID, homeDispensa);
        try (ActivityController<SyncOnboardingActivity> controller = Robolectric.buildActivity(SyncOnboardingActivity.class, onboardingIntent)) {
            controller.setup();
            waitForAsyncTasks();
            SyncOnboardingActivity act = controller.get();
            ImageView qrView = act.findViewById(R.id.iv_qr_code);
            if (qrView != null) {
                Bitmap qrBitmap = QrCodeGenerator.generate(
                        "https://enricofrigo.github.io/dispensa/syncjoin?data=DEMO_ENCRYPTED_PAIRING_TOKEN",
                        512
                );
                qrView.setVisibility(View.VISIBLE);
                qrView.setImageBitmap(qrBitmap);
            }
            waitForAsyncTasks();
            captureActivity(act, fastlaneLocaleDir, "07_sync_onboarding_activity_" + themeSuffix + ".jpeg");
        }

        // 7. SettingsActivity (ManageLocationsFragment)
        Intent locationsIntent = new Intent(ApplicationProvider.getApplicationContext(), SettingsActivity.class);
        locationsIntent.putExtra("OPEN_MANAGE_LOCATIONS", true);
        try (ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class, locationsIntent)) {
            controller.setup();
            waitForAsyncTasks();
            captureActivity(controller.get(), fastlaneLocaleDir, "11_manage_locations_activity_" + themeSuffix + ".jpeg");
        }

        // 8. SyncGDriveConfigActivity (Play flavor, Dark only, used in Play Store curated set)
        if ("dark".equals(themeSuffix)) {
            try {
                @SuppressWarnings("unchecked")
                Class<? extends Activity> gdriveClass = (Class<? extends Activity>) Class.forName(
                        "eu.frigo.dispensa.activity.SyncGDriveConfigActivity"
                );
                try (ActivityController<? extends Activity> controller = Robolectric.buildActivity(gdriveClass)) {
                    controller.setup();
                    waitForAsyncTasks();
                    Activity act = controller.get();
                    String pkg = act.getPackageName();
                    int idStatus = act.getResources().getIdentifier("tv_gdrive_status", "id", pkg);
                    int idSignIn = act.getResources().getIdentifier("btn_gdrive_sign_in", "id", pkg);
                    int idSignOut = act.getResources().getIdentifier("btn_gdrive_sign_out", "id", pkg);
                    int idSave = act.getResources().getIdentifier("btn_save_gdrive_config", "id", pkg);

                    TextView tvStatus = idStatus != 0 ? act.findViewById(idStatus) : null;
                    View btnSignIn = idSignIn != 0 ? act.findViewById(idSignIn) : null;
                    View btnSignOut = idSignOut != 0 ? act.findViewById(idSignOut) : null;
                    View btnSave = idSave != 0 ? act.findViewById(idSave) : null;
                    if (tvStatus != null) {
                        tvStatus.setText(act.getString(R.string.sync_gdrive_connected_as, "mario.rossi@gmail.com"));
                    }
                    if (btnSignIn != null) btnSignIn.setVisibility(View.GONE);
                    if (btnSignOut != null) btnSignOut.setVisibility(View.VISIBLE);
                    if (btnSave != null) btnSave.setEnabled(true);
                    waitForAsyncTasks();
                    captureActivity(act, fastlaneLocaleDir, "13_sync_gdrive_config_activity_" + themeSuffix + ".jpeg");
                }
            } catch (ClassNotFoundException ignored) {
                // Expected when running on the fdroid flavor
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void injectFakeDevices(ManageDevicesActivity activity, SampleCopy copy) throws Exception {
        String selfId = InstallationIdProvider.getOrCreateInstallationId(activity);

        Field listField = ManageDevicesActivity.class.getDeclaredField("deviceList");
        listField.setAccessible(true);
        List<PantryDevice> deviceList = (List<PantryDevice>) listField.get(activity);
        deviceList.clear();
        deviceList.add(new PantryDevice(selfId, "Google Pixel 8 Pro"));
        deviceList.add(new PantryDevice("dev-galaxy-s24-99a1", "Samsung Galaxy S24"));
        deviceList.add(new PantryDevice("dev-tablet-cucina-44b2", copy.kitchenTablet));

        Field adapterField = ManageDevicesActivity.class.getDeclaredField("adapter");
        adapterField.setAccessible(true);
        Object adapter = adapterField.get(activity);
        Method setMaster = adapter.getClass().getDeclaredMethod("setMaster", boolean.class);
        setMaster.setAccessible(true);
        setMaster.invoke(adapter, true);

        Method notifyDataSetChanged = adapter.getClass().getMethod("notifyDataSetChanged");
        notifyDataSetChanged.invoke(adapter);

        View progress = activity.findViewById(R.id.progress_devices);
        if (progress != null) progress.setVisibility(View.GONE);
        TextView tvEmpty = activity.findViewById(R.id.tv_empty_devices);
        if (tvEmpty != null) tvEmpty.setVisibility(View.GONE);
    }

    private String copyDummyProductImage(Context context, String resourceName) {
        File dir = new File(context.getCacheDir(), "screenshot_products");
        if (!dir.exists() && !dir.mkdirs()) {
            return null;
        }
        File outFile = new File(dir, resourceName);
        if (!outFile.exists() || outFile.length() == 0) {
            try (InputStream is = getClass().getClassLoader().getResourceAsStream("screenshots/" + resourceName)) {
                if (is == null) {
                    return null;
                }
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    byte[] buffer = new byte[4096];
                    int read;
                    while ((read = is.read(buffer)) != -1) {
                        fos.write(buffer, 0, read);
                    }
                }
            } catch (Exception e) {
                return null;
            }
        }
        return outFile.toURI().toString();
    }

    private Bitmap loadDummyBitmap(String resourceName) {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("screenshots/" + resourceName)) {
            if (is == null) {
                return null;
            }
            return BitmapFactory.decodeStream(is);
        } catch (Exception e) {
            return null;
        }
    }

    private void applyDummyProductImagesToMain(View rootView, SampleCopy copy) {
        if (!(rootView instanceof ViewGroup)) {
            return;
        }
        applyDummyProductImagesRecursive(rootView, copy, new java.util.HashSet<>());
    }

    private void applyDummyProductImagesToMain(Activity activity, SampleCopy copy) {
        applyDummyProductImagesToMain(activity.getWindow().getDecorView(), copy);
    }

    private void applyDummyProductImagesRecursive(View view, SampleCopy copy, java.util.Set<ImageView> updated) {
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyDummyProductImagesRecursive(group.getChildAt(i), copy, updated);
            }
            TextView tvName = view.findViewById(R.id.textViewItemProductName);
            ImageView ivProduct = view.findViewById(R.id.imageViewItemProduct);
            if (tvName != null && ivProduct != null && !updated.contains(ivProduct)) {
                String name = tvName.getText() != null ? tvName.getText().toString() : "";
                String imageName = null;
                if (copy.p1Name.equals(name)) {
                    imageName = "dummy_milk.jpg";
                } else if (copy.p2Name.equals(name)) {
                    imageName = "dummy_rigatoni.jpg";
                } else if (copy.p3Name.equals(name)) {
                    imageName = "dummy_passata.jpg";
                } else if (copy.p4Name.equals(name)) {
                    imageName = "dummy_oat_milk.jpg";
                }
                if (imageName != null) {
                    Bitmap bitmap = loadDummyBitmap(imageName);
                    if (bitmap != null) {
                        ivProduct.setImageBitmap(bitmap);
                        ivProduct.setVisibility(View.VISIBLE);
                        updated.add(ivProduct);
                    }
                }
            }
        }
    }

    private void layoutRoot(Activity activity) {
        View rootView = activity.getWindow().getDecorView();
        int widthSpec = View.MeasureSpec.makeMeasureSpec(SCREEN_WIDTH_PX, View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(SCREEN_HEIGHT_PX, View.MeasureSpec.EXACTLY);
        rootView.measure(widthSpec, heightSpec);
        rootView.layout(0, 0, SCREEN_WIDTH_PX, SCREEN_HEIGHT_PX);
        waitForAsyncTasks();
        rootView.measure(widthSpec, heightSpec);
        rootView.layout(0, 0, SCREEN_WIDTH_PX, SCREEN_HEIGHT_PX);
    }

    private void waitForAsyncTasks() {
        for (int i = 0; i < 8; i++) {
            try {
                Thread.sleep(25);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private void captureActivity(Activity activity, String fastlaneLocaleDir, String fileName) throws Exception {
        View rootView = activity.getWindow().getDecorView();

        int widthSpec = View.MeasureSpec.makeMeasureSpec(SCREEN_WIDTH_PX, View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(SCREEN_HEIGHT_PX, View.MeasureSpec.EXACTLY);
        rootView.measure(widthSpec, heightSpec);
        rootView.layout(0, 0, SCREEN_WIDTH_PX, SCREEN_HEIGHT_PX);
        waitForAsyncTasks();
        rootView.measure(widthSpec, heightSpec);
        rootView.layout(0, 0, SCREEN_WIDTH_PX, SCREEN_HEIGHT_PX);

        Bitmap bitmap = Bitmap.createBitmap(SCREEN_WIDTH_PX, SCREEN_HEIGHT_PX, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        rootView.draw(canvas);

        String baseOutputDir = System.getProperty("fastlane.output.dir", "fastlane/metadata/android");
        File targetDir = new File(baseOutputDir, fastlaneLocaleDir + "/images/phoneScreenshots");
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw new IllegalStateException("Cannot create directory: " + targetDir.getAbsolutePath());
        }

        File outFile = new File(targetDir, fileName);
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos);
        }
        System.out.println("Saved Fastlane screenshot: " + outFile.getAbsolutePath());
    }
}
