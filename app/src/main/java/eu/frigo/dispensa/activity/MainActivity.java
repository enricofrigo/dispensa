package eu.frigo.dispensa.activity;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.speech.RecognizerIntent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import eu.frigo.dispensa.BuildConfig;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.ActionMenuView;
import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.Toolbar;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import android.util.Log;
import androidx.preference.PreferenceManager;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.badge.BadgeUtils;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.skydoves.balloon.ArrowOrientation;

import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.adapter.LocationViewPagerAdapter;
import eu.frigo.dispensa.adapter.ProductListAdapter;
import eu.frigo.dispensa.deeplink.DeepLinkHandler;
import eu.frigo.dispensa.deeplink.VoiceProductParser;
import eu.frigo.dispensa.ui.ConsumeBottomSheetHelper;
import eu.frigo.dispensa.ui.VoiceAddBottomSheet;
import eu.frigo.dispensa.ui.ConsumeLotCandidate;
import eu.frigo.dispensa.ui.ConsumeLotSelector;
import eu.frigo.dispensa.ui.OnboardingTourHelper;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.backup.BackupManager;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.sync.core.engine.InstallationIdProvider;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.engine.SyncCoordinatorImpl;
import eu.frigo.dispensa.sync.core.event.SyncBus;
import eu.frigo.dispensa.sync.core.event.SyncEvent;
import eu.frigo.dispensa.ui.ProductListFragment;
import eu.frigo.dispensa.ui.SettingsFragment;
import eu.frigo.dispensa.util.LocaleHelper;
import eu.frigo.dispensa.util.LocationFormatter;
import eu.frigo.dispensa.viewmodel.DispensaViewModel;
import eu.frigo.dispensa.viewmodel.LocationViewModel;
import eu.frigo.dispensa.viewmodel.ProductViewModel;
import eu.frigo.dispensa.viewmodel.ShoppingListViewModel;

public class MainActivity extends AppCompatActivity
        implements ProductListAdapter.OnProductInteractionListener {

    private ProductViewModel productViewModel;
    private SearchView searchView;
    private boolean isInitialTabSet = false;
    private FloatingActionButton fab;
    private FloatingActionButton fabConsume;
    private FloatingActionButton fabVoiceAdd;
    private View fabContainer;
    private CoordinatorLayout mainCoordinatorLayout;
    private int originalFabBottomMargin;
    private MenuItem layoutToggleMenuItem;
    private ViewPager2 viewPager;
    private LocationViewPagerAdapter locationViewPagerAdapter;
    private LocationViewModel locationViewModel;
    private DispensaViewModel dispensaViewModel;
    private Dispensa currentDispensa;
    private ShoppingListViewModel shoppingListViewModel;
    private io.reactivex.rxjava3.disposables.Disposable syncDisposable;
    private BadgeDrawable shoppingBadge;
    private boolean isOwner = true;
    private boolean isCurrentDispensaShared = false;
    private DeepLinkHandler deepLinkHandler;
    private OnboardingTourHelper onboardingTourHelper;
    private boolean waitingForNotificationPermission = false;
    private final ActivityResultLauncher<String> requestPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), isGranted -> {
                waitingForNotificationPermission = false;
                if (isGranted) {
                    Toast.makeText(this, getString(R.string.notify_permission_accpeted), Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, getString(R.string.notify_permission_denied), Toast.LENGTH_LONG).show();
                }
                startOnboardingTourIfNeeded();
            });
    private final ActivityResultLauncher<Intent> addProductActivityLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                String message = null;
                if (result.getResultCode() == AppCompatActivity.RESULT_OK && result.getData() != null) {
                    String productName = result.getData().getStringExtra(AddProductActivity.NEW_PRODUCT_NAME);
                    boolean isEdit = result.getData().getBooleanExtra(AddProductActivity.NEW_PRODUCT_EDIT, false);
                    if (productName != null) {
                        message = isEdit ? String.format(getString(R.string.notify_update_product), productName)
                                : String.format(getString(R.string.notify_add_product), productName);
                    } else {
                        message = getString(R.string.notify_add_new_product);
                    }
                } else if (result.getResultCode() == AppCompatActivity.RESULT_CANCELED) {
                    message = getString(R.string.canceled);
                }
                if (message != null)
                    showSnackbarWithUndo(message, null);
            });

    private final ActivityResultLauncher<Intent> consumeScannerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == AppCompatActivity.RESULT_OK && result.getData() != null) {
                    String barcode = result.getData().getStringExtra(ConsumeScannerActivity.EXTRA_SCANNED_BARCODE);
                    Long scannedDate = null;
                    if (result.getData().hasExtra(ConsumeScannerActivity.EXTRA_SCANNED_DATE_MATCH)) {
                        scannedDate = result.getData().getLongExtra(ConsumeScannerActivity.EXTRA_SCANNED_DATE_MATCH, -1);
                        if (scannedDate == -1) scannedDate = null;
                    }
                    if (barcode != null) {
                        handleScannedBarcodeForConsume(barcode, scannedDate);
                    }
                }
            });

    private final ActivityResultLauncher<Intent> voiceAddLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == AppCompatActivity.RESULT_OK && result.getData() != null) {
                    ArrayList<String> matches = result.getData()
                            .getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    String spoken = (matches != null && !matches.isEmpty()) ? matches.get(0) : "";
                    showVoiceAddConfirmation(spoken);
                }
            });

    private final ActivityResultLauncher<String> exportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/octet-stream"), uri -> {
                if (uri != null) {
                    Integer currentDispensaId = currentDispensa != null ? currentDispensa.id : dispensaViewModel.getCurrentDispensaId().getValue();
                    AppDatabase.databaseWriteExecutor.execute(() -> {
                        int dispId = currentDispensaId != null ? currentDispensaId : 0;
                        if (dispId <= 0) {
                            Dispensa def = AppDatabase.getDatabase(this).dispensaDao().getDefaultDispensaSync();
                            if (def != null) {
                                dispId = def.id;
                            }
                        }
                        if (dispId <= 0) {
                            runOnUiThread(() -> Toast.makeText(this, "Errore: nessuna dispensa selezionata", Toast.LENGTH_SHORT).show());
                            return;
                        }
                        final int finalDispId = dispId;
                        try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                            BackupManager backupManager = new BackupManager(this);
                            backupManager.exportData(os, BuildConfig.VERSION_CODE, finalDispId);
                            runOnUiThread(
                                    () -> Toast.makeText(this, R.string.export_success, Toast.LENGTH_SHORT).show());
                        } catch (Exception e) {
                            Log.e("MainActivity", "Export failed", e);
                            runOnUiThread(() -> Toast
                                    .makeText(this, getString(R.string.export_error, e.getMessage()), Toast.LENGTH_LONG)
                                    .show());
                        }
                    });
                }
            });

    private final ActivityResultLauncher<String[]> importLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.import_confirm_title)
                            .setMessage(R.string.import_confirm_message)
                            .setPositiveButton(R.string.ok, (dialog, which) -> performImport(uri))
                            .setNegativeButton(R.string.cancel, null)
                            .show();
                }
            });

    private void performImport(android.net.Uri uri) {
        Integer currentDispensaId = currentDispensa != null ? currentDispensa.id : dispensaViewModel.getCurrentDispensaId().getValue();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            int dispId = currentDispensaId != null ? currentDispensaId : 0;
            if (dispId <= 0) {
                Dispensa def = AppDatabase.getDatabase(this).dispensaDao().getDefaultDispensaSync();
                if (def != null) {
                    dispId = def.id;
                }
            }
            if (dispId <= 0) {
                runOnUiThread(() -> Toast.makeText(this, "Errore: nessuna dispensa selezionata per l'import", Toast.LENGTH_SHORT).show());
                return;
            }
            final int finalDispId = dispId;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                BackupManager backupManager = new BackupManager(this);
                backupManager.importData(is, finalDispId);
                int missingImageCount = eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsImageResolver
                        .findProductsNeedingImageReload(this, AppDatabase.getDatabase(this), finalDispId).size();
                runOnUiThread(() -> {
                    Runnable restartMain = () -> {
                        Intent intent = new Intent(this, MainActivity.class);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(intent);
                        finish();
                    };
                    if (missingImageCount > 0) {
                        new AlertDialog.Builder(this)
                                .setTitle(R.string.import_success)
                                .setMessage(getString(R.string.off_reload_images_after_restore_message, missingImageCount))
                                .setCancelable(false)
                                .setPositiveButton(R.string.off_reload_images_action_download, (dialog, which) -> {
                                    eu.frigo.dispensa.work.OpenFoodFactsImageReloadScheduler.enqueueForDispensa(this, finalDispId);
                                    Toast.makeText(this, R.string.off_reload_images_started, Toast.LENGTH_SHORT).show();
                                    restartMain.run();
                                })
                                .setNegativeButton(R.string.off_reload_images_action_later, (dialog, which) -> restartMain.run())
                                .show();
                    } else {
                        Toast.makeText(this, R.string.import_success, Toast.LENGTH_LONG).show();
                        restartMain.run();
                    }
                });
            } catch (Exception e) {
                Log.e("MainActivity", "Import failed", e);
                runOnUiThread(() -> Toast
                        .makeText(this, getString(R.string.import_error, e.getMessage()), Toast.LENGTH_LONG).show());
            }
        });
    }

    private boolean askForNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this,
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                    new AlertDialog.Builder(this)
                            .setTitle(getString(R.string.notify_permission_title))
                            .setMessage(getString(R.string.notify_permission_description))
                            .setPositiveButton(getString(R.string.ok), (dialog, which) -> requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS))
                            .setNegativeButton(getString(R.string.cancel), (dialog, which) -> {
                                waitingForNotificationPermission = false;
                                dialog.dismiss();
                                startOnboardingTourIfNeeded();
                            })
                            .setOnCancelListener(dialog -> {
                                waitingForNotificationPermission = false;
                                startOnboardingTourIfNeeded();
                            })
                            .create().show();
                } else {
                    requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @SuppressLint("UnsafeOptInUsageError")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        LocaleHelper.applyLocaleOnCreate(this);
        setContentView(R.layout.activity_main);
        mainCoordinatorLayout = findViewById(R.id.main_coordinator_layout);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }

        TextView toolbarDispensaTitle = findViewById(R.id.toolbar_dispensa_title);
        View layoutDispensaTitle = findViewById(R.id.layout_dispensa_title);
        ImageView buttonManageDispensa = findViewById(R.id.button_manage_dispensa);

        View.OnClickListener openDispensaManager = v -> {
            Intent intent = new Intent(MainActivity.this, DispensaManagerActivity.class);
            startActivity(intent);
        };
        if (layoutDispensaTitle != null) {
            layoutDispensaTitle.setOnClickListener(openDispensaManager);
        }
        if (buttonManageDispensa != null) {
            buttonManageDispensa.setOnClickListener(openDispensaManager);
        }

        productViewModel = new ViewModelProvider(this).get(ProductViewModel.class);
        locationViewModel = new ViewModelProvider(this).get(LocationViewModel.class);
        dispensaViewModel = new ViewModelProvider(this).get(DispensaViewModel.class);

        // Osserva la dispensa corrente per aggiornare il titolo e la proprietà
        dispensaViewModel.getCurrentDispensa().observe(this, dispensa -> {
            this.currentDispensa = dispensa;
            if (dispensa != null) {
                if (toolbarDispensaTitle != null) {
                    toolbarDispensaTitle.setText(dispensa.getName());
                }
                String currentDeviceId = InstallationIdProvider.getOrCreateInstallationId(this);
                boolean wasOwner = isOwner;
                isOwner = currentDeviceId.equals(dispensa.deviceOwnerId);
                if (wasOwner != isOwner) {
                    invalidateOptionsMenu();
                }
                refreshCurrentDispensaSharedState(dispensa.id);
            } else if (toolbarDispensaTitle != null) {
                toolbarDispensaTitle.setText(R.string.app_name);
                if (isCurrentDispensaShared) {
                    isCurrentDispensaShared = false;
                    invalidateOptionsMenu();
                }
            }
        });

        observeSyncEvents();

        viewPager = findViewById(R.id.viewPager);
        TabLayout tabLayout = findViewById(R.id.tabLayout);

        // Shopping list button
        ImageButton btnShoppingList = findViewById(R.id.button_shopping_list);
        if (btnShoppingList != null) {
            btnShoppingList.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, ShoppingListActivity.class);
                startActivity(intent);
            });
        }

        // ShoppingList ViewModel + badge
        shoppingListViewModel = new ViewModelProvider(this).get(ShoppingListViewModel.class);

        // Osserva il conteggio non comprati per il badge
        shoppingListViewModel.getUncheckedCount().observe(this, count -> {
            updateShoppingBadge(Objects.requireNonNullElse(count, 0));
        });

        locationViewModel = new ViewModelProvider(this).get(LocationViewModel.class);
        locationViewPagerAdapter = new LocationViewPagerAdapter(this);
        viewPager.setAdapter(locationViewPagerAdapter);
        new TabLayoutMediator(tabLayout, viewPager, (tab, position) -> {
            StorageLocation currentLocation = locationViewPagerAdapter.getLocationAt(position);
            if (currentLocation != null) {
                SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
                boolean showPredefinedAsIcon = prefs.getBoolean(SettingsFragment.KEY_DEFUALT_ICON, false);
                Integer tabIcon = LocationFormatter.getIcon(currentLocation);
                if (showPredefinedAsIcon && tabIcon != null) {
                    tab.setIcon(tabIcon);
                    tab.setText(null);
                } else {
                    tab.setIcon(null);
                    tab.setText(LocationFormatter.getLocalizedName(this, currentLocation));
                }
            }
        }).attach();
        observeLocationsForTabs();
        fab = findViewById(R.id.fab);
        fabConsume = findViewById(R.id.fab_consume);
        fabVoiceAdd = findViewById(R.id.fab_voice_add);
        fabContainer = findViewById(R.id.fab_container);

        if (fabContainer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            originalFabBottomMargin = ((ViewGroup.MarginLayoutParams) fabContainer.getLayoutParams()).bottomMargin;
        } else {
            originalFabBottomMargin = 0;
        }
        ViewCompat.setOnApplyWindowInsetsListener(mainCoordinatorLayout, (v, windowInsets) -> {
            Insets navigationBarsInsets = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars());
            Insets statusBarsInsets = windowInsets.getInsets(WindowInsetsCompat.Type.statusBars());
            Insets imeInsets = windowInsets.getInsets(WindowInsetsCompat.Type.ime()); // Per la tastiera

            v.setPadding(
                    navigationBarsInsets.left,
                    statusBarsInsets.top,
                    navigationBarsInsets.right,
                    0);
            ViewGroup.MarginLayoutParams containerParams = (ViewGroup.MarginLayoutParams) fabContainer.getLayoutParams();
            int bottomInset = Math.max(navigationBarsInsets.bottom, imeInsets.bottom);
            containerParams.bottomMargin = originalFabBottomMargin + bottomInset;
            fabContainer.setLayoutParams(containerParams);
            if (viewPager != null) {
                viewPager.registerOnPageChangeCallback(pageChangeCallback);
            }
            return windowInsets;
        });

        fab.setOnClickListener(view -> launchAddProductScanner());

        fabConsume.setOnClickListener(view -> launchConsumeScanner());

        if (fabVoiceAdd != null) {
            fabVoiceAdd.setOnClickListener(view -> launchVoiceAdd());
        }

        deepLinkHandler = new DeepLinkHandler(createDeepLinkHost(), productViewModel, shoppingListViewModel);
        if (savedInstanceState == null) {
            processDeepLinkIntent(getIntent());
        }

        onboardingTourHelper = new OnboardingTourHelper(this, this);
        waitingForNotificationPermission = askForNotificationPermission();
        if (!waitingForNotificationPermission) {
            startOnboardingTourIfNeeded();
        }

    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        processDeepLinkIntent(intent);
    }

    private void processDeepLinkIntent(Intent intent) {
        if (deepLinkHandler != null && deepLinkHandler.handleIntent(intent)) {
            if (intent != null) {
                intent.setData(null);
            }
        }
    }

    private void launchAddProductScanner() {
        Intent intent = new Intent(MainActivity.this, AddProductActivity.class);
        if (locationViewPagerAdapter != null && locationViewPagerAdapter.getItemCount() > 0) {
            int currentItemPosition = viewPager.getCurrentItem();
            String currentLocationInternalKey = locationViewPagerAdapter
                    .getLocationInternalKeyAt(currentItemPosition);
            if (locationViewModel != null) {
                currentLocationInternalKey = locationViewModel.getEffectiveLocationKeyForCreation(currentLocationInternalKey);
            }
            intent.putExtra(AddProductActivity.PRESELECTED_LOCATION_INTERNAL_KEY, currentLocationInternalKey);
        }
        addProductActivityLauncher.launch(intent);
    }

    private void launchConsumeScanner() {
        Intent intent = new Intent(MainActivity.this, ConsumeScannerActivity.class);
        consumeScannerLauncher.launch(intent);
    }

    private void launchVoiceAdd() {
        String appSpeechLangTag = LocaleHelper.getSpeechRecognitionLanguageTag(this);
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, appSpeechLangTag);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, appSpeechLangTag);
        intent.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true);
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_add_prompt));
        try {
            voiceAddLauncher.launch(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.voice_add_unavailable, Toast.LENGTH_SHORT).show();
            showVoiceAddConfirmation("");
        }
    }

    private void showVoiceAddConfirmation(String spokenTranscript) {
        List<StorageLocation> locations = locationViewModel != null
                ? locationViewModel.getLocationsForTabs().getValue()
                : null;
        String currentTabLocationKey = null;
        if (locationViewPagerAdapter != null && locationViewPagerAdapter.getItemCount() > 0 && viewPager != null) {
            currentTabLocationKey = locationViewPagerAdapter.getLocationInternalKeyAt(viewPager.getCurrentItem());
        }
        VoiceProductParser.ParsedVoiceProduct parsed = VoiceProductParser.parse(
                this, spokenTranscript, java.time.LocalDate.now(), locations);

        VoiceAddBottomSheet.show(
                this,
                parsed,
                locations,
                currentTabLocationKey,
                new VoiceAddBottomSheet.Callback() {
                    @Override
                    public void onConfirm(
                            @androidx.annotation.NonNull String productName,
                            int quantity,
                            @androidx.annotation.Nullable Long expiryEpochMs,
                            @androidx.annotation.NonNull String locationInternalKey) {
                        if (deepLinkHandler != null) {
                            deepLinkHandler.saveManualProduct(
                                    productName, expiryEpochMs, locationInternalKey, quantity, false);
                        }
                    }

                    @Override
                    public void onRetryVoice() {
                        launchVoiceAdd();
                    }
                });
    }

    private DeepLinkHandler.Host createDeepLinkHost() {
        return new DeepLinkHandler.Host() {
            @androidx.annotation.NonNull
            @Override
            public Context getContext() {
                return MainActivity.this;
            }

            @Override
            public void runOnUi(@androidx.annotation.NonNull Runnable action) {
                runOnUiThread(action);
            }

            @Override
            public void openShoppingList(@androidx.annotation.Nullable String addedItemName, int addedQuantity) {
                Intent intent = new Intent(MainActivity.this, ShoppingListActivity.class);
                if (addedItemName != null && !addedItemName.trim().isEmpty()) {
                    intent.putExtra(ShoppingListActivity.EXTRA_ADDED_ITEM_NAME, addedItemName);
                    intent.putExtra(ShoppingListActivity.EXTRA_ADDED_ITEM_QTY, addedQuantity);
                }
                startActivity(intent);
            }

            @Override
            public void launchScannerIn() {
                launchAddProductScanner();
            }

            @Override
            public void launchScannerOut() {
                launchConsumeScanner();
            }

            @Override
            public void launchVoiceAdd() {
                MainActivity.this.launchVoiceAdd();
            }

            @Override
            public void consumeProductImmediately(@androidx.annotation.NonNull Product product) {
                consumeOne(product);
            }

            @Override
            public void showConsumeCandidates(
                    @androidx.annotation.NonNull List<Product> matches,
                    @androidx.annotation.NonNull java.util.Map<Integer, String> dispensaNamesById,
                    @androidx.annotation.NonNull java.util.Map<String, String> locationNamesByKey) {
                int activeDispensaId = currentDispensa != null
                        ? currentDispensa.id
                        : (dispensaViewModel.getCurrentDispensaId().getValue() != null
                                ? dispensaViewModel.getCurrentDispensaId().getValue()
                                : -1);
                List<ConsumeLotCandidate> candidates = ConsumeLotSelector.sortAndPrepareCandidates(
                        matches, dispensaNamesById, locationNamesByKey, activeDispensaId, null);
                if (!candidates.isEmpty()) {
                    showConsumeBottomSheet(candidates);
                }
            }

            @Override
            public void selectLocationTab(@androidx.annotation.Nullable String internalKey) {
                if (internalKey == null || locationViewPagerAdapter == null || viewPager == null) {
                    return;
                }
                int count = locationViewPagerAdapter.getItemCount();
                for (int i = 0; i < count; i++) {
                    if (internalKey.equals(locationViewPagerAdapter.getLocationInternalKeyAt(i))) {
                        viewPager.setCurrentItem(i, true);
                        return;
                    }
                }
            }

            @Override
            public void showSnackbar(@androidx.annotation.NonNull String message,
                    @androidx.annotation.Nullable String actionLabel,
                    @androidx.annotation.Nullable Runnable action) {
                View targetLayout = mainCoordinatorLayout != null
                        ? mainCoordinatorLayout
                        : findViewById(R.id.main_coordinator_layout);
                if (targetLayout != null) {
                    Snackbar snackbar = Snackbar.make(targetLayout, message, Snackbar.LENGTH_LONG);
                    if (fabContainer != null) {
                        snackbar.setAnchorView(fabContainer);
                    }
                    if (actionLabel != null && action != null) {
                        snackbar.setAction(actionLabel, v -> action.run());
                    }
                    snackbar.show();
                } else {
                    Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
                }
            }
        };
    }

    private void observeSyncEvents() {
        syncDisposable = SyncBus.getInstance().observe()
                .filter(event -> event instanceof SyncEvent.VersionMismatch)
                .observeOn(io.reactivex.rxjava3.android.schedulers.AndroidSchedulers.mainThread())
                .subscribe(event -> {
                    SyncEvent.VersionMismatch mismatch = (SyncEvent.VersionMismatch) event;
                    showVersionMismatchDialog(mismatch);
                });
    }

    private void showVersionMismatchDialog(SyncEvent.VersionMismatch mismatch) {
        new AlertDialog.Builder(this)
                .setTitle("Incompatibilità Versione")
                .setMessage("La struttura di condivisione cloud è cambiata o non è compatibile con questa versione dell'app.\n\n" +
                        "Se sei l'owner della dispensa, assicurati che la migrazione automatica avvenga riavviando il sync.\n" +
                        "Se sei un ospite, contatta l'owner per migrare alla nuova versione o aggiorna l'app.")
                .setPositiveButton(R.string.ok, null)
                .setIcon(android.R.drawable.ic_dialog_alert)
                .show();
    }

    private void startOnboardingTourIfNeeded() {
        if (onboardingTourHelper == null || waitingForNotificationPermission) {
            return;
        }
        Toolbar toolbar = findViewById(R.id.toolbar);
        View settingsAnchor = findOverflowMenuButton(toolbar);
        if (settingsAnchor == null) {
            settingsAnchor = toolbar;
        }
        View layoutDispensaTitle = findViewById(R.id.layout_dispensa_title);

        String settingsLocationsHint = getString(R.string.title_manage_locations)
                + ": "
                + getString(R.string.hint_manage_locations);

        List<OnboardingTourHelper.TourStep> steps = new ArrayList<>(4);
        steps.add(new OnboardingTourHelper.TourStep(
                fab,
                getString(R.string.hint_add_product),
                ArrowOrientation.BOTTOM,
                true));
        steps.add(new OnboardingTourHelper.TourStep(
                fabConsume,
                getString(R.string.hint_consume_product),
                ArrowOrientation.BOTTOM,
                true));
        steps.add(new OnboardingTourHelper.TourStep(
                settingsAnchor,
                settingsLocationsHint,
                ArrowOrientation.TOP,
                settingsAnchor != toolbar));
        steps.add(new OnboardingTourHelper.TourStep(
                layoutDispensaTitle,
                getString(R.string.hint_manage_pantries),
                ArrowOrientation.TOP,
                false));

        onboardingTourHelper.startIfNeeded(steps);
    }

    @androidx.annotation.Nullable
    private View findOverflowMenuButton(@androidx.annotation.Nullable Toolbar toolbar) {
        if (toolbar == null) {
            return null;
        }
        String overflowDesc = getString(androidx.appcompat.R.string.abc_action_menu_overflow_description);
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof androidx.appcompat.widget.ActionMenuView) {
                androidx.appcompat.widget.ActionMenuView menuView = (androidx.appcompat.widget.ActionMenuView) child;
                for (int j = 0; j < menuView.getChildCount(); j++) {
                    View menuChild = menuView.getChildAt(j);
                    CharSequence desc = menuChild.getContentDescription();
                    if ((desc != null && overflowDesc.contentEquals(desc))
                            || menuChild.getClass().getSimpleName().contains("OverflowMenuButton")) {
                        return menuChild;
                    }
                }
            }
        }
        return null;
    }

    private void observeLocationsForTabs() {
        locationViewModel.getLocationsForTabs().observe(this, locations -> {
            if (locations != null) {
                locationViewPagerAdapter.setLocations(locations);
                if (!isInitialTabSet) {
                    isInitialTabSet = true;
                    int defaultIndex = 0; // Default to 'All' tab
                    List<StorageLocation> allLocations = locationViewModel.getAllLocationsSorted().getValue();
                    StorageLocation defaultLoc = null;
                    if (allLocations != null) {
                        for (StorageLocation loc : allLocations) {
                            if (loc != null && loc.isDefault()) {
                                defaultLoc = loc;
                                break;
                            }
                        }
                    }
                    String targetTopKey = null;
                    if (defaultLoc != null) {
                        String effectiveParent = eu.frigo.dispensa.util.LocationFormatter.getEffectiveParentKey(defaultLoc, allLocations);
                        if (effectiveParent != null) {
                            targetTopKey = effectiveParent;
                            locationViewModel.setActiveSubLocation(effectiveParent, defaultLoc.getInternalKey());
                        } else {
                            targetTopKey = defaultLoc.getInternalKey();
                        }
                    }
                    for (int i = 0; i < locations.size(); i++) {
                        StorageLocation tabLoc = locations.get(i);
                        if ((targetTopKey != null && targetTopKey.equals(tabLoc.getInternalKey()))
                                || (targetTopKey == null && tabLoc.isDefault())) {
                            defaultIndex = i;
                            break;
                        }
                    }
                    final int indexToSelect = defaultIndex;
                    viewPager.post(() -> viewPager.setCurrentItem(indexToSelect, false));
                }
            }
        });
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        updateLayoutToggleIcon();
        restoreSearchViewQuery();

        MenuItem syncNowItem = menu.findItem(R.id.action_sync_now);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        boolean syncEnabled = prefs.getBoolean(SyncManager.KEY_SYNC_ENABLED, false);
        if (syncNowItem != null) {
            syncNowItem.setVisible(syncEnabled);
        }

        MenuItem syncLogItem = menu.findItem(R.id.action_sync_log);
        if (syncLogItem != null) {
            syncLogItem.setVisible(syncEnabled && isCurrentDispensaShared && currentDispensa != null);
        }

        return super.onPrepareOptionsMenu(menu);
    }

    private void refreshCurrentDispensaSharedState(int dispensaId) {
        io.reactivex.rxjava3.core.Single.fromCallable(() -> {
            eu.frigo.dispensa.data.AppDatabase db = eu.frigo.dispensa.data.AppDatabase.getDatabase(this);
            if (db.joinedPantryConfigDao().getConfigByDispensaId(dispensaId) != null) {
                return true;
            }
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
            String syncedIdsStr = prefs.getString(SyncManager.SYNC_WEBDAV_SYNCED_IDS, "");
            if (!syncedIdsStr.isEmpty()) {
                for (String sId : syncedIdsStr.split(",")) {
                    if (sId.trim().equals(String.valueOf(dispensaId))) {
                        return true;
                    }
                }
            }
            return false;
        })
        .subscribeOn(io.reactivex.rxjava3.schedulers.Schedulers.io())
        .observeOn(io.reactivex.rxjava3.android.schedulers.AndroidSchedulers.mainThread())
        .subscribe(shared -> {
            if (currentDispensa != null && currentDispensa.id == dispensaId && isCurrentDispensaShared != shared) {
                isCurrentDispensaShared = shared;
                invalidateOptionsMenu();
            }
        }, err -> Log.w("MainActivity", "Impossibile verificare stato condivisione dispensa", err));
    }

    private void restoreSearchViewQuery() {
        if (searchView != null && productViewModel != null && productViewModel.getSearchQuery().getValue() != null) {
            String currentQueryInViewModel = productViewModel.getSearchQuery().getValue();
            if (!searchView.getQuery().toString().equals(currentQueryInViewModel)) {
                Log.d("SearchViewRestore", "Ripristino query nella SearchView: '" + currentQueryInViewModel + "'");
                searchView.setQuery(currentQueryInViewModel, false);
            }

            if (!currentQueryInViewModel.isEmpty()) {
                if (searchView.isIconified()) {
                    searchView.setIconified(false);
                }
            } else {
                if (!searchView.isIconified() && !searchView.hasFocus()) {
                    searchView.setIconified(true);
                }
            }
        } else if (searchView != null && !searchView.isIconified() && !searchView.hasFocus()) {
            searchView.setIconified(true);
        }
    }

    private ProductListFragment getCurrentProductListFragment() {
        if (viewPager == null || locationViewPagerAdapter == null) {
            return null;
        }
        int currentItem = viewPager.getCurrentItem();
        long itemId = locationViewPagerAdapter.getItemId(currentItem);
        if (itemId == androidx.recyclerview.widget.RecyclerView.NO_ID) {
            return null;
        }
        Fragment fragment = getSupportFragmentManager().findFragmentByTag("f" + itemId);
        return fragment instanceof ProductListFragment ? (ProductListFragment) fragment : null;
    }

    public void updateLayoutToggleIcon() {
        if (layoutToggleMenuItem == null)
            return;

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        String layoutPreferenceKey = ProductListFragment.PREF_LAYOUT_MANAGER_KEY;
        Log.d("MainActivity", "layoutPreferenceKey: " + layoutPreferenceKey);
        String currentLayout = prefs.getString(layoutPreferenceKey, ProductListFragment.LAYOUT_LIST);
        if (currentLayout.equals(ProductListFragment.LAYOUT_GRID)) {
            layoutToggleMenuItem.setIcon(R.drawable.ic_view_list);
            layoutToggleMenuItem.setTitle(getString(R.string.layout_list_title));
        } else {
            layoutToggleMenuItem.setIcon(R.drawable.ic_view_grid);
            layoutToggleMenuItem.setTitle(getString(R.string.layout_grid_title));
        }
    }

    @Override
    public void onEditActionClicked(ProductWithCategoryDefinitions productWithCategoryDefinitions) {
        Product product = productWithCategoryDefinitions.product;
        Intent intent = new Intent(MainActivity.this, AddProductActivity.class);
        intent.putExtra(AddProductActivity.EXTRA_PRODUCT_ID, product.getId());
        intent.putExtra(AddProductActivity.EXTRA_PRODUCT_BARCODE, product.getBarcode());
        intent.putExtra(AddProductActivity.EXTRA_PRODUCT_QUANTITY, product.getQuantity());
        intent.putExtra(AddProductActivity.EXTRA_PRODUCT_EXPIRY_DATE, product.getExpiryDateString());
        intent.putExtra(AddProductActivity.EXTRA_PRODUCT_NAME, product.getProductName());
        intent.putExtra(AddProductActivity.EXTRA_PRODUCT_IMAGE, product.getImageUrl());
        intent.putExtra(AddProductActivity.PRESELECTED_LOCATION_INTERNAL_KEY, product.getStorageLocation());
        addProductActivityLauncher.launch(intent);
    }

    @Override
    public void onDeleteActionClicked(ProductWithCategoryDefinitions productWithCategoryDefinitions) {
        Product product = productWithCategoryDefinitions.product;
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.delete_product_title))
                .setMessage(String.format(getString(R.string.delete_product_descritpion), product.getProductName()))
                .setPositiveButton(getString(R.string.delete), (dialog, which) -> {
                    productViewModel.delete(product);
                    showSnackbarWithUndo(
                            String.format(getString(R.string.notify_delete_product), product.getProductName()),
                            () -> productViewModel.insert(product)
                    );
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .setIcon(android.R.drawable.ic_dialog_alert)
                .show();
    }

    @Override
    public void onProductMoveClicked(ProductWithCategoryDefinitions productWithDefs) {
        if (productWithDefs == null || productWithDefs.product == null) {
            return;
        }
        Product productToMove = productWithDefs.product;

        // Recupera le possibili locazioni
        // Assumendo che LocationViewModel esponga LiveData<List<LocationEntity>>
        if (locationViewModel == null) { // Fallback se locationViewModel non è inizializzato
            Log.e("MainActivity", "LocationViewModel is null, cannot show move dialog.");
            Toast.makeText(this, "Impossibile caricare le locazioni.", Toast.LENGTH_SHORT).show();
            return;
        }

        locationViewModel.getAllLocationsSorted().observe(this, locations -> {
            if (locations == null || locations.isEmpty()) {
                Toast.makeText(this, "Nessuna locazione disponibile per lo spostamento.",
                        Toast.LENGTH_SHORT).show();
                return;
            }

            // Ordina gerarchicamente e filtra la locazione corrente
            List<StorageLocation> orderedLocations = eu.frigo.dispensa.util.LocationFormatter.getOrderedHierarchically(locations);
            List<StorageLocation> otherLocations = new ArrayList<>();
            for (StorageLocation loc : orderedLocations) {
                if (!loc.getInternalKey().equals(productToMove.getStorageLocation())) {
                    otherLocations.add(loc);
                }
            }

            if (otherLocations.isEmpty()) {
                Toast.makeText(this, "Nessun'altra locazione disponibile per lo spostamento.",
                        Toast.LENGTH_SHORT).show();
                return;
            }

            CharSequence[] locationNames = new CharSequence[otherLocations.size()];
            for (int i = 0; i < otherLocations.size(); i++) {
                locationNames[i] = eu.frigo.dispensa.util.LocationFormatter.getHierarchicalName(this, otherLocations.get(i), locations);
            }

            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle(getString(R.string.move_product_to_title, productToMove.getProductName()));
            builder.setItems(locationNames, (dialog, which) -> {
                StorageLocation selectedLocation = otherLocations.get(which);
                String oldLocationKey = productToMove.getStorageLocation();
                String newLocationKey = selectedLocation.getInternalKey();

                Log.d("MainActivity", "Spostamento prodotto '" + productToMove.getProductName() +
                        "' da " + oldLocationKey + " a " + newLocationKey);

                productToMove.setStorageLocation(newLocationKey);
                productViewModel.update(productToMove);

                // Opzionale: Mostra un messaggio di conferma
                Toast.makeText(this,
                        String.format(getString(R.string.product_moved_toast), productToMove.getProductName(),
                                eu.frigo.dispensa.util.LocationFormatter.getLocalizedName(this, selectedLocation)),
                        Toast.LENGTH_SHORT).show();

                // L'aggiornamento del LiveData dovrebbe far sì che il prodotto scompaia da
                // questo tab
                // e appaia nel nuovo tab (se i tab osservano LiveData filtrati per locazione).
            });
            builder.setNegativeButton(android.R.string.cancel, null);
            builder.show();

            // IMPORTANTE: Rimuovi l'observer dopo che è stato usato per evitare chiamate
            // multiple
            // se l'utente clicca "sposta" più volte prima che il dialogo precedente sia
            // chiuso.
            // Questo è un punto delicato con LiveData dentro un handler di evento.
            // Una soluzione migliore potrebbe essere avere la lista di locazioni già
            // disponibile
            // come campo nel Fragment, aggiornato una sola volta.
            // Per ora, lo lasciamo così, ma considera alternative se noti problemi.
            // O, meglio ancora, recupera le locazioni una volta e passale al metodo del
            // dialogo.
        });
    }

    @Override
    public void onProductItemClickedForQuantity(ProductWithCategoryDefinitions productWithCategoryDefinitions) {
        Log.d("MainActivity", "onProductItemClickedForQuantity called with product: " + productWithCategoryDefinitions);
        if (productWithCategoryDefinitions == null)
            return;
        showConsumeBottomSheet(productWithCategoryDefinitions);
    }

    private void showConsumeBottomSheet(ProductWithCategoryDefinitions productWithDefs) {
        if (productWithDefs == null || productWithDefs.product == null) return;
        String dispensaName = currentDispensa != null ? currentDispensa.name : null;
        String locationDisplayName = resolveLocationDisplayNameFromCache(productWithDefs.product.getStorageLocation());
        ConsumeLotCandidate candidate = new ConsumeLotCandidate(
                productWithDefs.product, dispensaName, locationDisplayName, true, false);
        showConsumeBottomSheet(java.util.Collections.singletonList(candidate));
    }

    private String resolveLocationDisplayNameFromCache(String internalKey) {
        if (internalKey == null || internalKey.trim().isEmpty() || locationViewModel == null) {
            return null;
        }
        List<StorageLocation> cached = locationViewModel.getLocationsForTabs().getValue();
        if (cached != null) {
            for (StorageLocation loc : cached) {
                if (loc != null && internalKey.equals(loc.getInternalKey())) {
                    return loc.getName();
                }
            }
        }
        return null;
    }

    private void showConsumeBottomSheet(List<ConsumeLotCandidate> candidates) {
        if (candidates == null || candidates.isEmpty()) return;

        ConsumeBottomSheetHelper.showCandidates(this, candidates, new ConsumeBottomSheetHelper.OnConsumeActionListener() {
            @Override
            public void onConsumeWholeUnit(Product productToConsume) {
                consumeOne(productToConsume);
            }

            @Override
            public void onUpdatePercentage(Product productToUpdate, int newPercentage) {
                if (newPercentage < 100 && productToUpdate.getOpenedDate() <= 0) {
                    long now = System.currentTimeMillis();
                    eu.frigo.dispensa.ui.OpenedExpiryHelper.confirmOrProceed(
                            MainActivity.this,
                            productToUpdate.getExpiryDate(),
                            now,
                            productToUpdate.getShelfLifeAfterOpeningDays(),
                            new eu.frigo.dispensa.ui.OpenedExpiryHelper.OnExpiryChoiceListener() {
                                @Override
                                public void onUseOriginalExpiry(long openedTimestampMs) {
                                    productToUpdate.setRemainingPercentage(newPercentage);
                                    productToUpdate.setOpenedDate(openedTimestampMs);
                                    productViewModel.update(productToUpdate);
                                    if (newPercentage <= 25) {
                                        showShoppingSuggestionSnackbar(productToUpdate);
                                    }
                                }

                                @Override
                                public void onUseOpenedExpiry(long openedTimestampMs, long newExpiryTimestampMs) {
                                    productToUpdate.setRemainingPercentage(newPercentage);
                                    productToUpdate.setOpenedDate(openedTimestampMs);
                                    productToUpdate.setExpiryDate(newExpiryTimestampMs);
                                    productViewModel.update(productToUpdate);
                                    if (newPercentage <= 25) {
                                        showShoppingSuggestionSnackbar(productToUpdate);
                                    }
                                }
                            });
                    return;
                }
                productToUpdate.setRemainingPercentage(newPercentage);
                if (newPercentage == 100) {
                    productToUpdate.setOpenedDate(0L);
                }
                productViewModel.update(productToUpdate);

                if (newPercentage <= 25) {
                    showShoppingSuggestionSnackbar(productToUpdate);
                }
            }

            @Override
            public void onSplitAndConsume(Product originalProduct, int newPercentage) {
                int currentQty = originalProduct.getQuantity();
                if (currentQty <= 1) return;

                long now = System.currentTimeMillis();
                eu.frigo.dispensa.ui.OpenedExpiryHelper.confirmOrProceed(
                        MainActivity.this,
                        originalProduct.getExpiryDate(),
                        now,
                        originalProduct.getShelfLifeAfterOpeningDays(),
                        new eu.frigo.dispensa.ui.OpenedExpiryHelper.OnExpiryChoiceListener() {
                            @Override
                            public void onUseOriginalExpiry(long openedTimestampMs) {
                                productViewModel.splitProduct(originalProduct, newPercentage, null);
                                showSnackbarWithUndo(getString(R.string.opened_and_split_success, newPercentage, currentQty - 1), null);
                                if (newPercentage <= 25) {
                                    showShoppingSuggestionSnackbar(originalProduct);
                                }
                            }

                            @Override
                            public void onUseOpenedExpiry(long openedTimestampMs, long newExpiryTimestampMs) {
                                productViewModel.splitProduct(originalProduct, newPercentage, newExpiryTimestampMs);
                                showSnackbarWithUndo(getString(R.string.opened_and_split_success, newPercentage, currentQty - 1), null);
                                if (newPercentage <= 25) {
                                    showShoppingSuggestionSnackbar(originalProduct);
                                }
                            }
                        });
            }

            @Override
            public void onEditStockTarget(Product product) {
                productViewModel.getStockTargetForProductAsync(product, existing -> runOnUiThread(() -> {
                    Integer currentTarget = (existing != null && existing.targetQuantity > 0)
                            ? existing.targetQuantity : null;
                    eu.frigo.dispensa.ui.StockTargetDialogHelper.show(
                            MainActivity.this,
                            product,
                            currentTarget,
                            newTarget -> {
                                productViewModel.setOrClearStockTarget(product, newTarget);
                                String msg = newTarget > 0
                                        ? getString(R.string.stock_target_saved, newTarget)
                                        : getString(R.string.stock_target_cleared);
                                showSnackbarWithUndo(msg, null);
                            });
                }));
            }
        });
    }

    private void showShoppingSuggestionSnackbar(Product product) {
        String name = product.getProductName() != null ? product.getProductName() : product.getBarcode();
        View targetLayout = mainCoordinatorLayout != null ? mainCoordinatorLayout : findViewById(R.id.main_coordinator_layout);
        if (targetLayout != null) {
            Snackbar snackbar = Snackbar.make(targetLayout,
                    getString(R.string.product_almost_finished_snackbar, name),
                    Snackbar.LENGTH_LONG);
            if (fabContainer != null) {
                snackbar.setAnchorView(fabContainer);
            }
            snackbar.setAction(R.string.action_add_to_cart, v -> {
                shoppingListViewModel.addItem(name, 1);
            });
            snackbar.show();
        }
    }

    @Override
    public void onShoppingCartToggled(ProductWithCategoryDefinitions product, boolean currentlyInList) {
        String productName = product.product.getProductName();
        if (productName == null || productName.isEmpty()) return;
        if (currentlyInList) {
            shoppingListViewModel.removeItem(productName);
        } else {
            String productKey = eu.frigo.dispensa.data.stocktarget.ProductStockTarget.resolveProductKey(product.product);
            shoppingListViewModel.addItem(productName, product.product.getQuantity(), productKey);
        }
    }

    @SuppressLint("UnsafeOptInUsageError")
    private void updateShoppingBadge(int count) {
        ImageButton btnShoppingList = findViewById(R.id.button_shopping_list);
        if (btnShoppingList == null) return;

        if (shoppingBadge == null) {
            shoppingBadge = BadgeDrawable.create(this);
            shoppingBadge.setBackgroundColor(ContextCompat.getColor(this, R.color.md_theme_secondary));
            shoppingBadge.setBadgeTextColor(ContextCompat.getColor(this, R.color.md_theme_onSecondary));
            shoppingBadge.setHorizontalOffset(12);
            shoppingBadge.setVerticalOffset(12);
        }
        shoppingBadge.setVisible(false);

        if (count > 0) {
            shoppingBadge.setNumber(count);
            btnShoppingList.post(() -> BadgeUtils.attachBadgeDrawable(shoppingBadge, btnShoppingList));
        } else {
            shoppingBadge.setVisible(false);
            shoppingBadge.clearNumber();
            BadgeUtils.detachBadgeDrawable(shoppingBadge, btnShoppingList);
        }
    }

    public void showSnackbarWithUndo(String message, Runnable undoAction) {
        View targetLayout = mainCoordinatorLayout != null ? mainCoordinatorLayout : findViewById(R.id.main_coordinator_layout);
        if (targetLayout != null) {
            Snackbar snackbar = Snackbar.make(targetLayout, message, Snackbar.LENGTH_LONG);
            if (fabContainer != null) {
                snackbar.setAnchorView(fabContainer);
            }
            if (undoAction != null) {
                snackbar.setAction(getString(R.string.cancel).toUpperCase(), v -> undoAction.run());
            }
            snackbar.show();
        } else {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        }
    }

    private void handleScannedBarcodeForConsume(String barcode, Long scannedDate) {
        productViewModel.getConsumeCandidatesByBarcodeAsync(barcode, (products, dispensaNamesById, locationNamesByKey) -> runOnUiThread(() -> {
            if (products == null || products.isEmpty()) {
                Toast.makeText(this, R.string.consume_product_not_found, Toast.LENGTH_LONG).show();
                return;
            }
            int activeDispensaId = currentDispensa != null
                    ? currentDispensa.id
                    : (dispensaViewModel.getCurrentDispensaId().getValue() != null
                            ? dispensaViewModel.getCurrentDispensaId().getValue()
                            : -1);
            List<ConsumeLotCandidate> candidates = ConsumeLotSelector.sortAndPrepareCandidates(
                    products, dispensaNamesById, locationNamesByKey, activeDispensaId, scannedDate);
            if (!candidates.isEmpty()) {
                showConsumeBottomSheet(candidates);
            }
        }));
    }

    private void consumeOne(Product product) {
        int currentQuantity = product.getQuantity();
        if (currentQuantity > 1) {
            Product updatedProduct = product.copyWithNewQuantity(currentQuantity - 1);
            productViewModel.update(updatedProduct);
            productViewModel.reconcileStockTargetOnConsume(product);
            showSnackbarWithUndo(getString(R.string.consume_success), () -> productViewModel.update(product));
        } else {
            productViewModel.delete(product);
            productViewModel.reconcileStockTargetOnConsume(product);
            showSnackbarWithUndo(
                    String.format(getString(R.string.notify_used), product.getProductName()),
                    () -> productViewModel.insert(product));
        }
    }


    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        MenuItem searchItem = menu.findItem(R.id.action_search);
        if (searchItem != null) {
            searchView = (SearchView) searchItem.getActionView();
            if (searchView != null) {
                setupSearchView();
                restoreSearchViewQuery();
            } else {
                Log.e("MainActivity", "SearchView non trovato nell'item di menu!");
            }
        } else {
            Log.e("MainActivity", "Item di menu action_search non trovato!");
        }
        layoutToggleMenuItem = menu.findItem(R.id.action_toggle_layout);
        updateLayoutToggleIcon();
        return true;
    }

    private void setupSearchView() {
        searchView.setQueryHint(getString(R.string.action_search_hint));

        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                productViewModel.setSearchQuery(query);
                searchView.clearFocus();
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                productViewModel.setSearchQuery(newText);
                return true;
            }
        });

        searchView.setOnCloseListener(() -> {
            if (productViewModel != null) {
                productViewModel.setSearchQuery("");
            }
            return false;
        });

        searchView.setOnQueryTextFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus && searchView.getQuery().length() == 0) {
                if (productViewModel != null && !"".equals(productViewModel.getSearchQuery().getValue())) {
                    productViewModel.setSearchQuery("");
                }
            }
        });
    }

    private void launchExportForDispensa(Dispensa dispensa) {
        if (dispensa == null) return;
        String pantryName = dispensa.getName();
        if (pantryName == null || pantryName.trim().isEmpty()) {
            pantryName = "Dispensa";
        }
        String safePantryName = pantryName.replaceAll("[\\\\/:*?\"<>|\\s]", "_");
        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        String fileName = safePantryName + "_backup_" + timestamp + ".dsp";
        exportLauncher.launch(fileName);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_manage_dispense) {
            Intent intent = new Intent(MainActivity.this, DispensaManagerActivity.class);
            startActivity(intent);
            return true;
        } else if (id == R.id.action_manage_locations) {
            Intent intent = new Intent(MainActivity.this, SettingsActivity.class);
            intent.putExtra("OPEN_MANAGE_LOCATIONS", true);
            startActivity(intent);
            return true;
        } else if (id == R.id.action_sort) {
            showSortOrderDialog();
            return true;
        } else if (id == R.id.action_toggle_layout) {
            ProductListFragment currentFragment = getCurrentProductListFragment();
            if (currentFragment != null) {
                currentFragment.toggleLayoutManager();
            } else {
                SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
                String currentLayout = prefs.getString(ProductListFragment.PREF_LAYOUT_MANAGER_KEY, ProductListFragment.LAYOUT_LIST);
                String newLayout = currentLayout.equals(ProductListFragment.LAYOUT_LIST)
                        ? ProductListFragment.LAYOUT_GRID
                        : ProductListFragment.LAYOUT_LIST;
                prefs.edit().putString(ProductListFragment.PREF_LAYOUT_MANAGER_KEY, newLayout).apply();
            }
            updateLayoutToggleIcon();
            return true;
        } else if (id == R.id.action_sync_now) {
            SyncCoordinatorImpl.getInstance(this).triggerManualSync();
            Toast.makeText(this, R.string.pref_sync_now_title, Toast.LENGTH_SHORT).show();
            return true;
        } else if (id == R.id.action_sync_log) {
            if (currentDispensa != null) {
                Intent intent = new Intent(this, SyncLogActivity.class);
                intent.putExtra(SyncLogActivity.EXTRA_PANTRY, currentDispensa);
                startActivity(intent);
            }
            return true;
        } else if (id == R.id.action_settings) {
            Intent intent = new Intent(this, SettingsActivity.class);
            startActivity(intent);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }


    @Override
    protected void onResume() {
        super.onResume();
        if (viewPager != null) {
            viewPager.registerOnPageChangeCallback(pageChangeCallback);
        }
        if (locationViewPagerAdapter != null) {
            locationViewPagerAdapter.notifyDataSetChanged();
        }
        if (!waitingForNotificationPermission) {
            startOnboardingTourIfNeeded();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (viewPager != null) {
            viewPager.unregisterOnPageChangeCallback(pageChangeCallback);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (onboardingTourHelper != null) {
            onboardingTourHelper.dismiss();
        }
        if (viewPager != null) {
            viewPager.unregisterOnPageChangeCallback(pageChangeCallback);
        }
        if (syncDisposable != null && !syncDisposable.isDisposed()) {
            syncDisposable.dispose();
        }
    }

    private final ViewPager2.OnPageChangeCallback pageChangeCallback = new ViewPager2.OnPageChangeCallback() {
        @Override
        public void onPageSelected(int position) {
            super.onPageSelected(position);
            invalidateOptionsMenu();
        }
    };

    private void showSortOrderDialog() {
        final eu.frigo.dispensa.ui.ProductSortOrder[] options = eu.frigo.dispensa.ui.ProductSortOrder.values();
        final CharSequence[] labels = new CharSequence[] {
                getString(R.string.sort_expiry_asc),
                getString(R.string.sort_name_asc),
                getString(R.string.sort_remaining_asc),
                getString(R.string.sort_quantity_asc)
        };
        eu.frigo.dispensa.ui.ProductSortOrder current = productViewModel != null && productViewModel.getSortOrder().getValue() != null
                ? productViewModel.getSortOrder().getValue()
                : eu.frigo.dispensa.ui.ProductSortOrder.EXPIRY_ASC;
        int checkedIndex = current.ordinal();

        new AlertDialog.Builder(this)
                .setTitle(R.string.sort_dialog_title)
                .setSingleChoiceItems(labels, checkedIndex, (dialog, which) -> {
                    if (productViewModel != null && which >= 0 && which < options.length) {
                        productViewModel.setSortOrder(options[which]);
                    }
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (searchView != null && !searchView.isIconified()) {
            searchView.setIconified(true);
            searchView.onActionViewCollapsed();
        }
    }
}
