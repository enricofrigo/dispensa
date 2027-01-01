package eu.frigo.dispensa.activity;

import static android.view.View.GONE;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.Image;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.util.Size;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.widget.Toolbar;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;

import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;
import androidx.lifecycle.ViewModelProvider;
import android.util.Log;
import androidx.preference.PreferenceManager;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import androidx.core.content.FileProvider;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.util.CategoryTagHelper;
import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsApiService;
import eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsRetrofitClient;
import eu.frigo.dispensa.network.openfoodfacts.model.OpenFoodFactsProductResponse;
import eu.frigo.dispensa.ui.SettingsFragment;
import eu.frigo.dispensa.util.KeyboardUtils;
import eu.frigo.dispensa.viewmodel.AddProductViewModel;
import eu.frigo.dispensa.util.DateConverter;
import retrofit2.Callback;
import retrofit2.Response;

@SuppressLint("UnsafeOptInUsageError")
public class AddProductActivity extends AppCompatActivity {

    private Spinner spinnerStorageLocation;
    private TextInputEditText editTextBarcode;
    private TextInputEditText editTextQuantity;
    private ImageButton buttonDecrementQuantityActivity;
    private ImageButton buttonIncrementQuantityActivity;

    private static final String DEFAULT_QUANTITY = "1";
    private TextInputEditText editTextExpiryDate;
    private android.widget.CheckBox checkBoxNoExpiry;
    private OpenFoodFactsRetrofitClient.CancellableLookup activeOpenFactsLookup;
    private AddProductViewModel addProductViewModel;
    private int currentProductId = -1;
    private boolean isEditMode = false;
    private boolean hasLoadedProductForEdit = false;
    private boolean hasAttemptedEditImageReload = false;
    private androidx.camera.view.PreviewView previewViewScanner;
    private ListenableFuture<ProcessCameraProvider> cameraProviderFuture;
    private ExecutorService cameraExecutor;
    private com.google.mlkit.vision.barcode.BarcodeScanner barcodeScanner;
    private TextRecognizer textRecognizer;
    private boolean isCameraPermissionGranted;
    private TextInputEditText editTextProductName;
    private ImageView imageViewProduct;
    private ImageButton buttonRescanExpiryDate;
    private final Calendar calendar = Calendar.getInstance();
    private String currentProductNameFromApi;
    private String currentImageUrlFromApi;
    private ChipGroup chipGroupCategories;
    private TextInputEditText editTextNewCategory;
    private final Set<String> currentProductTagsSet = new HashSet<>();
    private String preselectedLocationValue = null;
    private final List<StorageLocation> availableLocations = new ArrayList<>();
    private ArrayAdapter<String> locationSpinnerAdapter;
    private String selectedStorageInternalKey;
    private ProductWithCategoryDefinitions productBeingEdited;
    private TextInputEditText editTextShelfLifeAfterOpening;
    private TextInputEditText editTextNote;
    private TextInputEditText editTextStockTarget;
    private Button buttonMarkAsOpened;
    private Button buttonMarkAsClosed;
    private TextView textViewOpenedDate;
    private Long currentOpenedDate = 0L;
    private int currentShelfLifeDays = -1;
    private int currentRemainingPercentage = 100;
    private ChipGroup chipGroupEditPercentages;
    private Chip chipEditPercent100;
    private Chip chipEditPercent75;
    private Chip chipEditPercent50;
    private Chip chipEditPercent25;
    private String lastDiscardedExpiryDate = null;
    private boolean isRescanning = false;
    private int savedBatchesCount = 0;
    private String lastSavedProductName = "";
    private NestedScrollView nestedScrollView;
    public final static String EXTRA_BARCODE = "SCANNED_BARCODE_DATA";
    public final static String EXTRA_PRODUCT_ID = "PRODUCT_ID";
    public final static String EXTRA_PRODUCT_NAME = "PRODUCT_NAME";
    public final static String EXTRA_PRODUCT_IMAGE = "PRODUCT_IMAGE";
    public final static String EXTRA_PRODUCT_QUANTITY = "PRODUCT_QUANTITY";
    public final static String EXTRA_PRODUCT_EXPIRY_DATE = "PRODUCT_EXPIRY_DATE";
    public final static String EXTRA_PRODUCT_BARCODE = "PRODUCT_BARCODE";
    public final static String NEW_PRODUCT_NAME = "NEW_PRODUCT_NAME";
    public final static String NEW_PRODUCT_EDIT = "NEW_PRODUCT_EDIT";
    public final static String PRESELECTED_LOCATION_INTERNAL_KEY = "PRESELECTED_LOCATION_INTERNAL_KEY";

    private ActivityResultLauncher<String> pickImageForScannerLauncher;

    /** URI del file temporaneo per la foto del prodotto scattata con la fotocamera */
    private Uri productPhotoCaptureUri;
    private String currentPhotoPath; // <-- Per salvare il path assoluto

    /** Picker galleria per l'immagine del prodotto */
    private ActivityResultLauncher<String> pickProductImageLauncher;

    /** Fotocamera per scattare una nuova foto del prodotto */
    private ActivityResultLauncher<Uri> takeProductPhotoLauncher;

    private final ActivityResultLauncher<String> requestPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    isCameraPermissionGranted = true;
                    Toast.makeText(this, getString(R.string.camera_permission_accepted), Toast.LENGTH_SHORT).show();
                    startCamera();
                } else {
                    isCameraPermissionGranted = false;
                    Toast.makeText(this, getString(R.string.camera_permission_denied), Toast.LENGTH_LONG).show();
                }
            });

    private final ActivityResultLauncher<Intent> barcodeScannerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    String scannedBarcode = result.getData().getStringExtra(EXTRA_BARCODE);
                    if (scannedBarcode != null) {
                        editTextBarcode.setText(scannedBarcode);
                    } else {
                        Toast.makeText(this, getString(R.string.scan_barcode_error), Toast.LENGTH_SHORT).show();
                    }
                }
            });

    @SuppressLint("UnsafeOptInUsageError")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_add_product);

        View rootLayout = findViewById(R.id.add_product_root_layout);
        nestedScrollView = findViewById(R.id.add_product_nested_scroll);
        final View bottomActionsLayout = findViewById(R.id.layout_bottom_actions);
        final MaterialButton buttonSaveProduct = findViewById(R.id.buttonSaveProduct);
        final MaterialButton buttonSaveAndAddAnotherExpiry = findViewById(R.id.buttonSaveAndAddAnotherExpiry);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout, (v, windowInsets) -> {
            Insets systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());

            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);

            if (nestedScrollView != null) {
                nestedScrollView.setPadding(
                        nestedScrollView.getPaddingLeft(),
                        nestedScrollView.getPaddingTop(),
                        nestedScrollView.getPaddingRight(),
                        Math.max(systemBars.bottom, ime.bottom)
                                + (int) (88 * getResources().getDisplayMetrics().density));
            }

            if (bottomActionsLayout != null) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) bottomActionsLayout
                        .getLayoutParams();
                lp.bottomMargin = Math.max(systemBars.bottom, ime.bottom);
                bottomActionsLayout.setLayoutParams(lp);
            }

            return windowInsets;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (savedBatchesCount > 0) {
                    Intent resultIntent = new Intent();
                    resultIntent.putExtra(NEW_PRODUCT_NAME, lastSavedProductName);
                    resultIntent.putExtra(NEW_PRODUCT_EDIT, false);
                    setResult(RESULT_OK, resultIntent);
                }
                finish();
            }
        });

        addProductViewModel = new ViewModelProvider(this).get(AddProductViewModel.class);
        Toolbar toolbarAddProduct = findViewById(R.id.toolbar_add_product);
        if (toolbarAddProduct != null) {
            setSupportActionBar(toolbarAddProduct);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
                getSupportActionBar().setTitle(getString(R.string.add_product));
            }
        }

        editTextBarcode = findViewById(R.id.editTextBarcode);
        ImageButton buttonScanCamera = findViewById(R.id.buttonScanCamera);
        ImageButton buttonScanGallery = findViewById(R.id.buttonScanGallery);
        buttonRescanExpiryDate = findViewById(R.id.buttonRescanExpiryDate);
        editTextQuantity = findViewById(R.id.editTextQuantity);
        buttonDecrementQuantityActivity = findViewById(R.id.buttonDecrementQuantityActivity);
        buttonIncrementQuantityActivity = findViewById(R.id.buttonIncrementQuantityActivity);
        editTextExpiryDate = findViewById(R.id.editTextExpiryDate);
        checkBoxNoExpiry = findViewById(R.id.checkBoxNoExpiry);
        if (checkBoxNoExpiry != null) {
            checkBoxNoExpiry.setOnCheckedChangeListener((buttonView, isChecked) -> applyNoExpiryState(isChecked));
        }
        previewViewScanner = findViewById(R.id.previewViewScanner);
        editTextProductName = findViewById(R.id.editTextProductName);
        imageViewProduct = findViewById(R.id.imageViewProduct);
        if (imageViewProduct != null) {
            imageViewProduct.setImageResource(R.drawable.ic_placeholder_image);
            imageViewProduct.setVisibility(View.VISIBLE);
            imageViewProduct.setOnClickListener(v -> showProductImageOptionsDialog());
        }
        cameraExecutor = Executors.newSingleThreadExecutor();
        spinnerStorageLocation = findViewById(R.id.spinnerStorageLocation);
        if (getIntent().hasExtra(PRESELECTED_LOCATION_INTERNAL_KEY)) {
            preselectedLocationValue = getIntent().getStringExtra(PRESELECTED_LOCATION_INTERNAL_KEY);
            Log.d("AddProductActivity", "Ricevuta location preselezionata: " + preselectedLocationValue);
        }
        setupStorageLocationSpinner();

        editTextShelfLifeAfterOpening = findViewById(R.id.editTextShelfLifeAfterOpening);
        editTextNote = findViewById(R.id.editTextNote);
        editTextStockTarget = findViewById(R.id.editTextStockTarget);
        buttonMarkAsOpened = findViewById(R.id.buttonMarkAsOpened);
        buttonMarkAsClosed = findViewById(R.id.buttonMarkAsClosed);
        textViewOpenedDate = findViewById(R.id.textViewOpenedDate);

        chipGroupEditPercentages = findViewById(R.id.chipGroupEditPercentages);
        chipEditPercent100 = findViewById(R.id.chipEditPercent100);
        chipEditPercent75 = findViewById(R.id.chipEditPercent75);
        chipEditPercent50 = findViewById(R.id.chipEditPercent50);
        chipEditPercent25 = findViewById(R.id.chipEditPercent25);

        if (chipGroupEditPercentages != null) {
            chipEditPercent100.setOnClickListener(v -> currentRemainingPercentage = 100);
            chipEditPercent75.setOnClickListener(v -> setPercentageAndAutoOpen(75));
            chipEditPercent50.setOnClickListener(v -> setPercentageAndAutoOpen(50));
            chipEditPercent25.setOnClickListener(v -> setPercentageAndAutoOpen(25));
        }

        chipGroupCategories = findViewById(R.id.chipGroupCategories);
        editTextNewCategory = findViewById(R.id.editTextNewCategory);
        Button buttonAddCategory = findViewById(R.id.buttonAddCategory);

        BarcodeScannerOptions options = new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                        Barcode.FORMAT_EAN_13,
                        Barcode.FORMAT_EAN_8,
                        Barcode.FORMAT_UPC_A,
                        Barcode.FORMAT_UPC_E,
                        Barcode.FORMAT_QR_CODE,
                        Barcode.FORMAT_CODE_128,
                        Barcode.FORMAT_CODE_39,
                        Barcode.FORMAT_CODABAR)
                .build();
        barcodeScanner = BarcodeScanning.getClient(options);
        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        pickImageForScannerLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        Log.d("AddProductActivity", "Immagine selezionata dalla galleria: " + uri.toString());
                        if (cameraProviderFuture != null) {
                            try {
                                cameraProviderFuture.get().unbindAll();
                            } catch (ExecutionException | InterruptedException e) {
                                Log.e("AddProductActivity", "Errore nel fermare la fotocamera", e);
                            }
                        }
                        if (previewViewScanner != null) {
                            previewViewScanner.setVisibility(GONE);
                        }
                        processImageForBoth(uri);
                    } else {
                        Log.d("AddProductActivity", "Selezione immagine annullata.");
                    }
                });

        // Picker galleria per immagine del prodotto
        pickProductImageLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        Uri copiedUri = copyImageToInternalStorage(uri);
                        if (copiedUri != null) {
                            onProductImageSelected(copiedUri);
                        } else {
                            Toast.makeText(this, getString(R.string.err_load_image), Toast.LENGTH_SHORT).show();
                        }
                    }
                });

        // Fotocamera per scattare una nuova foto del prodotto
        takeProductPhotoLauncher = registerForActivityResult(
                new ActivityResultContracts.TakePicture(),
                success -> {
                    if (success && currentPhotoPath != null) {
                        onProductImageSelected(Uri.fromFile(new File(currentPhotoPath)));
                    }
                });

        editTextBarcode.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                String barcode = Objects.requireNonNull(editTextBarcode.getText()).toString().trim();
                if (!barcode.isEmpty()) {
                    fetchProductDetailsFromApi(barcode);
                }
            }
        });
        buttonIncrementQuantityActivity.setOnClickListener(v -> {
            try {
                int currentQuantity = Integer.parseInt(editTextQuantity.getText().toString());
                currentQuantity++;
                editTextQuantity.setText(String.valueOf(currentQuantity));
            } catch (NumberFormatException e) {
                editTextQuantity.setText("1"); // In caso di errore o campo vuoto
            }
        });

        buttonDecrementQuantityActivity.setOnClickListener(v -> {
            try {
                int currentQuantity = Integer.parseInt(editTextQuantity.getText().toString());
                if (currentQuantity > 1) { // Impedisci che la quantità scenda sotto 1 (o 0 se preferisci)
                    currentQuantity--;
                    editTextQuantity.setText(String.valueOf(currentQuantity));
                }
            } catch (NumberFormatException e) {
                editTextQuantity.setText("1"); // In caso di errore o campo vuoto
            }
        });

        Intent intent = getIntent();
        if (intent != null && intent.hasExtra(EXTRA_PRODUCT_ID)) {
            isEditMode = true;
            currentProductId = intent.getIntExtra(EXTRA_PRODUCT_ID, -1);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setTitle(getString(R.string.edit_product));
            }
            buttonSaveAndAddAnotherExpiry.setVisibility(GONE);
            buttonSaveProduct.setText(getString(R.string.update_product));
            observeProductForEditMode();
            buttonScanGallery.setVisibility(GONE);
            buttonScanCamera.setVisibility(GONE);
            editTextBarcode.setVisibility(GONE);
        } else {
            isEditMode = false;
            if (getSupportActionBar() != null) {
                getSupportActionBar().setTitle(getString(R.string.add_product_title));
            }
            buttonSaveAndAddAnotherExpiry.setVisibility(View.VISIBLE);
            buttonSaveProduct.setText(getString(R.string.save_product_button));
            editTextQuantity.setText(DEFAULT_QUANTITY);
            editTextQuantity.setSelection(Objects.requireNonNull(editTextQuantity.getText()).length());

            String defaultExpiryDays = prefs.getString(eu.frigo.dispensa.ui.SettingsFragment.KEY_PREF_DEFAULT_EXPIRY_DAYS, "0");
            try {
                int days = Integer.parseInt(defaultExpiryDays);
                if (days > 0) {
                    calendar.add(Calendar.DAY_OF_YEAR, days);
                    updateLabel();
                }
            } catch (NumberFormatException e) {
                Log.e("AddProductActivity", "Errore conversione default expiry days: " + e.getMessage());
            }

            checkCameraPermissionAndStartScanner();
        }

        buttonAddCategory.setOnClickListener(v -> addNewCategoryTag());
        View btnSuggestExpiry = findViewById(R.id.buttonSuggestExpiryFromCategory);
        if (btnSuggestExpiry != null) {
            btnSuggestExpiry.setOnClickListener(v -> showCategoryShelfLifeSuggestion());
        }
        editTextNewCategory.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addNewCategoryTag();
                return true;
            }
            return false;
        });

        Log.d("AddProductActivity", editTextBarcode.getText() + " " + editTextQuantity.getText() + " "
                + editTextExpiryDate.getText() + " " + imageViewProduct.toString());
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
        }
        if (buttonMarkAsOpened != null) {
            buttonMarkAsOpened.setOnClickListener(v -> confirmAndMarkAsOpened(null));
        }
        editTextExpiryDate.setOnClickListener(v -> {
            KeyboardUtils.hideKeyboard(AddProductActivity.this);
            showDatePickerDialog();
        });
        buttonScanCamera.setOnClickListener(v -> checkCameraPermissionAndStartScanner());
        buttonScanGallery.setOnClickListener(v -> pickImageForScannerLauncher.launch("image/*"));

        // Pulsanti modifica immagine prodotto
        ImageButton buttonPickProductImageGallery = findViewById(R.id.buttonPickProductImageGallery);
        ImageButton buttonTakeProductPhoto = findViewById(R.id.buttonTakeProductPhoto);
        if (buttonPickProductImageGallery != null) {
            buttonPickProductImageGallery.setOnClickListener(v ->
                    pickProductImageLauncher.launch("image/*"));
        }
        if (buttonTakeProductPhoto != null) {
            buttonTakeProductPhoto.setOnClickListener(v -> {
                Uri uri = createProductPhotoUri();
                if (uri != null) {
                    productPhotoCaptureUri = uri;
                    takeProductPhotoLauncher.launch(uri);
                } else {
                    Toast.makeText(this, getString(R.string.err_create_photo_file), Toast.LENGTH_SHORT).show();
                }
            });
        }

        // Pulsante per ri-scansionare la data di scadenza se quella letta era errata
        if (buttonRescanExpiryDate != null) {
            buttonRescanExpiryDate.setOnClickListener(v -> {
                if (editTextExpiryDate.getText() != null && !editTextExpiryDate.getText().toString().isEmpty()) {
                    lastDiscardedExpiryDate = editTextExpiryDate.getText().toString().trim();
                }
                editTextExpiryDate.setText("");
                buttonRescanExpiryDate.setVisibility(GONE);
                isRescanning = true;
                if (nestedScrollView != null) {
                    nestedScrollView.smoothScrollTo(0, 0);
                }
                checkCameraPermissionAndStartScanner();
            });
        }
        String defaultShelfLife = prefs.getString(SettingsFragment.KEY_PREF_DEFAULT_SHELF_LIFE, "5");
        if (!defaultShelfLife.trim().isEmpty()) {
            editTextShelfLifeAfterOpening.setText(defaultShelfLife);
        }
        buttonMarkAsClosed.setOnClickListener(v -> {
            currentOpenedDate = 0L;
            currentRemainingPercentage = 100;
            if (chipEditPercent100 != null) chipEditPercent100.setChecked(true);
            updateOpenedDateUI(currentOpenedDate);
        });
        buttonSaveProduct.setOnClickListener(v -> saveOrUpdateProduct(false));
        buttonSaveAndAddAnotherExpiry.setOnClickListener(v -> saveOrUpdateProduct(true));
    }

    private void setPercentageAndAutoOpen(int percentage) {
        if (currentOpenedDate == null || currentOpenedDate <= 0L) {
            confirmAndMarkAsOpened(percentage);
        } else {
            currentRemainingPercentage = percentage;
        }
    }

    private void confirmAndMarkAsOpened(@androidx.annotation.Nullable Integer targetPercentage) {
        int previousPercentage = currentRemainingPercentage;
        String expiryStr = editTextExpiryDate != null && editTextExpiryDate.getText() != null
                ? editTextExpiryDate.getText().toString().trim() : "";
        Long originalExpiryMs = DateConverter.parseDisplayDateToTimestampMs(expiryStr);
        int shelfLifeDays = parseShelfLifeDaysInput();
        long now = System.currentTimeMillis();

        eu.frigo.dispensa.ui.OpenedExpiryHelper.confirmOrProceed(
                this,
                originalExpiryMs,
                now,
                shelfLifeDays,
                new eu.frigo.dispensa.ui.OpenedExpiryHelper.OnExpiryChoiceListener() {
                    @Override
                    public void onUseOriginalExpiry(long openedTimestampMs) {
                        if (targetPercentage != null) {
                            currentRemainingPercentage = targetPercentage;
                        }
                        currentOpenedDate = openedTimestampMs;
                        updateOpenedDateUI(currentOpenedDate);
                    }

                    @Override
                    public void onUseOpenedExpiry(long openedTimestampMs, long newExpiryTimestampMs) {
                        if (targetPercentage != null) {
                            currentRemainingPercentage = targetPercentage;
                        }
                        currentOpenedDate = openedTimestampMs;
                        if (editTextExpiryDate != null) {
                            editTextExpiryDate.setText(DateConverter.formatTimestampToDisplayDate(newExpiryTimestampMs));
                            editTextExpiryDate.setError(null);
                        }
                        updateOpenedDateUI(currentOpenedDate);
                    }

                    @Override
                    public void onCancel() {
                        if (targetPercentage != null) {
                            currentRemainingPercentage = previousPercentage;
                            restorePercentageChip(previousPercentage);
                        }
                    }
                });
    }

    private int parseShelfLifeDaysInput() {
        if (editTextShelfLifeAfterOpening == null || editTextShelfLifeAfterOpening.getText() == null) {
            return -1;
        }
        String raw = editTextShelfLifeAfterOpening.getText().toString().trim();
        if (raw.isEmpty()) {
            return -1;
        }
        try {
            int parsed = Integer.parseInt(raw);
            return parsed > 0 ? parsed : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void restorePercentageChip(int percentage) {
        if (chipGroupEditPercentages == null) return;
        if (percentage <= 25 && chipEditPercent25 != null) chipEditPercent25.setChecked(true);
        else if (percentage <= 50 && chipEditPercent50 != null) chipEditPercent50.setChecked(true);
        else if (percentage <= 75 && chipEditPercent75 != null) chipEditPercent75.setChecked(true);
        else if (chipEditPercent100 != null) chipEditPercent100.setChecked(true);
    }

    /**
     * Crea un file nella cartella predefinita product_images dell'app
     * e restituisce il relativo Uri tramite FileProvider.
     * Usato come destinazione per le foto scattate dalla fotocamera.
     */
    private Uri createProductPhotoUri() {
        try {
            File imagesDir = new File(getExternalFilesDir(null), "product_images");
            if (!imagesDir.exists() && !imagesDir.mkdirs()) {
                Log.e("AddProductActivity", "Impossibile creare la cartella product_images");
                return null;
            }
            String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
            File photoFile = new File(imagesDir, "product_" + timestamp + ".jpg");
            currentPhotoPath = photoFile.getAbsolutePath();
            return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", photoFile);
        } catch (Exception e) {
            Log.e("AddProductActivity", "Errore nella creazione del file foto", e);
            return null;
        }
    }

    /**
     * Copia l'immagine selezionata dalla galleria nello storage interno dell'app,
     * così da mantenere i permessi di lettura per le aperture future.
     */
    private Uri copyImageToInternalStorage(Uri uri) {
        try {
            File imagesDir = new File(getExternalFilesDir(null), "product_images");
            if (!imagesDir.exists() && !imagesDir.mkdirs()) {
                return null;
            }
            String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
            File destFile = new File(imagesDir, "product_" + timestamp + ".jpg");
            
            try (java.io.InputStream in = getContentResolver().openInputStream(uri);
                 java.io.OutputStream out = new java.io.FileOutputStream(destFile)) {
                if (in == null) return null;
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                }
            }
            return Uri.fromFile(destFile);
        } catch (Exception e) {
            Log.e("AddProductActivity", "Errore nella copia dell'immagine:", e);
            return null;
        }
    }

    /**
     * Callback comune per quando l'utente ha selezionato/scattato un'immagine
     * da usare come immagine del prodotto.
     * Aggiorna currentImageUrlFromApi e mostra l'immagine nell'ImageView.
     */
    private void showProductImageOptionsDialog() {
        CharSequence[] options;
        if (currentImageUrlFromApi != null && !currentImageUrlFromApi.trim().isEmpty()) {
            options = new CharSequence[] {
                    getString(R.string.take_product_photo),
                    getString(R.string.pick_product_image_gallery),
                    getString(R.string.delete)
            };
        } else {
            options = new CharSequence[] {
                    getString(R.string.take_product_photo),
                    getString(R.string.pick_product_image_gallery)
            };
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.hint_product_image)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        Uri uri = createProductPhotoUri();
                        if (uri != null) {
                            productPhotoCaptureUri = uri;
                            takeProductPhotoLauncher.launch(uri);
                        } else {
                            Toast.makeText(this, getString(R.string.err_create_photo_file), Toast.LENGTH_SHORT).show();
                        }
                    } else if (which == 1) {
                        pickProductImageLauncher.launch("image/*");
                    } else if (which == 2) {
                        currentImageUrlFromApi = null;
                        if (imageViewProduct != null) {
                            imageViewProduct.setImageResource(R.drawable.ic_placeholder_image);
                            imageViewProduct.setVisibility(View.VISIBLE);
                        }
                        Toast.makeText(this, getString(R.string.image_changed), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void onProductImageSelected(Uri uri) {
        currentImageUrlFromApi = uri.toString();
        imageViewProduct.setVisibility(View.VISIBLE);
        Glide.with(this)
                .load(uri)
                .placeholder(R.drawable.ic_placeholder_image)
                .error(R.drawable.ic_placeholder_image)
                .into(imageViewProduct);
        Toast.makeText(this, getString(R.string.image_changed), Toast.LENGTH_SHORT).show();
    }

    private void processImageForBoth(Uri imageUri) {
        try {
            InputImage image = InputImage.fromFilePath(this, imageUri);

            barcodeScanner.process(image)
                    .addOnSuccessListener(barcodes -> {
                        if (!barcodes.isEmpty()) {
                            for (Barcode barcode : barcodes) {
                                String rawValue = barcode.getRawValue();
                                Log.d("BarcodeScanner", "Codice a barre da immagine trovato: " + rawValue);
                                runOnUiThread(() -> {
                                    editTextBarcode.setText(rawValue);
                                    fetchProductDetailsFromApi(rawValue);
                                });
                                break;
                            }
                        } else {
                            Log.d("BarcodeScanner", "Nessun codice a barre trovato nell'immagine.");
                        }
                    })
                    .addOnFailureListener(
                            e -> Log.e("BarcodeScanner", "Errore nella scansione del codice a barre da immagine", e));

                textRecognizer.process(image)
                        .addOnSuccessListener(text -> {
                            String resultText = text.getText();
                            String parsedDate = eu.frigo.dispensa.util.ExpiryDateParser.parseExpiryDate(resultText);
                            if (parsedDate != null) {
                            runOnUiThread(() -> {
                                editTextExpiryDate.setText(parsedDate);
                                Long ts = eu.frigo.dispensa.util.DateConverter.parseDisplayDateToTimestampMs(parsedDate);
                                if (ts != null) calendar.setTimeInMillis(ts);
                                if (buttonRescanExpiryDate != null)
                                    buttonRescanExpiryDate.setVisibility(View.VISIBLE);
                                Toast.makeText(this, "Data trovata: " + parsedDate, Toast.LENGTH_SHORT).show();
                            });
                        }
                    })
                    .addOnFailureListener(e -> Log.e("TextScanner", "Errore nella scansione del testo da imageUri", e));

        } catch (IOException e) {
            Log.e("Scanner", "Errore nel creare InputImage da URI", e);
            Toast.makeText(this, getString(R.string.err_load_image), Toast.LENGTH_SHORT).show();
        }
    }



    private void updateOpenedDateUI(Long openedTimestamp) {
        if (buttonMarkAsOpened == null || textViewOpenedDate == null)
            return;

        if (openedTimestamp != null && openedTimestamp > 0) {
            textViewOpenedDate.setText(String.format(getString(R.string.open_date), formatDate(openedTimestamp)));
            textViewOpenedDate.setVisibility(View.VISIBLE);
            buttonMarkAsOpened.setVisibility(GONE);
            buttonMarkAsClosed.setVisibility(View.VISIBLE);
        } else {
            textViewOpenedDate.setVisibility(GONE);
            buttonMarkAsOpened.setVisibility(View.VISIBLE);
            buttonMarkAsClosed.setVisibility(GONE);
        }
    }

    private String formatDate(Long timestamp) {
        if (timestamp == null || timestamp <= 0)
            return getString(R.string.not_defined);
        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }

    private void setupStorageLocationSpinner() {
        List<String> locationDisplayNames = new ArrayList<>();
        locationSpinnerAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, locationDisplayNames);
        locationSpinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerStorageLocation.setAdapter(locationSpinnerAdapter);

        addProductViewModel.getAllSelectableLocations().observe(this, locations -> {
            if (locations != null && !locations.isEmpty()) {
                List<StorageLocation> orderedLocations = eu.frigo.dispensa.util.LocationFormatter.getOrderedHierarchically(locations);
                availableLocations.clear();
                availableLocations.addAll(orderedLocations);

                locationDisplayNames.clear();
                for (StorageLocation loc : orderedLocations) {
                    locationDisplayNames.add(eu.frigo.dispensa.util.LocationFormatter.getHierarchicalName(getApplicationContext(), loc, locations));
                }
                locationSpinnerAdapter.notifyDataSetChanged();

                String keyToSelect = null;
                if (preselectedLocationValue != null) {
                    keyToSelect = preselectedLocationValue;
                } else if (isEditMode && productBeingEdited != null && productBeingEdited.product != null) {
                    keyToSelect = productBeingEdited.product.getStorageLocation();
                }

                if (keyToSelect != null) {
                    selectSpinnerLocationByInternalKey(keyToSelect);
                } else if (!availableLocations.isEmpty()) {
                    spinnerStorageLocation.setSelection(0);
                    selectedStorageInternalKey = availableLocations.get(0).getInternalKey();
                    Log.d("AddProductActivity", "Spinner default su: " + availableLocations.get(0).getName());
                }

            } else {
                Log.w("AddProductActivity", "Nessuna location disponibile per lo spinner.");
                availableLocations.clear();
                locationDisplayNames.clear();
                locationSpinnerAdapter.notifyDataSetChanged();
            }
        });
        if (isEditMode && currentProductId != -1) {
            observeProductForEditMode();
        }
        spinnerStorageLocation.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < availableLocations.size()) {
                    StorageLocation selectedLoc = availableLocations.get(position);
                    selectedStorageInternalKey = selectedLoc.getInternalKey();
                    Log.d("AddProductActivity", "Location selezionata: " + selectedLoc.getName()
                            + " (Key: " + selectedStorageInternalKey + ")");
                    
                    String localizedName = eu.frigo.dispensa.util.LocationFormatter.getLocalizedName(AddProductActivity.this, selectedLoc);
                    updateToolbarTitle(localizedName);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                selectedStorageInternalKey = null;
            }
        });
    }

    private void updateToolbarTitle(String locationName) {
        if (getSupportActionBar() != null) {
            String baseTitle = isEditMode ? getString(R.string.edit_product) : getString(R.string.add_product_title);
            getSupportActionBar().setTitle(baseTitle + " - " + locationName);
        }
    }

    private void selectSpinnerLocationByInternalKey(String internalKey) {
        if (internalKey == null || availableLocations.isEmpty()) {
            return;
        }
        for (int i = 0; i < availableLocations.size(); i++) {
            if (internalKey.equals(availableLocations.get(i).getInternalKey())) {
                spinnerStorageLocation.setSelection(i);
                selectedStorageInternalKey = internalKey;
                Log.d("AddProductActivity",
                        "Spinner preselezionato (dinamicamente) su: " + availableLocations.get(i).getName());
                return;
            }
        }
        Log.w("AddProductActivity",
                "Valore di location (internalKey) '" + internalKey + "' non trovato nello spinner dinamico.");
    }

    private void observeProductForEditMode() {
        addProductViewModel.getProductById(currentProductId).observe(this, productWithDefs -> {
            if (productWithDefs != null && productWithDefs.product != null) {
                if (hasLoadedProductForEdit) {
                    return;
                }
                hasLoadedProductForEdit = true;
                productBeingEdited = productWithDefs;
                editTextProductName.setText(productBeingEdited.product.getProductName());
                editTextBarcode.setText(productBeingEdited.product.getBarcode());
                editTextQuantity.setText(String.valueOf(productBeingEdited.product.getQuantity()));

                currentImageUrlFromApi = productBeingEdited.product.getImageUrl();
                currentProductNameFromApi = productBeingEdited.product.getProductName(); // O quello che usi per l'API

                if (productBeingEdited.product.getExpiryDate() != null
                        && productBeingEdited.product.getExpiryDate() > 0) {
                    if (checkBoxNoExpiry != null) {
                        checkBoxNoExpiry.setChecked(false);
                    }
                    calendar.setTimeInMillis(productBeingEdited.product.getExpiryDate());
                    updateLabel();
                } else if (checkBoxNoExpiry != null) {
                    checkBoxNoExpiry.setChecked(true);
                }

                if (!eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsImageResolver.isImageMissing(currentImageUrlFromApi)) {
                    Glide.with(AddProductActivity.this)
                            .load(currentImageUrlFromApi)
                            .placeholder(R.drawable.ic_placeholder_image)
                            .error(R.drawable.ic_placeholder_image)
                            .into(imageViewProduct);
                } else {
                    imageViewProduct.setImageResource(R.drawable.ic_placeholder_image);
                    attemptReloadMissingImageInEditMode(productBeingEdited.product);
                }
                imageViewProduct.setVisibility(View.VISIBLE);

                currentOpenedDate = productBeingEdited.product.getOpenedDate();
                currentShelfLifeDays = productBeingEdited.product.getShelfLifeAfterOpeningDays();

                if (currentShelfLifeDays > 0) {
                    editTextShelfLifeAfterOpening.setText(String.valueOf(currentShelfLifeDays));
                } else {
                    editTextShelfLifeAfterOpening.setText("");
                }
                editTextNote.setText(productBeingEdited.product.getNote() != null ? productBeingEdited.product.getNote() : "");
                if (editTextStockTarget != null) {
                    addProductViewModel.getStockTargetForProductAsync(productBeingEdited.product, target -> runOnUiThread(() -> {
                        if (target != null && target.targetQuantity > 0) {
                            editTextStockTarget.setText(String.valueOf(target.targetQuantity));
                        } else {
                            editTextStockTarget.setText("");
                        }
                    }));
                }
                currentRemainingPercentage = productBeingEdited.product.getRemainingPercentage();
                if (chipGroupEditPercentages != null) {
                    if (currentRemainingPercentage <= 25) chipEditPercent25.setChecked(true);
                    else if (currentRemainingPercentage <= 50) chipEditPercent50.setChecked(true);
                    else if (currentRemainingPercentage <= 75) chipEditPercent75.setChecked(true);
                    else chipEditPercent100.setChecked(true);
                }
                updateOpenedDateUI(currentOpenedDate);

                if (productBeingEdited.categoryDefinitions != null) {
                    currentProductTagsSet.clear();
                    for (CategoryDefinition def : productBeingEdited.categoryDefinitions) {
                        currentProductTagsSet.add(def.tagName);
                    }
                    updateChipGroup();
                }

                if (!availableLocations.isEmpty() && productBeingEdited.product.getStorageLocation() != null) {
                    selectSpinnerLocationByInternalKey(productBeingEdited.product.getStorageLocation());
                }
            } else {
                productBeingEdited = null;
                Toast.makeText(this, getString(R.string.err_load_product), Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    private void attemptReloadMissingImageInEditMode(Product product) {
        if (hasAttemptedEditImageReload || product == null) {
            return;
        }
        hasAttemptedEditImageReload = true;
        eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsImageResolver.reloadSingleProductImageAsync(
                this,
                product.id,
                product.getBarcode(),
                product.getImageUrl(),
                localPath -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (!eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsImageResolver.isImageMissing(currentImageUrlFromApi)) {
                        return;
                    }
                    currentImageUrlFromApi = localPath;
                    if (productBeingEdited != null && productBeingEdited.product != null) {
                        productBeingEdited.product.setImageUrl(localPath);
                    }
                    Glide.with(AddProductActivity.this)
                            .load(localPath)
                            .placeholder(R.drawable.ic_placeholder_image)
                            .error(R.drawable.ic_placeholder_image)
                            .into(imageViewProduct);
                    imageViewProduct.setVisibility(View.VISIBLE);
                }
        );
    }

    private void updateChipGroup() {
        chipGroupCategories.removeAllViews();
        for (String tag : currentProductTagsSet) {
            Chip chip = new Chip(this);
            chip.setText(tag);
            chip.setCloseIconVisible(true);
            chip.setOnCloseIconClickListener(v -> {
                currentProductTagsSet.remove(tag);
                updateChipGroup();
            });
            chipGroupCategories.addView(chip);
        }
    }

    private void addNewCategoryTag() {
        CharSequence rawText = editTextNewCategory.getText();
        String newTag = CategoryTagHelper.normalizeTag(rawText != null ? rawText.toString() : null, this);
        if (newTag != null) {
            if (currentProductTagsSet.add(newTag)) {
                updateChipGroup();
            }
            editTextNewCategory.setText("");
        }
    }

    private void showCategoryShelfLifeSuggestion() {
        int pos = spinnerStorageLocation != null ? spinnerStorageLocation.getSelectedItemPosition() : -1;
        StorageLocation selectedLoc = (pos >= 0 && pos < availableLocations.size()) ? availableLocations.get(pos) : null;
        eu.frigo.dispensa.ui.CategoryShelfLifePickerDialog.show(this, selectedLoc, (category, days, suggestedExpiryMs) -> {
            if (category.tagName != null && currentProductTagsSet.add(category.tagName)) {
                updateChipGroup();
            }
            calendar.setTimeInMillis(suggestedExpiryMs);
            if (editTextExpiryDate != null) {
                editTextExpiryDate.setText(DateConverter.formatTimestampToDisplayDate(suggestedExpiryMs));
                editTextExpiryDate.setError(null);
            }
            Toast.makeText(this,
                    getString(R.string.category_suggest_applied_toast,
                            eu.frigo.dispensa.util.CategoryShelfLifeHelper.getLocalizedDisplayName(this, category),
                            eu.frigo.dispensa.util.CategoryShelfLifeHelper.formatShelfLifeShort(this, days)),
                    Toast.LENGTH_LONG).show();
        });
    }

    private void checkCameraPermissionAndStartScanner() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            isCameraPermissionGranted = true;
            startCamera();
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCamera() {
        if (!isCameraPermissionGranted) {
            Log.e("AddProductActivity", "Tentativo di avviare la fotocamera senza permesso.");
            return;
        }

        previewViewScanner.setVisibility(View.VISIBLE);

        cameraProviderFuture = ProcessCameraProvider.getInstance(this);
        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();
                bindPreviewAndAnalysis(cameraProvider);
            } catch (ExecutionException | InterruptedException e) {
                Toast.makeText(this, getString(R.string.err_camera), Toast.LENGTH_SHORT).show();
                Log.e("AddProductActivity", "Errore nell'avvio della fotocamera", e);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @SuppressLint("UnsafeOptInUsageError")
    private void bindPreviewAndAnalysis(@NonNull ProcessCameraProvider cameraProvider) {
        Preview preview = new Preview.Builder().build();
        CameraSelector cameraSelector = new CameraSelector.Builder()
                .requireLensFacing(CameraSelector.LENS_FACING_BACK)
                .build();

        preview.setSurfaceProvider(previewViewScanner.getSurfaceProvider());

        ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                .setTargetResolution(new Size(1280, 720))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build();

        imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
            Image mediaImage = imageProxy.getImage();
            if (mediaImage != null) {
                InputImage image = InputImage.fromMediaImage(mediaImage,
                        imageProxy.getImageInfo().getRotationDegrees());

                boolean needsBarcode = Objects.requireNonNull(editTextBarcode.getText()).toString().trim().isEmpty();
                boolean needsExpiry = Objects.requireNonNull(editTextExpiryDate.getText()).toString().trim().isEmpty();

                com.google.android.gms.tasks.Task<?> barcodeTask = null;
                com.google.android.gms.tasks.Task<?> textTask = null;

                if (needsBarcode) {
                    barcodeTask = barcodeScanner.process(image)
                            .addOnSuccessListener(barcodes -> {
                                if (!barcodes.isEmpty()) {
                                    for (Barcode barcode : barcodes) {
                                        String rawValue = barcode.getRawValue();
                                        Log.d("BarcodeScanner", "Codice a barre trovato: " + rawValue);
                                        runOnUiThread(() -> {
                                            editTextBarcode.setText(rawValue);
                                            fetchProductDetailsFromApi(rawValue);
                                        });
                                        return;
                                    }
                                }
                            })
                            .addOnFailureListener(e -> Log.e("BarcodeScanner", "Errore", e));
                } else {
                    barcodeTask = com.google.android.gms.tasks.Tasks.forResult(null);
                }

                if (needsExpiry) {
                    textTask = textRecognizer.process(image)
                            .addOnSuccessListener(text -> {
                                String resultText = text.getText();
                                String parsedDate = isRescanning
                                        ? eu.frigo.dispensa.util.ExpiryDateParser.parseExpiryDateFullOnly(resultText)
                                        : eu.frigo.dispensa.util.ExpiryDateParser.parseExpiryDate(resultText);
                                if (parsedDate != null && !parsedDate.equals(lastDiscardedExpiryDate)) {
                                    lastDiscardedExpiryDate = null;
                                    isRescanning = false;
                                    runOnUiThread(() -> {
                                        if (checkBoxNoExpiry != null && checkBoxNoExpiry.isChecked()) {
                                            return;
                                        }
                                        editTextExpiryDate.setText(parsedDate);
                                        // Aggiorna il calendar con la data letta dall'OCR
                                        Long ts = eu.frigo.dispensa.util.DateConverter.parseDisplayDateToTimestampMs(parsedDate);
                                        if (ts != null) {
                                            calendar.setTimeInMillis(ts);
                                        }
                                        if (buttonRescanExpiryDate != null)
                                            buttonRescanExpiryDate.setVisibility(View.VISIBLE);
                                        Toast.makeText(AddProductActivity.this, "Data trovata: " + parsedDate,
                                                Toast.LENGTH_SHORT).show();
                                    });
                                }
                            })
                            .addOnFailureListener(e -> Log.e("TextScanner", "Errore", e));
                } else {
                    textTask = com.google.android.gms.tasks.Tasks.forResult(null);
                }

                com.google.android.gms.tasks.Tasks.whenAllComplete(barcodeTask, textTask)
                        .addOnCompleteListener(task -> {
                            imageProxy.close();

                            runOnUiThread(() -> {
                                boolean hasBarcodeNow = !Objects.requireNonNull(editTextBarcode.getText()).toString()
                                        .trim().isEmpty();
                                boolean hasExpiryNow = !Objects.requireNonNull(editTextExpiryDate.getText()).toString()
                                        .trim().isEmpty();
                                if (hasBarcodeNow && hasExpiryNow) {
                                    stopCamera(cameraProvider);
                                }
                            });
                        });
            } else {
                imageProxy.close();
            }
        });

        previewViewScanner.setVisibility(View.VISIBLE);

        try {
            cameraProvider.unbindAll();
            cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageAnalysis);
        } catch (Exception exc) {
            Log.e("AddProductActivity", "Use case binding fallito", exc);
        }
    }

    private void fetchProductDetailsFromApi(String barcode) {
        if (barcode == null || barcode.trim().isEmpty()) {
            Toast.makeText(this, getString(R.string.err_barcode), Toast.LENGTH_SHORT).show();
            return;
        }
        if (eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator.isSynthetic(barcode)) {
            Log.d("OpenFoodFacts", "Skipping Open Food Facts lookup for synthetic barcode: " + barcode);
            return;
        }
        if (!OpenFoodFactsRetrofitClient.canFetchFromApi(getApplicationContext(), barcode)) {
            return;
        }

        Log.d("OpenFoodFacts", "Fetching details for barcode: " + barcode);
        Toast.makeText(this, getString(R.string.notify_load_product), Toast.LENGTH_SHORT).show();

        eu.frigo.dispensa.data.AppDatabase.databaseWriteExecutor.execute(() -> {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
            int cacheLimit = 100;
            int ttlDays = 30;
            try {
                cacheLimit = Integer.parseInt(prefs.getString(SettingsFragment.KEY_OFF_CACHE_LIMIT, "100"));
                ttlDays = Integer.parseInt(prefs.getString(SettingsFragment.KEY_OFF_CACHE_TTL_DAYS, "30"));
            } catch (NumberFormatException ignored) {}
            long ttlMs = ttlDays * 24L * 60L * 60L * 1000L;

            eu.frigo.dispensa.data.AppDatabase db = eu.frigo.dispensa.data.AppDatabase.getDatabase(getApplicationContext());
            eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheEntity cached = db.openFoodFactCacheDao().getCacheByBarcode(barcode);

            if (cached != null && (System.currentTimeMillis() - cached.timestampMs) < ttlMs) {
                runOnUiThread(() -> {
                    currentProductNameFromApi = cached.productName;
                    if (cached.productName != null && !cached.productName.trim().isEmpty()) {
                        editTextProductName.setText(cached.productName);
                    } else {
                        editTextProductName.setText(getString(R.string.not_find));
                    }
                    currentImageUrlFromApi = cached.imageLocalPath;
                    if (cached.imageLocalPath != null && !cached.imageLocalPath.trim().isEmpty()
                            && eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheManager.isFileExisting(cached.imageLocalPath)) {
                        Glide.with(AddProductActivity.this)
                                .load(cached.imageLocalPath)
                                .placeholder(R.drawable.ic_placeholder_image)
                                .error(R.drawable.ic_placeholder_image)
                                .into(imageViewProduct);
                    } else {
                        imageViewProduct.setImageResource(R.drawable.ic_placeholder_image);
                    }
                    imageViewProduct.setVisibility(View.VISIBLE);
                    if (cached.categoriesTags != null && !cached.categoriesTags.trim().isEmpty()) {
                        currentProductTagsSet.clear();
                        currentProductTagsSet.addAll(java.util.Arrays.asList(cached.categoriesTags.split(",")));
                    }
                    updateChipGroup();
                    Toast.makeText(AddProductActivity.this, getString(R.string.notify_loaded_from_cache), Toast.LENGTH_SHORT).show();
                });
            } else {
                runOnUiThread(() -> {
                    if (activeOpenFactsLookup != null) {
                        activeOpenFactsLookup.cancel();
                    }
                    String fieldsToFetch = OpenFoodFactsRetrofitClient.getLocalizedFieldsToFetch();
                    activeOpenFactsLookup = OpenFoodFactsRetrofitClient.fetchProductWithFallback(
                            getApplicationContext(),
                            barcode,
                            fieldsToFetch,
                            lookup -> {
                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }
                                if (lookup.status == OpenFoodFactsRetrofitClient.LookupStatus.DISABLED_OR_INVALID) {
                                    return;
                                }
                                if (lookup.status == OpenFoodFactsRetrofitClient.LookupStatus.TRANSIENT_ERROR) {
                                    runOnUiThread(() -> {
                                        if (lookup.httpCode == 404) {
                                            Toast.makeText(AddProductActivity.this, getString(R.string.product_not_found_open_facts), Toast.LENGTH_LONG).show();
                                        } else if (lookup.httpCode > 0) {
                                            Toast.makeText(AddProductActivity.this, "Errore nel caricare i dati: " + lookup.httpCode, Toast.LENGTH_LONG).show();
                                        } else {
                                            Toast.makeText(AddProductActivity.this, getString(R.string.err_network), Toast.LENGTH_LONG).show();
                                        }
                                        clearProductApiFieldsAndData();
                                    });
                                    return;
                                }
                                if (!lookup.isFound() || lookup.product == null) {
                                    runOnUiThread(() -> {
                                        Toast.makeText(AddProductActivity.this, getString(R.string.product_not_found_open_facts), Toast.LENGTH_LONG).show();
                                        clearProductApiFieldsAndData();
                                    });
                                    return;
                                }

                                OpenFoodFactsProductResponse.ProductData productData = lookup.product;
                                final String finalProductName = productData.getLocalizedProductName();
                                final boolean suggestNoExpiry = lookup.isNonFoodSource();

                                String imageUrl = productData.getImageFrontUrl();
                                if (imageUrl == null || imageUrl.trim().isEmpty()) {
                                    imageUrl = productData.getImageUrl();
                                }
                                final String finalImageUrl = imageUrl;

                                List<String> fetchedCategories = productData.getCategoriesTags();
                                final String tagsToSave = fetchedCategories != null ? String.join(",", fetchedCategories) : "";

                                eu.frigo.dispensa.data.AppDatabase.databaseWriteExecutor.execute(() -> {
                                    String localPath = eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheManager.downloadAndSaveImage(getApplicationContext(), finalImageUrl, barcode);

                                    eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheEntity newCache = new eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheEntity(
                                            barcode, finalProductName, localPath, tagsToSave, System.currentTimeMillis()
                                    );
                                    db.openFoodFactCacheDao().insertCache(newCache);

                                    try {
                                        int limit = Integer.parseInt(PreferenceManager.getDefaultSharedPreferences(getApplicationContext()).getString(SettingsFragment.KEY_OFF_CACHE_LIMIT, "100"));
                                        long ttl = Integer.parseInt(PreferenceManager.getDefaultSharedPreferences(getApplicationContext()).getString(SettingsFragment.KEY_OFF_CACHE_TTL_DAYS, "30")) * 24L * 60L * 60L * 1000L;
                                        eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheManager.cleanExpiredAndOverflow(getApplicationContext(), db, limit, ttl);
                                    } catch (Exception ignored) {}

                                    runOnUiThread(() -> {
                                        currentProductNameFromApi = finalProductName;
                                        if (finalProductName != null && !finalProductName.trim().isEmpty()) {
                                            editTextProductName.setText(finalProductName);
                                        } else {
                                            editTextProductName.setText(getString(R.string.not_find));
                                        }

                                        currentImageUrlFromApi = localPath;
                                        if (localPath != null && !localPath.trim().isEmpty()) {
                                            Glide.with(AddProductActivity.this)
                                                    .load(localPath)
                                                    .placeholder(R.drawable.ic_placeholder_image)
                                                    .error(R.drawable.ic_placeholder_image)
                                                    .into(imageViewProduct);
                                        } else {
                                            imageViewProduct.setImageResource(R.drawable.ic_placeholder_image);
                                        }
                                        imageViewProduct.setVisibility(View.VISIBLE);

                                        if (fetchedCategories != null && !fetchedCategories.isEmpty()) {
                                            currentProductTagsSet.clear();
                                            currentProductTagsSet.addAll(fetchedCategories);
                                        }
                                        updateChipGroup();
                                        if (suggestNoExpiry && checkBoxNoExpiry != null && !isEditMode) {
                                            String existingDate = editTextExpiryDate.getText() != null
                                                    ? editTextExpiryDate.getText().toString().trim() : "";
                                            if (existingDate.isEmpty()) {
                                                checkBoxNoExpiry.setChecked(true);
                                            }
                                        }
                                        Toast.makeText(AddProductActivity.this, getString(R.string.notify_loaded_product), Toast.LENGTH_SHORT).show();
                                    });
                                });
                            }
                    );
                });
            }
        });
    }

    private void applyNoExpiryState(boolean noExpiry) {
        if (editTextExpiryDate != null) {
            if (noExpiry) {
                editTextExpiryDate.setText("");
                editTextExpiryDate.setError(null);
            }
            editTextExpiryDate.setEnabled(!noExpiry);
            editTextExpiryDate.setAlpha(noExpiry ? 0.5f : 1.0f);
        }
        if (buttonRescanExpiryDate != null) {
            if (noExpiry) {
                buttonRescanExpiryDate.setVisibility(GONE);
            }
            buttonRescanExpiryDate.setEnabled(!noExpiry);
        }
    }

    private void clearProductApiFieldsAndData() {
        editTextProductName.setText("");
        if (imageViewProduct != null) {
            imageViewProduct.setImageResource(R.drawable.ic_placeholder_image);
            imageViewProduct.setVisibility(View.VISIBLE);
        }
        currentProductNameFromApi = null;
        currentImageUrlFromApi = null;
    }

    private void stopCamera(ProcessCameraProvider cameraProvider) {
        if (cameraProvider != null) {
            cameraProvider.unbindAll();
        }
        if (previewViewScanner != null) {
            previewViewScanner.setVisibility(GONE);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (activeOpenFactsLookup != null) {
            activeOpenFactsLookup.cancel();
            activeOpenFactsLookup = null;
        }
        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }
        if (barcodeScanner != null) {
            barcodeScanner.close();
        }
    }

    private void saveOrUpdateProduct(boolean addAnotherExpiry) {
        String barcode = editTextBarcode.getText() != null ? editTextBarcode.getText().toString().trim() : "";
        String name = editTextProductName.getText() != null ? editTextProductName.getText().toString().trim() : "";
        String quantityStr = editTextQuantity.getText() != null ? editTextQuantity.getText().toString().trim() : "";
        String expiryDate = editTextExpiryDate.getText() != null ? editTextExpiryDate.getText().toString().trim() : "";
        String shelfLifeStr = editTextShelfLifeAfterOpening.getText() != null
                ? editTextShelfLifeAfterOpening.getText().toString().trim()
                : "";
        int shelfLifeDays = -1;
        if (!shelfLifeStr.isEmpty()) {
            try {
                shelfLifeDays = Integer.parseInt(shelfLifeStr);
                if (shelfLifeDays < 0)
                    shelfLifeDays = -1;
            } catch (NumberFormatException e) {
                editTextShelfLifeAfterOpening.setError(getString(R.string.err_days));
                editTextShelfLifeAfterOpening.requestFocus();
                return;
            }
        }
        if (selectedStorageInternalKey == null || selectedStorageInternalKey.isEmpty()) {
            Toast.makeText(this, getString(R.string.err_location_select), Toast.LENGTH_SHORT).show();
            return;
        }
        if (barcode.isEmpty() && !isEditMode) {
            if (name.isEmpty()) {
                editTextProductName.setError(getString(R.string.product_name_mandatory));
                editTextProductName.requestFocus();
                return;
            }
            barcode = "dsp-" + System.currentTimeMillis();
            editTextBarcode.setText(barcode);
        }
        if (quantityStr.isEmpty()) {
            editTextQuantity.setError(getString(R.string.quantity_mandatory));
            editTextQuantity.requestFocus();
            return;
        }
        int quantity;
        try {
            quantity = Integer.parseInt(quantityStr);
            if (quantity <= 0) {
                editTextQuantity.setError(getString(R.string.err_quantity_zero));
                editTextQuantity.requestFocus();
                return;
            }
        } catch (NumberFormatException e) {
            editTextQuantity.setError(getString(R.string.err_quantity_valid));
            editTextQuantity.requestFocus();
            return;
        }
        boolean noExpiry = checkBoxNoExpiry != null && checkBoxNoExpiry.isChecked();
        if (!noExpiry && expiryDate.isEmpty()) {
            editTextExpiryDate.setError(getString(R.string.expiry_date_mandatory));
            Toast.makeText(this, getString(R.string.expiry_date_mandatory), Toast.LENGTH_SHORT).show();
            return;
        }
        if (name.isEmpty()) {
            if (currentProductNameFromApi != null && !currentProductNameFromApi.isEmpty()) {
                name = currentProductNameFromApi;
            } else {
                name = barcode;
            }
        }
        Long expiryTimestamp = noExpiry ? null : DateConverter.parseDisplayDateToTimestampMs(expiryDate);
        Product product = new Product(barcode, quantity, expiryTimestamp, name,
                currentImageUrlFromApi, selectedStorageInternalKey, currentOpenedDate, shelfLifeDays);
        product.setRemainingPercentage(currentRemainingPercentage);
        if (currentRemainingPercentage < 100 && (currentOpenedDate == null || currentOpenedDate <= 0L)) {
            currentOpenedDate = System.currentTimeMillis();
            product.setOpenedDate(currentOpenedDate);
        }
        String note = editTextNote.getText() != null ? editTextNote.getText().toString().trim() : null;
        if (note != null && note.isEmpty()) {
            note = null;
        }
        product.setNote(note);
        Log.d("AddProductActivity", "Salvataggio prodotto: " + product.toString());
        List<String> tagsToSave = new ArrayList<>(currentProductTagsSet);
        if (isEditMode) {
            product.setId(currentProductId);
            if (productBeingEdited != null && productBeingEdited.product != null) {
                if (productBeingEdited.product.syncUuid != null && !productBeingEdited.product.syncUuid.trim().isEmpty()) {
                    product.syncUuid = productBeingEdited.product.syncUuid;
                }
                if (productBeingEdited.product.dispensaId > 0) {
                    product.dispensaId = productBeingEdited.product.dispensaId;
                }
            }
            addProductViewModel.update(product, tagsToSave);
        } else {
            addProductViewModel.insert(product, tagsToSave);
        }

        if (editTextStockTarget != null) {
            String targetRaw = editTextStockTarget.getText() != null
                    ? editTextStockTarget.getText().toString().trim() : "";
            int targetQty = 0;
            if (!targetRaw.isEmpty()) {
                try {
                    targetQty = Math.max(0, Integer.parseInt(targetRaw));
                } catch (NumberFormatException ignored) {
                    targetQty = 0;
                }
            }
            if (isEditMode || targetQty > 0) {
                addProductViewModel.setOrClearStockTarget(product, targetQty);
            }
        }

        savedBatchesCount++;
        lastSavedProductName = name;

        if (addAnotherExpiry) {
            View rootLayout = findViewById(R.id.add_product_root_layout);
            if (rootLayout != null) {
                Snackbar.make(rootLayout, getString(R.string.batch_saved_snackbar, savedBatchesCount, name), Snackbar.LENGTH_LONG).show();
            }
            editTextQuantity.setText(DEFAULT_QUANTITY);
            editTextQuantity.setError(null);
            currentRemainingPercentage = 100;
            if (chipEditPercent100 != null) chipEditPercent100.setChecked(true);
            currentOpenedDate = 0L;
            updateOpenedDateUI(currentOpenedDate);
            editTextExpiryDate.setText("");
            editTextExpiryDate.setError(null);
            buttonRescanExpiryDate.setVisibility(GONE);
            lastDiscardedExpiryDate = expiryDate;
            new Handler(Looper.getMainLooper()).postDelayed(() -> lastDiscardedExpiryDate = null, 2500);
            isRescanning = false;
            if (nestedScrollView != null) {
                nestedScrollView.smoothScrollTo(0, 0);
            }
            checkCameraPermissionAndStartScanner();
        } else {
            clearProductApiFieldsAndData();
            Intent resultIntent = new Intent();
            resultIntent.putExtra(NEW_PRODUCT_NAME, name);
            resultIntent.putExtra(NEW_PRODUCT_EDIT, isEditMode);
            setResult(RESULT_OK, resultIntent);
            finish();
        }
    }

    private void showDatePickerDialog() {
        DatePickerDialog.OnDateSetListener dateSetListener = (view, year, monthOfYear, dayOfMonth) -> {
            calendar.set(Calendar.YEAR, year);
            calendar.set(Calendar.MONTH, monthOfYear);
            calendar.set(Calendar.DAY_OF_MONTH, dayOfMonth);
            updateLabel();
        };

        new DatePickerDialog(AddProductActivity.this, dateSetListener,
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH))
                .show();
    }

    private void updateLabel() {
        editTextExpiryDate.setText(DateConverter.formatTimestampToDisplayDate(calendar.getTimeInMillis()));
    }

    @Override
    public boolean onSupportNavigateUp() {
        if (savedBatchesCount > 0) {
            Intent resultIntent = new Intent();
            resultIntent.putExtra(NEW_PRODUCT_NAME, lastSavedProductName);
            resultIntent.putExtra(NEW_PRODUCT_EDIT, false);
            setResult(RESULT_OK, resultIntent);
        }
        finish();
        return true;
    }

}