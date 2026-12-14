package eu.frigo.dispensa.sync;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.util.Log;
import android.util.Size;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.activity.SyncOnboardingActivity;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.sync.JoinedPantryConfig;
import eu.frigo.dispensa.data.sync.RoomPantryDataBridge;
import eu.frigo.dispensa.sync.core.engine.FolderSyncEngine;
import eu.frigo.dispensa.sync.core.engine.InstallationIdProvider;
import eu.frigo.dispensa.sync.core.engine.SyncCoordinatorImpl;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.model.PantryDevice;
import eu.frigo.dispensa.sync.core.model.PantryManifest;
import eu.frigo.dispensa.sync.core.pairing.OnboardingCoordinator;
import eu.frigo.dispensa.sync.core.pairing.PairingPayload;
import eu.frigo.dispensa.sync.core.pairing.PairingPayloadCodecImpl;
import eu.frigo.dispensa.sync.core.pairing.RemoteManifestValidator;
import eu.frigo.dispensa.sync.core.store.SyncCursorStoreImpl;
import eu.frigo.dispensa.sync.gdrive.auth.GDriveAuthManager;
import eu.frigo.dispensa.sync.gdrive.client.GDriveClient;
import eu.frigo.dispensa.sync.gdrive.store.GDriveFolderStore;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class SyncOnboardingFlavorDelegate {

    private final AppCompatActivity activity;
    private final Consumer<String> onRawQrScanned;

    private PreviewView previewViewScanner;
    private BarcodeScanner qrScanner;
    private ExecutorService cameraExecutor;
    private ListenableFuture<ProcessCameraProvider> cameraProviderFuture;
    private boolean isCameraPermissionGranted = false;
    private Runnable pendingAuthAction;

    static final class GDriveSignInRequiredException extends IllegalStateException {
        final String expectedEmail;

        GDriveSignInRequiredException(String expectedEmail) {
            super("GDRIVE_SIGN_IN_REQUIRED");
            this.expectedEmail = expectedEmail;
        }
    }

    static final class GDriveWrongAccountException extends IllegalStateException {
        final String expectedEmail;
        final String actualEmail;

        GDriveWrongAccountException(String expectedEmail, String actualEmail) {
            super("GDRIVE_WRONG_ACCOUNT");
            this.expectedEmail = expectedEmail;
            this.actualEmail = actualEmail;
        }
    }

    private final ActivityResultLauncher<String> requestPermissionLauncher;
    private final ActivityResultLauncher<Intent> signInLauncher;
    private final ActivityResultLauncher<Intent> consentLauncher;
    private final ActivityResultLauncher<Intent> contactPickerLauncher;

    public SyncOnboardingFlavorDelegate(AppCompatActivity activity, Consumer<String> onRawQrScanned) {
        this.activity = activity;
        this.onRawQrScanned = onRawQrScanned;

        this.requestPermissionLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), isGranted -> {
                    if (isGranted) {
                        isCameraPermissionGranted = true;
                        startCamera();
                    } else {
                        isCameraPermissionGranted = false;
                        Toast.makeText(activity, "Permesso fotocamera negato. Impossibile scansionare il QR.", Toast.LENGTH_LONG).show();
                    }
                });

        this.signInLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(result.getData());
                        try {
                            GoogleSignInAccount account = task.getResult(ApiException.class);
                            if (account != null) {
                                new GDriveAuthManager(activity).saveAccountEmail(account.getEmail());
                                if (pendingAuthAction != null) {
                                    Runnable action = pendingAuthAction;
                                    pendingAuthAction = null;
                                    action.run();
                                }
                                return;
                            }
                        } catch (ApiException e) {
                            Log.e("SyncOnboarding", "Google sign in inline fallito", e);
                        }
                    }
                    pendingAuthAction = null;
                    reEnableConfirmButton();
                    Toast.makeText(activity, R.string.sync_gdrive_signin_cancelled, Toast.LENGTH_LONG).show();
                });

        this.consentLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        if (pendingAuthAction != null) {
                            Runnable action = pendingAuthAction;
                            pendingAuthAction = null;
                            action.run();
                        } else {
                            Toast.makeText(activity, "Autorizzazione concessa", Toast.LENGTH_SHORT).show();
                        }
                    } else {
                        pendingAuthAction = null;
                        reEnableConfirmButton();
                        Toast.makeText(activity, "Consenso Google Drive non concesso", Toast.LENGTH_LONG).show();
                    }
                });

        this.contactPickerLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        android.net.Uri contactUri = result.getData().getData();
                        if (contactUri != null) {
                            String email = extractEmailFromContactUri(contactUri);
                            if (email != null && !email.isEmpty()) {
                                com.google.android.material.textfield.TextInputEditText etEmail = activity.findViewById(R.id.et_gdrive_email);
                                com.google.android.material.textfield.TextInputLayout tilEmail = activity.findViewById(R.id.til_gdrive_email);
                                if (etEmail != null) etEmail.setText(email);
                                if (tilEmail != null) tilEmail.setError(null);
                            } else {
                                Toast.makeText(activity, R.string.sync_gdrive_no_email_in_contact, Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
                });
    }

    public void initScanner(boolean hasInitialQrData) {
        previewViewScanner = activity.findViewById(R.id.previewViewScanner);
        if (previewViewScanner != null) {
            previewViewScanner.setVisibility(View.VISIBLE);
        }
        cameraExecutor = Executors.newSingleThreadExecutor();
        BarcodeScannerOptions options = new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build();
        qrScanner = BarcodeScanning.getClient(options);

        if (!hasInitialQrData) {
            checkCameraPermissionAndStartScanner();
        }
    }

    public void onResume(boolean hasScannedData) {
        if (!hasScannedData && isCameraPermissionGranted) {
            startCamera();
        }
    }

    public void onPause() {
        stopCamera();
    }

    public void onDestroy() {
        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }
        if (qrScanner != null) {
            qrScanner.close();
        }
    }

    public void hideScanner() {
        stopCamera();
        if (previewViewScanner != null) {
            previewViewScanner.setVisibility(View.GONE);
        }
    }

    public boolean isGDriveShare(JoinedPantryConfig config) {
        return config != null && "gdrive".equals(config.providerId);
    }

    private void checkCameraPermissionAndStartScanner() {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            isCameraPermissionGranted = true;
            startCamera();
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCamera() {
        if (!isCameraPermissionGranted || previewViewScanner == null) return;

        previewViewScanner.setVisibility(View.VISIBLE);
        cameraProviderFuture = ProcessCameraProvider.getInstance(activity);
        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();
                bindPreviewAndAnalysis(cameraProvider);
            } catch (Exception e) {
                Log.e("SyncOnboarding", "Errore avvio fotocamera", e);
            }
        }, ContextCompat.getMainExecutor(activity));
    }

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
            @androidx.camera.core.ExperimentalGetImage
            android.media.Image mediaImage = imageProxy.getImage();
            if (mediaImage != null) {
                InputImage image = InputImage.fromMediaImage(mediaImage,
                        imageProxy.getImageInfo().getRotationDegrees());

                qrScanner.process(image)
                        .addOnSuccessListener(barcodes -> {
                            if (!barcodes.isEmpty()) {
                                for (Barcode barcode : barcodes) {
                                    if (barcode.getValueType() == Barcode.TYPE_URL || barcode.getValueType() == Barcode.TYPE_TEXT) {
                                        String rawData = barcode.getRawValue();
                                        Log.d("SyncOnboarding", "QR scansionato con successo via ML Kit");
                                        activity.runOnUiThread(() -> {
                                            stopCamera();
                                            onRawQrScanned.accept(rawData);
                                        });
                                        return;
                                    }
                                }
                            }
                        })
                        .addOnCompleteListener(task -> imageProxy.close());
            } else {
                imageProxy.close();
            }
        });

        try {
            cameraProvider.unbindAll();
            cameraProvider.bindToLifecycle(activity, cameraSelector, preview, imageAnalysis);
        } catch (Exception e) {
            Log.e("SyncOnboarding", "Binding fallito", e);
        }
    }

    private void stopCamera() {
        if (cameraProviderFuture != null) {
            try {
                cameraProviderFuture.get().unbindAll();
            } catch (Exception e) {
                Log.e("SyncOnboarding", "Errore stop fotocamera", e);
            }
        }
    }

    private String extractEmailFromContactUri(android.net.Uri contactUri) {
        String email = null;
        try (android.database.Cursor cursor = activity.getContentResolver().query(
                contactUri,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS},
                null,
                null,
                null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int emailIndex = cursor.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS);
                if (emailIndex >= 0) {
                    email = cursor.getString(emailIndex);
                }
            }
        } catch (Exception e) {
            Log.e("SyncOnboarding", "Errore estrazione email da contatto", e);
        }
        return email != null ? email.trim() : null;
    }

    @android.annotation.SuppressLint("CheckResult")
    public void setupGDriveShareUI(Dispensa disp, JoinedPantryConfig config, ImageView qrView, Button shareBtn) {
        View gdriveCard = activity.findViewById(R.id.card_gdrive_share_section);
        if (gdriveCard != null) gdriveCard.setVisibility(View.VISIBLE);

        TextView tvShareTitle = activity.findViewById(R.id.tv_gdrive_share_title);
        TextView tvShareDesc = activity.findViewById(R.id.tv_gdrive_share_desc);
        View cardAccountHighlight = activity.findViewById(R.id.card_gdrive_account_highlight);
        TextView tvAccountHighlight = activity.findViewById(R.id.tv_gdrive_account_highlight);
        View cardWebdavNote = activity.findViewById(R.id.card_gdrive_webdav_note);
        com.google.android.material.textfield.TextInputLayout tilEmail = activity.findViewById(R.id.til_gdrive_email);
        com.google.android.material.textfield.TextInputEditText etEmail = activity.findViewById(R.id.et_gdrive_email);
        View btnPickContact = activity.findViewById(R.id.btn_pick_contact);
        Button btnShareAction = activity.findViewById(R.id.btn_gdrive_share_action);
        View pbSharing = activity.findViewById(R.id.pb_gdrive_sharing);
        TextView tvSharedRecipient = activity.findViewById(R.id.tv_gdrive_shared_recipient);
        View btnShareAnother = activity.findViewById(R.id.btn_gdrive_share_another);
        View emailInputRow = activity.findViewById(R.id.ll_gdrive_email_input_row);

        boolean multiAccountEnabled = GDriveAuthManager.MULTI_ACCOUNT_SHARING_ENABLED;
        GDriveAuthManager initialAuthManager = new GDriveAuthManager(activity);
        String ownerAccountEmail = initialAuthManager.getAccountEmail();

        if (!multiAccountEnabled) {
            if (emailInputRow != null) emailInputRow.setVisibility(View.GONE);
            if (btnShareAnother != null) btnShareAnother.setVisibility(View.GONE);
            if (tvShareTitle != null) tvShareTitle.setText(R.string.sync_gdrive_same_account_title);
            String displayEmail = (ownerAccountEmail != null && !ownerAccountEmail.trim().isEmpty())
                    ? ownerAccountEmail.trim()
                    : "Google";
            if (tvShareDesc != null) {
                tvShareDesc.setText(activity.getString(R.string.sync_gdrive_same_account_desc, displayEmail));
            }
            if (cardAccountHighlight != null) cardAccountHighlight.setVisibility(View.VISIBLE);
            if (tvAccountHighlight != null) {
                tvAccountHighlight.setText(activity.getString(R.string.sync_gdrive_same_account_account_label, displayEmail));
            }
            if (cardWebdavNote != null) cardWebdavNote.setVisibility(View.VISIBLE);
            if (btnShareAction != null) btnShareAction.setText(R.string.sync_gdrive_same_account_action);
        }

        View.OnClickListener pickContactAction = v -> {
            try {
                Intent pickIntent = new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI);
                contactPickerLauncher.launch(pickIntent);
            } catch (Exception e) {
                Toast.makeText(activity, R.string.sync_gdrive_contacts_not_available, Toast.LENGTH_SHORT).show();
            }
        };
        if (btnPickContact != null) btnPickContact.setOnClickListener(pickContactAction);
        if (tilEmail != null) tilEmail.setEndIconOnClickListener(pickContactAction);

        if (btnShareAnother != null) {
            btnShareAnother.setOnClickListener(v -> {
                if (emailInputRow != null) emailInputRow.setVisibility(View.VISIBLE);
                if (btnShareAction != null) btnShareAction.setVisibility(View.VISIBLE);
                if (etEmail != null) etEmail.setText("");
                if (tilEmail != null) tilEmail.setError(null);
            });
        }

        if (btnShareAction != null) {
            btnShareAction.setOnClickListener(v -> {
                final String targetEmail;
                if (multiAccountEnabled) {
                    String entered = etEmail != null && etEmail.getText() != null ? etEmail.getText().toString().trim() : "";
                    if (entered.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(entered).matches()) {
                        if (tilEmail != null) tilEmail.setError(activity.getString(R.string.sync_gdrive_invalid_email));
                        return;
                    }
                    if (tilEmail != null) tilEmail.setError(null);
                    hideKeyboard(etEmail != null ? etEmail : v);
                    targetEmail = entered;
                } else {
                    GDriveAuthManager checkAuth = new GDriveAuthManager(activity);
                    String ownEmail = checkAuth.getAccountEmail();
                    if (!checkAuth.isSignedIn() || ownEmail == null || ownEmail.trim().isEmpty()) {
                        Toast.makeText(activity, R.string.sync_gdrive_not_connected, Toast.LENGTH_LONG).show();
                        return;
                    }
                    targetEmail = ownEmail.trim();
                }

                if (pbSharing != null) pbSharing.setVisibility(View.VISIBLE);
                btnShareAction.setEnabled(false);

                Single.fromCallable(() -> {
                    GDriveAuthManager authManager = new GDriveAuthManager(activity);
                    if (!authManager.isSignedIn()) {
                        throw new IllegalStateException(activity.getString(R.string.sync_gdrive_not_connected));
                    }
                    GDriveClient client = new GDriveClient(authManager);

                    AppDatabase db = AppDatabase.getDatabase(activity);
                    String remoteId = (disp.remoteId != null && !disp.remoteId.trim().isEmpty()) ? disp.remoteId.trim() : String.valueOf(disp.id);
                    if (disp.remoteId == null || disp.remoteId.trim().isEmpty()) {
                        disp.remoteId = remoteId;
                        db.dispensaDao().update(disp);
                    }
                    String pantryPath = GDriveFolderStore.APP_FOLDER_NAME + "/" + SyncManager.getSyncPath(remoteId);

                    JoinedPantryConfig currentConfig = db.joinedPantryConfigDao().getConfigByDispensaId(disp.id);
                    String folderId = (currentConfig != null && currentConfig.url != null && !currentConfig.url.isEmpty() && !"root".equals(currentConfig.url))
                            ? currentConfig.url
                            : null;

                    GDriveFolderStore rootStore = new GDriveFolderStore(client, "root");
                    if (folderId != null) {
                        try {
                            GDriveClient.DriveFile existingFolder = client.getFile(folderId);
                            if (existingFolder == null || Boolean.TRUE.equals(existingFolder.trashed)) {
                                Log.w("SyncOnboarding", "Cartella GDrive precedente assente o nel cestino (" + folderId + "); ricreazione in corso.");
                                folderId = null;
                            }
                        } catch (Exception e) {
                            Log.w("SyncOnboarding", "Verifica cartella GDrive precedente fallita (" + folderId + "); ricreazione in corso.", e);
                            folderId = null;
                        }
                    }
                    if (folderId == null) {
                        folderId = rootStore.getOrCreateFolderId(pantryPath);
                        if (currentConfig != null) {
                            currentConfig.url = folderId;
                            db.joinedPantryConfigDao().update(currentConfig);
                        } else {
                            currentConfig = new JoinedPantryConfig(disp.id, "gdrive", null, remoteId);
                            currentConfig.url = folderId;
                            db.joinedPantryConfigDao().insert(currentConfig);
                        }
                    } else {
                        rootStore.ensureFolderMovedToAppParent(folderId);
                        if (currentConfig == null) {
                            currentConfig = new JoinedPantryConfig(disp.id, "gdrive", null, remoteId);
                            currentConfig.url = folderId;
                            db.joinedPantryConfigDao().insert(currentConfig);
                        }
                    }

                    SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
                    String syncedIds = prefs.getString(SyncManager.SYNC_WEBDAV_SYNCED_IDS, "");
                    if (syncedIds.isEmpty()) {
                        syncedIds = String.valueOf(disp.id);
                    } else if (!Arrays.asList(syncedIds.split(",")).contains(String.valueOf(disp.id))) {
                        syncedIds += "," + disp.id;
                    }
                    prefs.edit()
                            .putString(SyncManager.SYNC_WEBDAV_SYNCED_IDS, syncedIds)
                            .putString(SyncManager.SYNC_WEBDAV_PANTRY_NAME + "_" + disp.id, disp.getName())
                            .putBoolean(SyncManager.KEY_SYNC_ENABLED, true)
                            .apply();

                    if (multiAccountEnabled) {
                        client.shareFolderWithUser(folderId, targetEmail, "writer");
                    }

                    String deviceId = InstallationIdProvider.getOrCreateInstallationId(activity);
                    String deviceName = PreferenceManager.getDefaultSharedPreferences(activity)
                            .getString(SyncManager.KEY_DEVICE_NAME, android.os.Build.MODEL);

                    GDriveFolderStore pantryStore = new GDriveFolderStore(client, folderId);
                    FolderSyncEngine ownerEngine = new FolderSyncEngine(
                            pantryStore,
                            new RoomPantryDataBridge(db),
                            new SyncCursorStoreImpl(activity, disp.id),
                            deviceId,
                            deviceName,
                            "",
                            disp.id
                    );
                    ownerEngine.initializeRemoteStructure().blockingAwait();
                    ownerEngine.forceCompaction();

                    String ownerDeviceId = (disp.deviceOwnerId != null && !disp.deviceOwnerId.trim().isEmpty())
                            ? disp.deviceOwnerId.trim()
                            : deviceId;

                    Map<String, String> data = new HashMap<>();
                    data.put("providerId", "gdrive");
                    data.put("ownerDeviceId", ownerDeviceId);
                    data.put("pantryName", disp.getName());
                    data.put("remoteId", remoteId);
                    data.put("folderId", folderId);
                    data.put("recipientEmail", targetEmail);

                    PairingPayload payload = new PairingPayload("gdrive", deviceName, data);
                    payload.version = SyncManager.CURRENT_SYNC_VERSION;

                    String pairingPin = OnboardingCoordinator.generatePairingCode();
                    PairingPayloadCodecImpl codec = new PairingPayloadCodecImpl(pairingPin);
                    String wireData = codec.encode(payload);
                    String deepLink = "https://enricofrigo.github.io/dispensa/syncjoin?data=" + android.net.Uri.encode(wireData);
                    Bitmap qrBitmap = QrCodeGenerator.generate(deepLink, 512);

                    return new SyncOnboardingActivity.ShareInfo(deepLink, qrBitmap, targetEmail, pairingPin);
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(info -> {
                    if (pbSharing != null) pbSharing.setVisibility(View.GONE);
                    btnShareAction.setEnabled(true);

                    qrView.setImageBitmap(info.qrBitmap);
                    qrView.setVisibility(View.VISIBLE);
                    TextView instruction = activity.findViewById(R.id.tv_onboarding_instruction);
                    if (instruction != null && info.pairingPin != null) {
                        String formattedPin = info.pairingPin.substring(0, 3) + "-" + info.pairingPin.substring(3);
                        instruction.setText(activity.getString(R.string.share_pantry) + "\nPIN: " + formattedPin);
                    }

                    if (tvSharedRecipient != null) {
                        tvSharedRecipient.setText(activity.getString(R.string.sync_gdrive_shared_with, info.recipientEmail));
                        tvSharedRecipient.setVisibility(View.VISIBLE);
                    }
                    if (btnShareAnother != null) {
                        btnShareAnother.setVisibility(multiAccountEnabled ? View.VISIBLE : View.GONE);
                    }
                    if (emailInputRow != null) emailInputRow.setVisibility(View.GONE);
                    btnShareAction.setVisibility(View.GONE);

                    if (shareBtn != null) {
                        shareBtn.setVisibility(View.VISIBLE);
                        shareBtn.setOnClickListener(v2 -> {
                            Intent sendIntent = new Intent();
                            sendIntent.setAction(Intent.ACTION_SEND);
                            sendIntent.putExtra(Intent.EXTRA_TEXT, "Unisciti alla mia dispensa condivisa!\n\nLink: " + info.deepLink);
                            sendIntent.setType("text/plain");

                            Intent shareIntent = Intent.createChooser(sendIntent, null);
                            activity.startActivity(shareIntent);
                        });
                    }
                    SyncCoordinatorImpl.getInstance(activity).triggerManualSync();
                    Toast.makeText(activity, activity.getString(R.string.sync_gdrive_shared_with, info.recipientEmail), Toast.LENGTH_SHORT).show();
                }, throwable -> {
                    if (pbSharing != null) pbSharing.setVisibility(View.GONE);
                    btnShareAction.setEnabled(true);
                    Log.e("SyncOnboarding", "Errore condivisione GDrive", throwable);
                    Intent consentIntent = GDriveAuthManager.extractConsentIntent(throwable);
                    if (consentIntent != null) {
                        pendingAuthAction = btnShareAction::performClick;
                        consentLauncher.launch(consentIntent);
                        return;
                    }
                    Toast.makeText(activity, "Errore condivisione: " + throwable.getMessage(), Toast.LENGTH_LONG).show();
                });
            });
        }
    }

    static void checkGDriveAccountPreconditions(boolean isSignedIn, String actualEmail, String expectedRecipientEmail) {
        String expected = expectedRecipientEmail != null ? expectedRecipientEmail.trim() : "";
        if (!isSignedIn) {
            throw new GDriveSignInRequiredException(expected.isEmpty() ? null : expected);
        }
        String actual = actualEmail != null ? actualEmail.trim() : "";
        if (!expected.isEmpty() && !actual.isEmpty() && !expected.equalsIgnoreCase(actual)) {
            throw new GDriveWrongAccountException(expected, actual);
        }
    }

    private void hideKeyboard(View view) {
        if (view != null) {
            view.clearFocus();
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
        }
    }

    private void reEnableConfirmButton() {
        View btnConfirm = activity.findViewById(R.id.btn_confirm_onboarding);
        if (btnConfirm != null) {
            btnConfirm.setEnabled(true);
        }
    }

    private static <T extends Throwable> T findThrowableInChain(Throwable t, Class<T> targetClass) {
        Throwable curr = t;
        while (curr != null) {
            if (targetClass.isInstance(curr)) {
                return targetClass.cast(curr);
            }
            curr = curr.getCause();
        }
        return null;
    }

    public Single<PairingPayload> validateAndRegisterGDriveJoin(PairingPayload payload) {
        GDriveAuthManager authManager = new GDriveAuthManager(activity);
        try {
            String recipientEmail = payload.data != null ? payload.data.get("recipientEmail") : null;
            checkGDriveAccountPreconditions(authManager.isSignedIn(), authManager.getAccountEmail(), recipientEmail);
            authManager.getAccessToken();
        } catch (Exception e) {
            return Single.error(e);
        }
        return validateManifestGDrive(payload, authManager)
                .flatMap(result -> {
                    if (result.status == RemoteManifestValidator.Status.FOLDER_INACCESSIBLE_OR_DELETED) {
                        return Single.error(new IllegalStateException(SyncOnboardingActivity.FOLDER_INACCESSIBLE));
                    }
                    if (result.status == RemoteManifestValidator.Status.MANIFEST_NOT_FOUND) {
                        return Single.error(new IllegalStateException(SyncOnboardingActivity.MANIFEST_NOT_FOUND));
                    }
                    if (result.status == RemoteManifestValidator.Status.VERSION_MISMATCH) {
                        return Single.error(new IllegalStateException(SyncOnboardingActivity.VERSION_MISMATCH));
                    }
                    return checkDeviceAlreadyRegisteredGDrive(payload, authManager);
                })
                .flatMap(exists -> {
                    boolean locallyJoined = activity instanceof SyncOnboardingActivity
                            && ((SyncOnboardingActivity) activity).isPantryAlreadyJoinedLocally(
                                    payload.data.get("remoteId"),
                                    payload.data.get("folderId"));
                    if (exists && locallyJoined) {
                        return Single.error(new IllegalStateException(SyncOnboardingActivity.DEVICE_ALREADY_REGISTERED));
                    }
                    return registerDeviceGDrive(payload, authManager).map(success -> payload);
                });
    }

    public void performGDriveEagerSync(JoinedPantryConfig config, int dispensaId, String myDeviceId, String myDeviceName) {
        GDriveAuthManager authManager = new GDriveAuthManager(activity);
        GDriveClient client = new GDriveClient(authManager);
        GDriveFolderStore store = new GDriveFolderStore(client, config.url);
        FolderSyncEngine engine = new FolderSyncEngine(
                store,
                new RoomPantryDataBridge(AppDatabase.getDatabase(activity)),
                new SyncCursorStoreImpl(activity, dispensaId),
                myDeviceId,
                myDeviceName,
                "",
                dispensaId
        );
        engine.sync().blockingAwait();
    }

    public boolean handleJoinError(Throwable throwable, Runnable retryAction) {
        GDriveSignInRequiredException signInReq = findThrowableInChain(throwable, GDriveSignInRequiredException.class);
        if (signInReq != null) {
            pendingAuthAction = retryAction;
            if (signInReq.expectedEmail != null && !signInReq.expectedEmail.isEmpty()) {
                Toast.makeText(activity,
                        activity.getString(R.string.sync_gdrive_signin_select_account, signInReq.expectedEmail),
                        Toast.LENGTH_LONG).show();
            }
            Intent signInIntent = GDriveAuthManager.getGoogleSignInClient(activity).getSignInIntent();
            signInLauncher.launch(signInIntent);
            return true;
        }

        GDriveWrongAccountException wrongAccount = findThrowableInChain(throwable, GDriveWrongAccountException.class);
        if (wrongAccount != null) {
            new AlertDialog.Builder(activity)
                    .setTitle(R.string.sync_gdrive_wrong_account_title)
                    .setMessage(activity.getString(R.string.sync_gdrive_wrong_account_message,
                            wrongAccount.expectedEmail, wrongAccount.actualEmail))
                    .setPositiveButton(R.string.sync_gdrive_switch_account, (dialog, which) -> {
                        pendingAuthAction = retryAction;
                        new GDriveAuthManager(activity).signOut()
                                .subscribeOn(Schedulers.io())
                                .observeOn(AndroidSchedulers.mainThread())
                                .subscribe(
                                        () -> signInLauncher.launch(GDriveAuthManager.getGoogleSignInClient(activity).getSignInIntent()),
                                        err -> {
                                            pendingAuthAction = null;
                                            reEnableConfirmButton();
                                            Toast.makeText(activity, err.getMessage(), Toast.LENGTH_LONG).show();
                                        }
                                );
                    })
                    .setNegativeButton(R.string.cancel, (dialog, which) -> reEnableConfirmButton())
                    .setOnCancelListener(dialog -> reEnableConfirmButton())
                    .show();
            return true;
        }

        Intent consentIntent = GDriveAuthManager.extractConsentIntent(throwable);
        if (consentIntent != null) {
            pendingAuthAction = retryAction;
            consentLauncher.launch(consentIntent);
            return true;
        }
        return false;
    }

    private Single<RemoteManifestValidator.Result> validateManifestGDrive(PairingPayload payload, GDriveAuthManager authManager) {
        return Single.fromCallable(() -> {
            String folderId = payload.data.get("folderId");
            if (folderId == null || folderId.isEmpty()) {
                return new RemoteManifestValidator.Result(RemoteManifestValidator.Status.FOLDER_INACCESSIBLE_OR_DELETED, null, -1);
            }

            GDriveClient client = new GDriveClient(authManager);
            GDriveFolderStore store = new GDriveFolderStore(client, folderId);

            RemoteManifestValidator.Result result = RemoteManifestValidator.validate(store, "");
            if (result.status == RemoteManifestValidator.Status.COMPATIBLE && result.manifest != null) {
                if (payload.data.get("ownerDeviceId") == null
                        && result.manifest.createdByDevice != null
                        && !result.manifest.createdByDevice.trim().isEmpty()) {
                    payload.data.put("ownerDeviceId", result.manifest.createdByDevice.trim());
                }
            }
            return result;
        });
    }

    private Single<Boolean> checkDeviceAlreadyRegisteredGDrive(PairingPayload payload, GDriveAuthManager authManager) {
        return Single.fromCallable(() -> {
            String folderId = payload.data.get("folderId");
            if (folderId == null || folderId.isEmpty()) return false;

            GDriveClient client = new GDriveClient(authManager);
            GDriveFolderStore store = new GDriveFolderStore(client, folderId);

            String deviceId = InstallationIdProvider.getOrCreateInstallationId(activity);
            String devicePath = SyncManager.DEFAULT_DEVICES_FOLDER + deviceId + ".json";

            Boolean exists = store.exists(devicePath).blockingGet();
            return exists != null && exists;
        });
    }

    private Single<Boolean> registerDeviceGDrive(PairingPayload payload, GDriveAuthManager authManager) {
        return Single.fromCallable(() -> {
            String folderId = payload.data.get("folderId");
            if (folderId == null || folderId.isEmpty()) return false;

            GDriveClient client = new GDriveClient(authManager);
            GDriveFolderStore store = new GDriveFolderStore(client, folderId);

            String deviceId = InstallationIdProvider.getOrCreateInstallationId(activity);
            String deviceName = PreferenceManager.getDefaultSharedPreferences(activity)
                    .getString(SyncManager.KEY_DEVICE_NAME, android.os.Build.MODEL);

            PantryDevice device = new PantryDevice(deviceId, deviceName);
            String deviceJson = new com.google.gson.Gson().toJson(device);
            String devicePath = SyncManager.DEFAULT_DEVICES_FOLDER + deviceId + ".json";

            store.writeAtomic(devicePath, deviceJson.getBytes(StandardCharsets.UTF_8), null).blockingAwait();
            return true;
        });
    }
}
