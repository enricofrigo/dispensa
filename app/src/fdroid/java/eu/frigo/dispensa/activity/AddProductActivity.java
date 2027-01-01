package eu.frigo.dispensa.activity;

import static android.view.View.GONE;

import android.Manifest;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.PreferenceManager;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.zxing.InvertedLuminanceSource;
import com.journeyapps.barcodescanner.BarcodeCallback;
import com.journeyapps.barcodescanner.BarcodeResult;
import com.journeyapps.barcodescanner.DecoratedBarcodeView;
import com.journeyapps.barcodescanner.DefaultDecoderFactory;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsApiService;
import eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsRetrofitClient;
import eu.frigo.dispensa.network.openfoodfacts.model.OpenFoodFactsProductResponse;
import eu.frigo.dispensa.ui.SettingsFragment;
import eu.frigo.dispensa.util.CategoryTagHelper;
import eu.frigo.dispensa.util.KeyboardUtils;
import eu.frigo.dispensa.viewmodel.AddProductViewModel;
import eu.frigo.dispensa.util.DateConverter;
import retrofit2.Callback;
import retrofit2.Response;

public class AddProductActivity extends AppCompatActivity {

    private Spinner spinnerStorageLocation;
    private TextInputEditText editTextBarcode;
    private TextInputEditText editTextQuantity;

    private static final String DEFAULT_QUANTITY = "1";
    private TextInputEditText editTextExpiryDate;
    private AddProductViewModel addProductViewModel;
    private int currentProductId = -1;
    private android.widget.CheckBox checkBoxNoExpiry;
    private OpenFoodFactsRetrofitClient.CancellableLookup activeOpenFactsLookup;
    private boolean isEditMode = false;
    private boolean hasLoadedProductForEdit = false;
    private boolean hasAttemptedEditImageReload = false;

    // ZXing embedded
    private DecoratedBarcodeView barcodeView;
    private boolean isCameraPermissionGranted;
    private boolean isScanning = false;

    private TextInputEditText editTextProductName;
    private ImageView imageViewProduct;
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
    private int savedBatchesCount = 0;
    private String lastSavedProductName = "";

    public static final String EXTRA_PRODUCT_ID = "PRODUCT_ID";
    public static final String EXTRA_PRODUCT_NAME = "PRODUCT_NAME";
    public static final String EXTRA_PRODUCT_IMAGE = "PRODUCT_IMAGE";
    public static final String EXTRA_PRODUCT_QUANTITY = "PRODUCT_QUANTITY";
    public static final String EXTRA_PRODUCT_EXPIRY_DATE = "PRODUCT_EXPIRY_DATE";
    public static final String EXTRA_PRODUCT_BARCODE = "PRODUCT_BARCODE";
    public static final String NEW_PRODUCT_NAME = "NEW_PRODUCT_NAME";
    public static final String NEW_PRODUCT_EDIT = "NEW_PRODUCT_EDIT";
    public static final String PRESELECTED_LOCATION_INTERNAL_KEY = "PRESELECTED_LOCATION_INTERNAL_KEY";

    private ActivityResultLauncher<String> pickImageForBarcodeLauncher;

    /** URI del file temporaneo per la foto del prodotto scattata con la fotocamera */
    private Uri productPhotoCaptureUri;
    private String currentPhotoPath; // <-- Per salvare il path assoluto

    /** Picker galleria per l'immagine del prodotto */
    private ActivityResultLauncher<String> pickProductImageLauncher;

    /** Fotocamera per scattare una nuova foto del prodotto */
    private ActivityResultLauncher<Uri> takeProductPhotoLauncher;

    private final ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    isCameraPermissionGranted = true;
                    Toast.makeText(this, getString(R.string.camera_permission_accepted), Toast.LENGTH_SHORT).show();
                    startCamera();
                } else {
                    isCameraPermissionGranted = false;
                    Toast.makeText(this, getString(R.string.camera_permission_denied), Toast.LENGTH_LONG).show();
                }
            });

    private final BarcodeCallback barcodeCallback = new BarcodeCallback() {
        @Override
        public void barcodeResult(BarcodeResult result) {
            if (result != null && result.getText() != null && !result.getText().isEmpty() && isScanning) {
                String barcode = result.getText();

                if (isValidProductBarcode(barcode)) {
                    isScanning = false;
                    Log.d("BarcodeScanner",
                            "Codice a barre trovato: " + barcode +
                                    " (Formato: " + result.getBarcodeFormat() + ")");

                    runOnUiThread(() -> {
                        editTextBarcode.setText(barcode);
                        stopCamera();
                        fetchProductDetailsFromApi(barcode);
                    });
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_add_product);

        View rootLayout = findViewById(R.id.add_product_root_layout);
        View nestedScrollView = findViewById(R.id.add_product_nested_scroll);
        final View bottomActionsLayout = findViewById(R.id.layout_bottom_actions);
        final MaterialButton buttonSaveProduct = findViewById(R.id.buttonSaveProduct);
        final MaterialButton buttonSaveAndAddAnotherExpiry = findViewById(R.id.buttonSaveAndAddAnotherExpiry);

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
                                + (int) (88 * getResources().getDisplayMetrics().density)
                );
            }

            if (bottomActionsLayout != null) {
                ViewGroup.MarginLayoutParams lp =
                        (ViewGroup.MarginLayoutParams) bottomActionsLayout.getLayoutParams();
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

        initializeZXingReader();  // reader per galleria

        addProductViewModel = new ViewModelProvider(this).get(AddProductViewModel.class);
        Toolbar toolbarAddProduct = findViewById(R.id.toolbar_add_product);
        if (toolbarAddProduct != null) {
            setSupportActionBar(toolbarAddProduct);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
                getSupportActionBar().setTitle(getString(R.string.add_product));
            }
        }

        boolean openFoodFactsApiEnabled =
                OpenFoodFactsRetrofitClient.isOpenFoodFactsApiEnabled(this);
        if (!openFoodFactsApiEnabled) {
            showOpenFoodFactsBanner();
        }

        editTextBarcode = findViewById(R.id.editTextBarcode);
        ImageButton buttonScanBarcodeCamera = findViewById(R.id.buttonScanBarcodeCamera);
        ImageButton buttonScanBarcodeGallery = findViewById(R.id.buttonScanBarcodeGallery);
        editTextQuantity = findViewById(R.id.editTextQuantity);
        ImageButton buttonDecrementQuantityActivity = findViewById(R.id.buttonDecrementQuantityActivity);
        ImageButton buttonIncrementQuantityActivity = findViewById(R.id.buttonIncrementQuantityActivity);
        editTextExpiryDate = findViewById(R.id.editTextExpiryDate);
        checkBoxNoExpiry = findViewById(R.id.checkBoxNoExpiry);
        if (checkBoxNoExpiry != null) {
            checkBoxNoExpiry.setOnCheckedChangeListener((buttonView, isChecked) -> applyNoExpiryState(isChecked));
        }
        barcodeView = findViewById(R.id.previewViewBarcode);
        editTextProductName = findViewById(R.id.editTextProductName);
        imageViewProduct = findViewById(R.id.imageViewProduct);
        if (imageViewProduct != null) {
            imageViewProduct.setImageResource(R.drawable.ic_placeholder_image);
            imageViewProduct.setVisibility(View.VISIBLE);
            imageViewProduct.setOnClickListener(v -> showProductImageOptionsDialog());
        }
        spinnerStorageLocation = findViewById(R.id.spinnerStorageLocation);

        if (getIntent().hasExtra(PRESELECTED_LOCATION_INTERNAL_KEY)) {
            preselectedLocationValue = getIntent().getStringExtra(PRESELECTED_LOCATION_INTERNAL_KEY);
            Log.d("AddProductActivity",
                    "Ricevuta location preselezionata: " + preselectedLocationValue);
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

        // ZXing embedded per codici a barre
        List<BarcodeFormat> formats = Arrays.asList(
                BarcodeFormat.EAN_13,
                BarcodeFormat.EAN_8,
                BarcodeFormat.UPC_A,
                BarcodeFormat.UPC_E,
                BarcodeFormat.CODE_128,
                BarcodeFormat.CODE_39
        );
        barcodeView.getBarcodeView().setDecoderFactory(new DefaultDecoderFactory(formats));
        barcodeView.setStatusText(getString(R.string.add_product_camera_preview_hint));

        pickImageForBarcodeLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        Log.d("BarcodeScan",
                                "Immagine selezionata dalla galleria per barcode: " + uri);
                        stopCamera();
                        processImageForBarcode(uri);
                    } else {
                        Log.d("BarcodeScan",
                                "Selezione immagine per barcode annullata.");
                    }
                }
        );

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
                int currentQuantity = Integer.parseInt(Objects.requireNonNull(editTextQuantity.getText()).toString());
                currentQuantity++;
                editTextQuantity.setText(String.valueOf(currentQuantity));
            } catch (NumberFormatException e) {
                editTextQuantity.setText("1");
            }
        });

        buttonDecrementQuantityActivity.setOnClickListener(v -> {
            try {
                int currentQuantity = Integer.parseInt(Objects.requireNonNull(editTextQuantity.getText()).toString());
                if (currentQuantity > 1) {
                    currentQuantity--;
                    editTextQuantity.setText(String.valueOf(currentQuantity));
                }
            } catch (NumberFormatException e) {
                editTextQuantity.setText("1");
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
            buttonScanBarcodeGallery.setVisibility(GONE);
            buttonScanBarcodeCamera.setVisibility(GONE);
            editTextBarcode.setVisibility(GONE);
            barcodeView.setVisibility(GONE);
        } else {
            isEditMode = false;
            if (getSupportActionBar() != null) {
                getSupportActionBar().setTitle(getString(R.string.add_product_title));
            }
            buttonSaveAndAddAnotherExpiry.setVisibility(View.VISIBLE);
            buttonSaveProduct.setText(getString(R.string.save_product_button));
            editTextQuantity.setText(DEFAULT_QUANTITY);
            editTextQuantity.setSelection(Objects.requireNonNull(editTextQuantity.getText()).length());

            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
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

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        String defaultShelfLife = prefs.getString(SettingsFragment.KEY_PREF_DEFAULT_SHELF_LIFE, "5");
        if (!defaultShelfLife.trim().isEmpty()) {
            editTextShelfLifeAfterOpening.setText(defaultShelfLife);
        }

        buttonScanBarcodeCamera.setOnClickListener(v -> {
            isScanning = true;
            checkCameraPermissionAndStartScanner();
        });

        buttonScanBarcodeGallery.setOnClickListener(v -> pickImageForBarcodeLauncher.launch("image/*"));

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
                    takeProductPhotoLauncher.launch(uri);
                } else {
                    Toast.makeText(this, getString(R.string.err_create_photo_file), Toast.LENGTH_SHORT).show();
                }
            });
        }

        buttonMarkAsClosed.setOnClickListener(v -> {
            currentOpenedDate = 0L;
            currentRemainingPercentage = 100;
            if (chipEditPercent100 != null) chipEditPercent100.setChecked(true);
            updateOpenedDateUI(currentOpenedDate);
        });

        buttonSaveProduct.setOnClickListener(v -> saveOrUpdateProduct(false));
        buttonSaveAndAddAnotherExpiry.setOnClickListener(v -> saveOrUpdateProduct(true));

        if (!openFoodFactsApiEnabled) {
            // Se OFF è disabilitato, ha senso nascondere anche lo scanner
            buttonScanBarcodeCamera.setVisibility(GONE);
            buttonScanBarcodeGallery.setVisibility(GONE);
            barcodeView.setVisibility(GONE);
        }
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

    private void showOpenFoodFactsBanner() {
        View banner = findViewById(R.id.banner_open_food_facts);
        Button btnEnableOFF = banner.findViewById(R.id.button_enable_off);
        banner.setVisibility(View.VISIBLE);
        btnEnableOFF.setOnClickListener(v -> {
            Intent intent = new Intent(this, SettingsActivity.class);
            intent.putExtra("openFoodFactsSection", true);
            startActivity(intent);
        });
    }

    private void initializeZXingReader() {
        // ZXing reader per immagini dalla galleria
        MultiFormatReader multiFormatReader = new MultiFormatReader();
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);

        List<BarcodeFormat> formats = Arrays.asList(
                BarcodeFormat.EAN_13,
                BarcodeFormat.EAN_8,
                BarcodeFormat.UPC_A,
                BarcodeFormat.UPC_E,
                BarcodeFormat.CODE_128,
                BarcodeFormat.CODE_39
        );

        hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        multiFormatReader.setHints(hints);
    }

    private boolean isValidProductBarcode(String barcode) {
        if (barcode == null || barcode.isEmpty()) {
            return false;
        }
        int length = barcode.length();
        return length == 8 || length == 12 || length == 13 || length == 14;
    }

    private void processImageForBarcode(Uri imageUri) {
        try {
            InputStream inputStream = getContentResolver().openInputStream(imageUri);
            Bitmap bitmap = BitmapFactory.decodeStream(inputStream);
            if (inputStream != null) {
                inputStream.close();
            }

            if (bitmap != null) {
                String barcode = decodeBarcode(bitmap);
                if (barcode != null) {
                    Log.d("BarcodeScanner",
                            "Codice a barre da immagine trovato: " + barcode);
                    runOnUiThread(() -> {
                        editTextBarcode.setText(barcode);
                        fetchProductDetailsFromApi(barcode);
                    });
                } else {
                    Log.d("BarcodeScanner",
                            "Nessun codice a barre trovato nell'immagine.");
                    runOnUiThread(() ->
                            Toast.makeText(this,
                                    getString(R.string.no_barcode_in_image),
                                    Toast.LENGTH_SHORT).show()
                    );
                }
            }
        } catch (IOException e) {
            Log.e("BarcodeScanner", "Errore nel creare Bitmap da URI", e);
            Toast.makeText(this, getString(R.string.err_load_image), Toast.LENGTH_SHORT).show();
        }
    }

    private String decodeBarcode(Bitmap bitmap) {
        final int MAX_SIZE = 1080;
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width > MAX_SIZE || height > MAX_SIZE) {
            float ratio = Math.min((float) MAX_SIZE / width, (float) MAX_SIZE / height);
            width = Math.round(width * ratio);
            height = Math.round(height * ratio);
            bitmap = Bitmap.createScaledBitmap(bitmap, width, height, true);
        }

        Bitmap[] bitmaps = new Bitmap[4];
        bitmaps[0] = bitmap;
        bitmaps[1] = rotateBitmap(bitmap, 90);
        bitmaps[2] = rotateBitmap(bitmap, 180);
        bitmaps[3] = rotateBitmap(bitmap, 270);

        MultiFormatReader reader = new MultiFormatReader();
        Hashtable<DecodeHintType, Object> hints = new Hashtable<>();
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Arrays.asList(
                BarcodeFormat.EAN_13,
                BarcodeFormat.EAN_8,
                BarcodeFormat.UPC_A,
                BarcodeFormat.UPC_E,
                BarcodeFormat.CODE_128,
                BarcodeFormat.CODE_39,
                BarcodeFormat.CODE_93,
                BarcodeFormat.ITF,
                BarcodeFormat.QR_CODE
        ));

        for (Bitmap b : bitmaps) {
            String resultText = decodeZXingOnce(b, reader, hints, false);
            if (resultText != null) return resultText;

            resultText = decodeZXingOnce(b, reader, hints, true);
            if (resultText != null) return resultText;
        }
        return null;
    }

    private String decodeZXingOnce(Bitmap bitmap,
                                   MultiFormatReader reader,
                                   Hashtable<DecodeHintType, Object> hints,
                                   boolean inverted) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        RGBLuminanceSource source = new RGBLuminanceSource(width, height, pixels);

        BinaryBitmap binaryBitmap = inverted
                ? new BinaryBitmap(new HybridBinarizer(new InvertedLuminanceSource(source)))
                : new BinaryBitmap(new HybridBinarizer(source));
        try {
            Result result = reader.decode(binaryBitmap, hints);
            return result.getText();
        } catch (Exception e) {
            return null;
        } finally {
            reader.reset();
        }
    }

    private Bitmap rotateBitmap(Bitmap b, int degrees) {
        Matrix m = new Matrix();
        m.postRotate(degrees);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    private void updateOpenedDateUI(Long openedTimestamp) {
        if (buttonMarkAsOpened == null || textViewOpenedDate == null) return;

        if (openedTimestamp != null && openedTimestamp > 0) {
            textViewOpenedDate.setText(
                    String.format(getString(R.string.open_date), formatDate(openedTimestamp)));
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
        if (timestamp == null || timestamp <= 0) return getString(R.string.not_defined);
        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }

    private void setupStorageLocationSpinner() {
        List<String> locationDisplayNames = new ArrayList<>();
        locationSpinnerAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                locationDisplayNames
        );
        locationSpinnerAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        spinnerStorageLocation.setAdapter(locationSpinnerAdapter);

        addProductViewModel.getAllSelectableLocations().observe(this, locations -> {
            if (locations != null && !locations.isEmpty()) {
                List<StorageLocation> orderedLocations = eu.frigo.dispensa.util.LocationFormatter.getOrderedHierarchically(locations);
                availableLocations.clear();
                availableLocations.addAll(orderedLocations);

                locationDisplayNames.clear();
                for (StorageLocation loc : orderedLocations) {
                    locationDisplayNames.add(
                            eu.frigo.dispensa.util.LocationFormatter.getHierarchicalName(this, loc, locations));
                }
                locationSpinnerAdapter.notifyDataSetChanged();

                String keyToSelect = null;
                if (preselectedLocationValue != null) {
                    keyToSelect = preselectedLocationValue;
                } else if (isEditMode && productBeingEdited != null
                        && productBeingEdited.product != null) {
                    keyToSelect = productBeingEdited.product.getStorageLocation();
                }

                if (keyToSelect != null) {
                    selectSpinnerLocationByInternalKey(keyToSelect);
                } else if (!availableLocations.isEmpty()) {
                    spinnerStorageLocation.setSelection(0);
                    selectedStorageInternalKey =
                            availableLocations.get(0).getInternalKey();
                    Log.d("AddProductActivity",
                            "Spinner default su: " + availableLocations.get(0).getName());
                }

            } else {
                Log.w("AddProductActivity",
                        "Nessuna location disponibile per lo spinner.");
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
            public void onItemSelected(AdapterView<?> parent,
                                       View view,
                                       int position,
                                       long id) {
                if (position >= 0 && position < availableLocations.size()) {
                    StorageLocation selectedLoc = availableLocations.get(position);
                    selectedStorageInternalKey = selectedLoc.getInternalKey();
                    Log.d("AddProductActivity",
                            "Location selezionata: "
                                    + selectedLoc.getName()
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
            String baseTitle = isEditMode ? getString(R.string.edit_product) : getString(R.string.add_product);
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
                        "Spinner preselezionato (dinamicamente) su: "
                                + availableLocations.get(i).getName());
                return;
            }
        }
        Log.w("AddProductActivity",
                "Valore di location (internalKey) '"
                        + internalKey + "' non trovato nello spinner dinamico.");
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
                editTextQuantity.setText(
                        String.valueOf(productBeingEdited.product.getQuantity()));

                currentImageUrlFromApi = productBeingEdited.product.getImageUrl();
                currentProductNameFromApi = productBeingEdited.product.getProductName();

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
                currentShelfLifeDays =
                        productBeingEdited.product.getShelfLifeAfterOpeningDays();

                if (currentShelfLifeDays > 0) {
                    editTextShelfLifeAfterOpening.setText(
                            String.valueOf(currentShelfLifeDays));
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

                if (!availableLocations.isEmpty()
                        && productBeingEdited.product.getStorageLocation() != null) {
                    selectSpinnerLocationByInternalKey(
                            productBeingEdited.product.getStorageLocation());
                }
            } else {
                productBeingEdited = null;
                Toast.makeText(this,
                        getString(R.string.err_load_product),
                        Toast.LENGTH_LONG).show();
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
        if (ContextCompat.checkSelfPermission(this,
                Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            isCameraPermissionGranted = true;
            startCamera();
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCamera() {
        if (!isCameraPermissionGranted) {
            Log.e("AddProductActivity",
                    "Tentativo di avviare la fotocamera senza permesso.");
            return;
        }
        barcodeView.setVisibility(View.VISIBLE);
        isScanning = true;
        barcodeView.decodeContinuous(barcodeCallback);
        barcodeView.resume();
    }

    private void stopCamera() {
        isScanning = false;
        if (barcodeView != null) {
            barcodeView.pause();
            barcodeView.setVisibility(GONE);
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
        if (!OpenFoodFactsRetrofitClient.canFetchFromApi(this, barcode)) {
            return;
        }

        Log.d("OpenFoodFacts", "Fetching details for barcode: " + barcode);
        Toast.makeText(this, getString(R.string.notify_load_product), Toast.LENGTH_SHORT).show();

        eu.frigo.dispensa.data.AppDatabase.databaseWriteExecutor.execute(() -> {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
            int cacheLimit = 100;
            int ttlDays = 30;
            try {
                cacheLimit = Integer.parseInt(prefs.getString(SettingsFragment.KEY_OFF_CACHE_LIMIT, "100"));
                ttlDays = Integer.parseInt(prefs.getString(SettingsFragment.KEY_OFF_CACHE_TTL_DAYS, "30"));
            } catch (NumberFormatException ignored) {}
            long ttlMs = ttlDays * 24L * 60L * 60L * 1000L;

            eu.frigo.dispensa.data.AppDatabase db = eu.frigo.dispensa.data.AppDatabase.getDatabase(this);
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
                    if (!OpenFoodFactsRetrofitClient.isOpenFoodFactsApiEnabled(this)) {
                        Toast.makeText(this, getString(R.string.err_api), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String fieldsToFetch = OpenFoodFactsRetrofitClient.getLocalizedFieldsToFetch();
                    activeOpenFactsLookup = OpenFoodFactsRetrofitClient.fetchProductWithFallback(
                            this,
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

    /**
     * Crea un file nella cartella predefinita product_images dell'app
     * e restituisce il relativo Uri tramite FileProvider.
     * Usato come destinazione per le foto scattate dalla fotocamera.
     */
    private Uri createProductPhotoUri() {
        try {
            File imagesDir = new File(getExternalFilesDir(null), "product_images");
            if (!imagesDir.exists() && !imagesDir.mkdirs()) {
                Log.e("AddProductActivity",
                        "Impossibile creare la cartella product_images");
                return null;
            }
            String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss",
                    Locale.getDefault()).format(new Date());
            File photoFile = new File(imagesDir, "product_" + timestamp + ".jpg");
            currentPhotoPath = photoFile.getAbsolutePath();
            return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", photoFile);
        } catch (Exception e) {
            Log.e("AddProductActivity",
                    "Errore nella creazione del file foto", e);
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
            Log.e("AddProductActivity", "Errore nella copia dell'immagine:",e);
            return null;
        }
    }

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

    @Override
    protected void onResume() {
        super.onResume();
        if (!isEditMode && isCameraPermissionGranted && isScanning) {
            barcodeView.resume();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (barcodeView != null) {
            barcodeView.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (activeOpenFactsLookup != null) {
            activeOpenFactsLookup.cancel();
            activeOpenFactsLookup = null;
        }
        if (barcodeView != null) {
            barcodeView.pause();
        }
    }

    private void saveOrUpdateProduct(boolean addAnotherExpiry) {
        String barcode = editTextBarcode.getText() != null
                ? editTextBarcode.getText().toString().trim() : "";
        String name = editTextProductName.getText() != null
                ? editTextProductName.getText().toString().trim() : "";
        String quantityStr = editTextQuantity.getText() != null
                ? editTextQuantity.getText().toString().trim() : "";
        String expiryDate = editTextExpiryDate.getText() != null
                ? editTextExpiryDate.getText().toString().trim() : "";
        String shelfLifeStr = editTextShelfLifeAfterOpening.getText() != null
                ? editTextShelfLifeAfterOpening.getText().toString().trim() : "";
        int shelfLifeDays = -1;
        if (!shelfLifeStr.isEmpty()) {
            try {
                shelfLifeDays = Integer.parseInt(shelfLifeStr);
                if (shelfLifeDays < 0) shelfLifeDays = -1;
            } catch (NumberFormatException e) {
                editTextShelfLifeAfterOpening.setError(getString(R.string.err_days));
                editTextShelfLifeAfterOpening.requestFocus();
                return;
            }
        }
        if (selectedStorageInternalKey == null || selectedStorageInternalKey.isEmpty()) {
            Toast.makeText(this,
                    getString(R.string.err_location_select),
                    Toast.LENGTH_SHORT).show();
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
            Toast.makeText(this,
                    getString(R.string.expiry_date_mandatory),
                    Toast.LENGTH_SHORT).show();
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
        Product product = new Product(
                barcode,
                quantity,
                expiryTimestamp,
                name,
                currentImageUrlFromApi,
                selectedStorageInternalKey,
                currentOpenedDate,
                shelfLifeDays
        );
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
            editTextExpiryDate.requestFocus();
            showDatePickerDialog();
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

        new DatePickerDialog(
                AddProductActivity.this,
                R.style.DatePickerSpinnerTheme,
                dateSetListener,
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
        ).show();
    }

    private void updateLabel() {
        editTextExpiryDate.setText(
                DateConverter.formatTimestampToDisplayDate(calendar.getTimeInMillis()));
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
