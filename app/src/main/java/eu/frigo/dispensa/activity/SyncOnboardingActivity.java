package eu.frigo.dispensa.activity;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;
import androidx.documentfile.provider.DocumentFile;
import androidx.preference.PreferenceManager;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.Repository;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.sync.JoinedPantryConfig;
import eu.frigo.dispensa.data.sync.RoomPantryDataBridge;
import eu.frigo.dispensa.sync.QrCodeGenerator;
import eu.frigo.dispensa.sync.SyncOnboardingFlavorDelegate;
import eu.frigo.dispensa.sync.SyncOnboardingHelper;
import eu.frigo.dispensa.sync.WebDavCertTrustDialog;
import eu.frigo.dispensa.sync.webdav.client.UntrustedCertificateException;
import eu.frigo.dispensa.sync.webdav.client.WebDavCertInfo;
import eu.frigo.dispensa.sync.webdav.client.WebDavCertificatePinStore;
import eu.frigo.dispensa.sync.core.crypto.CredentialCipher;
import eu.frigo.dispensa.sync.core.engine.FolderSyncEngine;
import eu.frigo.dispensa.sync.core.engine.InstallationIdProvider;
import eu.frigo.dispensa.sync.core.engine.SyncCoordinatorImpl;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.model.PantryDevice;
import eu.frigo.dispensa.sync.core.pairing.OnboardingCoordinator;
import eu.frigo.dispensa.sync.core.pairing.PairingPayload;
import eu.frigo.dispensa.sync.core.pairing.PairingPayloadCodecImpl;
import eu.frigo.dispensa.sync.core.pairing.RemoteManifestValidator;
import eu.frigo.dispensa.sync.core.store.SharedFolderStore;
import eu.frigo.dispensa.sync.core.store.SyncCursorStoreImpl;
import eu.frigo.dispensa.sync.local.LocalSafPairingHandler;
import eu.frigo.dispensa.sync.local.LocalSafSyncProviderLoader;
import eu.frigo.dispensa.sync.local.store.SafFolderStore;
import eu.frigo.dispensa.sync.sharing.PantrySharingService;
import eu.frigo.dispensa.sync.sharing.SharingProvider;
import eu.frigo.dispensa.sync.webdav.WebDavConfig;
import eu.frigo.dispensa.sync.webdav.WebDavPairingHandler;
import eu.frigo.dispensa.sync.webdav.client.WebDavClient;
import eu.frigo.dispensa.sync.webdav.client.WebDavClientFactory;
import eu.frigo.dispensa.sync.webdav.client.WebDavUrlPolicy;
import eu.frigo.dispensa.sync.webdav.store.WebDavFolderStore;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class SyncOnboardingActivity extends AppCompatActivity {
    public static final String EXTRA_MODE = "mode";
    public static final String MODE_SHARE = "share";
    public static final String MODE_JOIN = "join";
    public static final String VERSION_MISMATCH = "VERSION_MISMATCH";
    public static final String FOLDER_INACCESSIBLE = "FOLDER_INACCESSIBLE";
    public static final String MANIFEST_NOT_FOUND = "MANIFEST_NOT_FOUND";
    public static final String DEVICE_ALREADY_REGISTERED = "DEVICE_ALREADY_REGISTERED";
    public static final String PAIRING_EXPIRED = "PAIRING_EXPIRED";
    public static final String INVALID_WEBDAV_URL = "INVALID_WEBDAV_URL";
    public static final String WEBDAV_HTTP_LOCAL_ONLY = "WEBDAV_HTTP_LOCAL_ONLY";
    public static final String LOCAL_SAF_FOLDER_REQUIRED = "LOCAL_SAF_FOLDER_REQUIRED";
    public static final String LOCAL_SAF_PANTRY_NOT_FOUND = "LOCAL_SAF_PANTRY_NOT_FOUND";

    private String scannedQrData;
    private SyncOnboardingFlavorDelegate flavorDelegate;
    private String pendingLocalSafPin;
    private Uri selectedJoinSafUri;

    private final ActivityResultLauncher<Uri> safFolderPickerLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(),
            uri -> {
                if (uri != null) {
                    try {
                        getContentResolver().takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        );
                    } catch (SecurityException e) {
                        Log.w("SyncOnboarding", "Failed to take persistable URI permission", e);
                    }
                    selectedJoinSafUri = uri;
                    SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
                    String currentPref = prefs.getString(LocalSafSyncProviderLoader.PREF_KEY_SAF_URI, null);
                    if (currentPref == null || currentPref.trim().isEmpty()) {
                        prefs.edit().putString(LocalSafSyncProviderLoader.PREF_KEY_SAF_URI, uri.toString()).apply();
                    }
                    if (pendingLocalSafPin != null) {
                        String pinToRetry = pendingLocalSafPin;
                        pendingLocalSafPin = null;
                        processScannedData(pinToRetry);
                    }
                } else {
                    pendingLocalSafPin = null;
                    View btnConfirm = findViewById(R.id.btn_confirm_onboarding);
                    if (btnConfirm != null) btnConfirm.setEnabled(true);
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sync_onboarding);

        flavorDelegate = new SyncOnboardingFlavorDelegate(this, rawData -> {
            scannedQrData = extractDataFromLink(rawData);
            promptForPinAndConfirmJoin();
        });

        android.net.Uri data = getIntent().getData();
        if (data != null && ("dispensa".equals(data.getScheme()) || "https".equals(data.getScheme()))) {
            // Started via Deep Link or App Link -> require explicit PIN entry and confirmation
            scannedQrData = data.getQueryParameter("data");
            if (scannedQrData != null && !scannedQrData.trim().isEmpty()) {
                setupJoinMode();
                promptForPinAndConfirmJoin();
                return;
            }
        }

        String mode = getIntent().getStringExtra(EXTRA_MODE);
        if (MODE_SHARE.equals(mode)) {
            setupShareMode();
        } else {
            setupJoinMode();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (flavorDelegate != null) {
            flavorDelegate.onResume(scannedQrData != null);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (flavorDelegate != null) {
            flavorDelegate.onPause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (flavorDelegate != null) {
            flavorDelegate.onDestroy();
        }
    }

    @SuppressLint("CheckResult")
    private void setupShareMode() {
        TextView instruction = findViewById(R.id.tv_onboarding_instruction);
        instruction.setText(R.string.share_pantry);

        ImageView qrView = findViewById(R.id.iv_qr_code);
        Button shareBtn = findViewById(R.id.btn_share_link);

        Dispensa targetDispensa = IntentCompat.getSerializableExtra(getIntent(), ManageDevicesActivity.PANTRY_ID, Dispensa.class);

        Single<Dispensa> dispSingle;
        if (targetDispensa != null) {
            dispSingle = Single.just(targetDispensa);
        } else {
            dispSingle = Repository.getInstance(getApplication()).getCurrentDispensaSingle();
        }

        dispSingle.subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(disp -> {
                    Schedulers.io().scheduleDirect(() -> {
                        AppDatabase db = AppDatabase.getDatabase(this);
                        JoinedPantryConfig config = db.joinedPantryConfigDao().getConfigByDispensaId(disp.id);
                        boolean isGDrive = flavorDelegate.isGDriveShare(config);
                        SharingProvider safProvider = PantrySharingService.getInstance().getProvider(SyncOnboardingHelper.PROVIDER_LOCAL_SAF);
                        SharingProvider webDavProvider = PantrySharingService.getInstance().getProvider(SyncOnboardingHelper.PROVIDER_WEBDAV);
                        String effectiveProvider = SyncOnboardingHelper.resolveEffectiveShareProvider(
                                config,
                                isGDrive,
                                safProvider != null && safProvider.isConfigured(this),
                                webDavProvider != null && webDavProvider.isConfigured(this)
                        );

                        runOnUiThread(() -> {
                            if (SyncOnboardingHelper.PROVIDER_GDRIVE.equals(effectiveProvider)) {
                                flavorDelegate.setupGDriveShareUI(disp, config, qrView, shareBtn);
                            } else if (SyncOnboardingHelper.PROVIDER_LOCAL_SAF.equals(effectiveProvider)) {
                                setupLocalSafShareUI(disp, config, qrView, shareBtn);
                            } else {
                                setupStandardShareUI(disp, config, qrView, shareBtn);
                            }
                        });
                    });
                }, throwable -> {
                    Log.e("SyncOnboarding", "Errore recupero dispensa", throwable);
                    Toast.makeText(this, "Errore recupero dispensa: " + throwable.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    @SuppressLint("CheckResult")
    private void setupLocalSafShareUI(Dispensa disp, JoinedPantryConfig config, ImageView qrView, Button shareBtn) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        String safUriStr = SyncOnboardingHelper.resolveLocalSafUri(
                config,
                prefs.getString(LocalSafSyncProviderLoader.PREF_KEY_SAF_URI, null)
        );
        if (safUriStr == null) {
            Toast.makeText(this, R.string.sync_local_saf_no_folder, Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        qrView.setVisibility(View.VISIBLE);
        if (shareBtn != null) shareBtn.setVisibility(View.VISIBLE);

        Single.fromCallable(() -> {
            String deviceId = InstallationIdProvider.getOrCreateInstallationId(this);
            String deviceName = prefs.getString(SyncManager.KEY_DEVICE_NAME, android.os.Build.MODEL);

            String remoteId = (disp.remoteId != null && !disp.remoteId.trim().isEmpty())
                    ? disp.remoteId.trim()
                    : UUID.randomUUID().toString();
            if (disp.remoteId == null || disp.remoteId.trim().isEmpty()) {
                disp.remoteId = remoteId;
                AppDatabase.getDatabase(this).dispensaDao().update(disp);
            }

            String ownerDeviceId = (disp.deviceOwnerId != null && !disp.deviceOwnerId.trim().isEmpty())
                    ? disp.deviceOwnerId.trim()
                    : deviceId;
            if (disp.deviceOwnerId == null || disp.deviceOwnerId.trim().isEmpty()) {
                disp.deviceOwnerId = ownerDeviceId;
                AppDatabase.getDatabase(this).dispensaDao().update(disp);
            }

            PairingPayload payload = LocalSafPairingHandler.createPayload(deviceName, remoteId, disp.getName(), ownerDeviceId);
            payload.version = SyncManager.CURRENT_SYNC_VERSION;

            String pairingPin = OnboardingCoordinator.generatePairingCode();
            PairingPayloadCodecImpl codec = new PairingPayloadCodecImpl(pairingPin);
            String wireData = codec.encode(payload);
            String deepLink = "https://enricofrigo.github.io/dispensa/syncjoin?data=" + android.net.Uri.encode(wireData);
            Bitmap qrBitmap = QrCodeGenerator.generate(deepLink, 512);
            return new ShareInfo(deepLink, qrBitmap, null, pairingPin);
        })
        .subscribeOn(Schedulers.io())
        .observeOn(AndroidSchedulers.mainThread())
        .subscribe(info -> {
            qrView.setImageBitmap(info.qrBitmap);
            TextView instruction = findViewById(R.id.tv_onboarding_instruction);
            if (instruction != null && info.pairingPin != null) {
                String formattedPin = info.pairingPin.substring(0, 3) + "-" + info.pairingPin.substring(3);
                instruction.setText(getString(R.string.share_pantry) + "\nPIN: " + formattedPin + "\n\n" + getString(R.string.sync_local_saf_share_hint));
            }

            if (shareBtn != null) {
                shareBtn.setOnClickListener(v -> {
                    Intent sendIntent = new Intent();
                    sendIntent.setAction(Intent.ACTION_SEND);
                    sendIntent.putExtra(Intent.EXTRA_TEXT, "Unisciti alla mia dispensa condivisa!\n\nLink: " + info.deepLink);
                    sendIntent.setType("text/plain");

                    Intent shareIntent = Intent.createChooser(sendIntent, null);
                    startActivity(shareIntent);
                });
            }

            // Prepara/verifica la struttura SAF e lo snapshot in background senza bloccare il QR
            io.reactivex.rxjava3.core.Completable.fromAction(() -> {
                String deviceId = InstallationIdProvider.getOrCreateInstallationId(this);
                String deviceName = prefs.getString(SyncManager.KEY_DEVICE_NAME, android.os.Build.MODEL);
                JoinedPantryConfig effectiveConfig = (config != null && SyncOnboardingHelper.PROVIDER_LOCAL_SAF.equals(config.providerId))
                        ? config
                        : new JoinedPantryConfig(disp.id, SyncOnboardingHelper.PROVIDER_LOCAL_SAF, null, disp.remoteId);
                if (effectiveConfig.url == null || effectiveConfig.url.trim().isEmpty()) {
                    effectiveConfig.url = safUriStr;
                }
                String pantryPath = PantrySharingService.getInstance().getPantryPath(this, disp, effectiveConfig);
                SharedFolderStore store = PantrySharingService.getInstance().createStore(this, disp, effectiveConfig);
                FolderSyncEngine ownerEngine = new FolderSyncEngine(
                        store,
                        new RoomPantryDataBridge(AppDatabase.getDatabase(this)),
                        new SyncCursorStoreImpl(this, disp.id),
                        deviceId,
                        deviceName,
                        pantryPath,
                        disp.id
                );
                ownerEngine.initializeRemoteStructure().blockingAwait();
                ownerEngine.ensureCompactedForShare();
            })
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                    () -> SyncCoordinatorImpl.getInstance(this).triggerManualSync(),
                    throwable -> {
                        Log.e("SyncOnboarding", "Errore preparazione locale SAF per QR", throwable);
                        if (!isFinishing() && !isDestroyed()) {
                            Toast.makeText(this, getString(R.string.sync_setup_error, throwable.getMessage()), Toast.LENGTH_SHORT).show();
                        }
                    }
            );
        }, throwable -> {
            Log.e("SyncOnboarding", "Errore generazione QR SAF", throwable);
            Toast.makeText(this, "Errore generazione QR: " + throwable.getMessage(), Toast.LENGTH_SHORT).show();
        });
    }

    @SuppressLint("CheckResult")
    private void setupStandardShareUI(Dispensa disp, JoinedPantryConfig config, ImageView qrView, Button shareBtn) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        SyncOnboardingHelper.WebDavShareParams params = SyncOnboardingHelper.resolveWebDavShareParams(config, prefs);
        WebDavUrlPolicy.ValidationResult urlValidation = SyncOnboardingHelper.validateWebDavUrl(params.url);
        if (urlValidation == WebDavUrlPolicy.ValidationResult.INVALID_URL) {
            Toast.makeText(this, R.string.sync_webdav_invalid_url, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        if (urlValidation == WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST) {
            Toast.makeText(this, R.string.sync_webdav_http_local_only, Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        qrView.setVisibility(View.VISIBLE);
        if (shareBtn != null) shareBtn.setVisibility(View.VISIBLE);

        Single.fromCallable(() -> {
            String deviceId = InstallationIdProvider.getOrCreateInstallationId(this);
            String deviceName = prefs.getString(SyncManager.KEY_DEVICE_NAME, android.os.Build.MODEL);

            String remoteId = (disp.remoteId != null && !disp.remoteId.trim().isEmpty())
                    ? disp.remoteId.trim()
                    : UUID.randomUUID().toString();
            if (disp.remoteId == null || disp.remoteId.trim().isEmpty()) {
                disp.remoteId = remoteId;
                AppDatabase.getDatabase(this).dispensaDao().update(disp);
            }

            String ownerDeviceId = (disp.deviceOwnerId != null && !disp.deviceOwnerId.trim().isEmpty())
                    ? disp.deviceOwnerId.trim()
                    : deviceId;
            if (disp.deviceOwnerId == null || disp.deviceOwnerId.trim().isEmpty()) {
                disp.deviceOwnerId = ownerDeviceId;
                AppDatabase.getDatabase(this).dispensaDao().update(disp);
            }

            String plainPass = CredentialCipher.decryptIfNeeded(params.password);
            String certFingerprint = WebDavCertificatePinStore.getPin(this, params.url);
            WebDavConfig webDavConfig = new WebDavConfig(
                    params.url,
                    params.username,
                    plainPass,
                    params.path,
                    params.pantryKey,
                    disp.getName(),
                    ownerDeviceId,
                    remoteId,
                    params.isShared,
                    certFingerprint
            );
            PairingPayload payload = WebDavPairingHandler.createPayload(deviceName, webDavConfig);
            payload.version = SyncManager.CURRENT_SYNC_VERSION;

            String pairingPin = OnboardingCoordinator.generatePairingCode();
            PairingPayloadCodecImpl codec = new PairingPayloadCodecImpl(pairingPin);
            String wireData = codec.encode(payload);
            String deepLink = "https://enricofrigo.github.io/dispensa/syncjoin?data=" + android.net.Uri.encode(wireData);
            Bitmap qrBitmap = QrCodeGenerator.generate(deepLink, 512);
            return new ShareInfo(deepLink, qrBitmap, null, pairingPin);
        })
        .subscribeOn(Schedulers.io())
        .observeOn(AndroidSchedulers.mainThread())
        .subscribe(info -> {
            qrView.setImageBitmap(info.qrBitmap);
            TextView instruction = findViewById(R.id.tv_onboarding_instruction);
            if (instruction != null && info.pairingPin != null) {
                String formattedPin = info.pairingPin.substring(0, 3) + "-" + info.pairingPin.substring(3);
                instruction.setText(getString(R.string.share_pantry) + "\nPIN: " + formattedPin);
            }

            if (shareBtn != null) {
                shareBtn.setOnClickListener(v -> {
                    Intent sendIntent = new Intent();
                    sendIntent.setAction(Intent.ACTION_SEND);
                    sendIntent.putExtra(Intent.EXTRA_TEXT, "Unisciti alla mia dispensa condivisa!\n\nLink: " + info.deepLink);
                    sendIntent.setType("text/plain");

                    Intent shareIntent = Intent.createChooser(sendIntent, null);
                    startActivity(shareIntent);
                });
            }

            // Prepara/verifica la struttura remota e lo snapshot in background senza bloccare la visualizzazione del QR
            io.reactivex.rxjava3.core.Completable.fromAction(() -> {
                String deviceId = InstallationIdProvider.getOrCreateInstallationId(this);
                String deviceName = prefs.getString(SyncManager.KEY_DEVICE_NAME, android.os.Build.MODEL);
                JoinedPantryConfig effectiveConfig = (config != null && SyncOnboardingHelper.PROVIDER_WEBDAV.equals(config.providerId))
                        ? config
                        : null;
                String pantryPath = PantrySharingService.getInstance().getPantryPath(this, disp, effectiveConfig);
                SharedFolderStore store = PantrySharingService.getInstance().createStore(this, disp, effectiveConfig);
                FolderSyncEngine ownerEngine = new FolderSyncEngine(
                        store,
                        new RoomPantryDataBridge(AppDatabase.getDatabase(this)),
                        new SyncCursorStoreImpl(this, disp.id),
                        deviceId,
                        deviceName,
                        pantryPath,
                        disp.id
                );
                ownerEngine.initializeRemoteStructure().blockingAwait();
                ownerEngine.ensureCompactedForShare();
            })
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                    () -> SyncCoordinatorImpl.getInstance(this).triggerManualSync(),
                    throwable -> {
                        Log.e("SyncOnboarding", "Errore preparazione remota per QR", throwable);
                        if (!isFinishing() && !isDestroyed()) {
                            Toast.makeText(this, "Errore preparazione sync: " + throwable.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    }
            );
        }, throwable -> {
            Log.e("SyncOnboarding", "Errore generazione QR", throwable);
            Toast.makeText(this, "Errore generazione QR: " + throwable.getMessage(), Toast.LENGTH_SHORT).show();
        });
    }

    public static class ShareInfo {
        public final String deepLink;
        public final Bitmap qrBitmap;
        public final String recipientEmail;
        public final String pairingPin;

        public ShareInfo(String deepLink, Bitmap qrBitmap, String recipientEmail, String pairingPin) {
            this.deepLink = deepLink;
            this.qrBitmap = qrBitmap;
            this.recipientEmail = recipientEmail;
            this.pairingPin = pairingPin;
        }
    }

    private void setupJoinMode() {
        TextView instruction = findViewById(R.id.tv_onboarding_instruction);
        instruction.setText(R.string.join_pantry);
        flavorDelegate.initScanner(scannedQrData != null);
    }

    private void promptForPinAndConfirmJoin() {
        if (scannedQrData == null) return;
        flavorDelegate.hideScanner();

        View tilPin = findViewById(R.id.til_pairing_code);
        com.google.android.material.textfield.TextInputEditText etPin = findViewById(R.id.et_pairing_code);
        Button btnConfirm = findViewById(R.id.btn_confirm_onboarding);

        if (tilPin != null) tilPin.setVisibility(View.VISIBLE);
        if (btnConfirm != null) {
            btnConfirm.setVisibility(View.VISIBLE);
            btnConfirm.setEnabled(true);
            btnConfirm.setOnClickListener(v -> {
                String enteredPin = etPin != null && etPin.getText() != null
                        ? OnboardingCoordinator.normalizePairingCode(etPin.getText().toString())
                        : "";
                if (enteredPin.length() != 6) {
                    Toast.makeText(this, R.string.sync_pairing_error, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (etPin != null) {
                    etPin.clearFocus();
                    android.view.inputmethod.InputMethodManager imm =
                            (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.hideSoftInputFromWindow(etPin.getWindowToken(), 0);
                    }
                }
                processScannedData(enteredPin);
            });
        }
    }

    @SuppressLint("CheckResult")
    private void processScannedData(String pairingPin) {
        if (scannedQrData == null) return;

        flavorDelegate.hideScanner();
        View btnConfirm = findViewById(R.id.btn_confirm_onboarding);
        if (btnConfirm != null) btnConfirm.setEnabled(false);

        new OnboardingCoordinator().joinPantry(pairingPin, scannedQrData)
            .flatMap(payload -> {
                // Check expiry (10 minutes = 600 seconds)
                long nowSec = System.currentTimeMillis() / 1000;
                if (nowSec - payload.issuedAt > 600) {
                    return Single.error(new IllegalStateException(PAIRING_EXPIRED));
                }

                String providerId = payload.providerId != null ? payload.providerId : payload.data.get("providerId");
                if ("webdav".equals(providerId)) {
                    return validateWebDavManifest(payload)
                            .flatMap(result -> {
                                if (result.status == RemoteManifestValidator.Status.FOLDER_INACCESSIBLE_OR_DELETED) {
                                    return Single.error(new IllegalStateException(FOLDER_INACCESSIBLE));
                                }
                                if (result.status == RemoteManifestValidator.Status.MANIFEST_NOT_FOUND) {
                                    return Single.error(new IllegalStateException(MANIFEST_NOT_FOUND));
                                }
                                if (result.status == RemoteManifestValidator.Status.VERSION_MISMATCH) {
                                    return Single.error(new IllegalStateException(VERSION_MISMATCH));
                                }
                                return checkDeviceAlreadyRegistered(payload);
                            })
                            .flatMap(exists -> {
                                if (exists && isPantryAlreadyJoinedLocally(payload.data.get("remoteId"), null)) {
                                    return Single.error(new IllegalStateException(DEVICE_ALREADY_REGISTERED));
                                }
                                return registerDevice(payload).map(success -> payload);
                            });
                } else if ("gdrive".equals(providerId)) {
                    return flavorDelegate.validateAndRegisterGDriveJoin(payload);
                } else if (LocalSafPairingHandler.PROVIDER_ID.equals(providerId)) {
                    return validateAndRegisterLocalSafJoin(payload);
                }
                return Single.just(payload);
            })
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .flatMap(payload -> Single.fromCallable(() -> {
                String providerId = payload.providerId != null ? payload.providerId : payload.data.get("providerId");
                String ownerId = payload.data.get("ownerDeviceId");
                String pantryName = payload.data.get("pantryName");
                String ownerName = payload.deviceName;
                String remoteId = payload.data.get("remoteId");

                Dispensa newDispensa = new Dispensa(pantryName, false);
                newDispensa.deviceOwnerId = (ownerId != null && !ownerId.trim().isEmpty()) ? ownerId.trim() : "REMOTE_OWNER";
                newDispensa.deviceOwnerName = ownerName;
                newDispensa.remoteId = remoteId;

                long id = Repository.getInstance(getApplication()).insertDispensaSync(newDispensa, true);

                JoinedPantryConfig config;
                if ("gdrive".equals(providerId)) {
                    config = new JoinedPantryConfig((int) id, "gdrive", null, remoteId);
                    config.url = payload.data.get("folderId");
                } else if (LocalSafPairingHandler.PROVIDER_ID.equals(providerId)) {
                    config = new JoinedPantryConfig((int) id, LocalSafPairingHandler.PROVIDER_ID, null, remoteId);
                    config.url = payload.data.get("safUri");
                } else {
                    config = new JoinedPantryConfig(
                            (int) id,
                            payload.data.get("url"),
                            payload.data.get("user"),
                            payload.data.get("pass"),
                            payload.data.get("path"),
                            Boolean.parseBoolean(payload.data.get("isShared")),
                            payload.data.get("pantryKey")
                    );
                    config.remotePantryId = remoteId;
                }
                Repository.getInstance(getApplication()).insertJoinedPantryConfig(config);

                SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
                String syncedIds = prefs.getString(SyncManager.SYNC_WEBDAV_SYNCED_IDS, "");
                if (syncedIds.isEmpty()) {
                    syncedIds = String.valueOf(id);
                } else {
                    syncedIds += "," + id;
                }
                prefs.edit()
                        .putString(SyncManager.SYNC_WEBDAV_SYNCED_IDS, syncedIds)
                        .putString(SyncManager.SYNC_WEBDAV_PANTRY_NAME + "_" + id, pantryName)
                        .putBoolean(SyncManager.KEY_SYNC_ENABLED, true)
                        .apply();

                String myDeviceId = InstallationIdProvider.getOrCreateInstallationId(this);
                String myDeviceName = PreferenceManager.getDefaultSharedPreferences(this)
                        .getString(SyncManager.KEY_DEVICE_NAME, android.os.Build.MODEL);

                try {
                    if ("gdrive".equals(providerId)) {
                        flavorDelegate.performGDriveEagerSync(config, (int) id, myDeviceId, myDeviceName);
                    } else if ("webdav".equals(providerId) || LocalSafPairingHandler.PROVIDER_ID.equals(providerId)) {
                        String pantryPath = PantrySharingService.getInstance().getPantryPath(this, newDispensa, config);
                        SharedFolderStore store = PantrySharingService.getInstance().createStore(this, newDispensa, config);
                        FolderSyncEngine engine = new FolderSyncEngine(
                                store,
                                new RoomPantryDataBridge(AppDatabase.getDatabase(this)),
                                new SyncCursorStoreImpl(this, (int) id),
                                myDeviceId,
                                myDeviceName,
                                pantryPath,
                                (int) id
                        );
                        engine.sync().blockingAwait();
                    }
                } catch (Exception e) {
                    Log.w("SyncOnboarding", "Initial eager pull encountered an issue; background worker will retry", e);
                }

                return payload;
            }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()))
            .subscribe(payload -> {
                SyncCoordinatorImpl.getInstance(this).applyOnboarding(payload);
                Toast.makeText(this, R.string.sync_pairing_success, Toast.LENGTH_LONG).show();
                setResult(RESULT_OK);
                finish();
            }, throwable -> {
                Log.e("SyncOnboarding", "Errore join", throwable);
                if (flavorDelegate.handleJoinError(throwable, () -> processScannedData(pairingPin))) {
                    return;
                }
                UntrustedCertificateException certErr = UntrustedCertificateException.findInCauseChain(throwable);
                if (certErr != null && certErr.getCertInfo() != null) {
                    WebDavCertInfo info = certErr.getCertInfo();
                    String qrFingerprint = null;
                    String qrUrl = null;
                    try {
                        PairingPayload decoded = new PairingPayloadCodecImpl(pairingPin).decode(scannedQrData);
                        if (decoded != null && decoded.data != null) {
                            qrFingerprint = decoded.data.get("certFingerprint");
                            qrUrl = decoded.data.get("url");
                        }
                    } catch (Exception ignored) {}
                    String targetUrl = qrUrl != null ? qrUrl : ("https://" + info.origin + "/");
                    WebDavCertTrustDialog.show(
                            this,
                            info,
                            certErr.isPinMismatch(),
                            qrFingerprint,
                            () -> {
                                WebDavCertificatePinStore.setPin(this, targetUrl, info.sha256Fingerprint);
                                WebDavClientFactory.getInstance().reset();
                                processScannedData(pairingPin);
                            },
                            () -> {
                                if (btnConfirm != null) btnConfirm.setEnabled(true);
                            }
                    );
                    return;
                }
                if (LOCAL_SAF_FOLDER_REQUIRED.equals(throwable.getMessage())) {
                    showLocalSafFolderSelectionDialog(pairingPin, false);
                    return;
                }
                if (LOCAL_SAF_PANTRY_NOT_FOUND.equals(throwable.getMessage())) {
                    showLocalSafFolderSelectionDialog(pairingPin, true);
                    return;
                }
                if (PAIRING_EXPIRED.equals(throwable.getMessage())) {
                    Toast.makeText(this, R.string.sync_pairing_expired, Toast.LENGTH_LONG).show();
                } else if (DEVICE_ALREADY_REGISTERED.equals(throwable.getMessage())) {
                    Toast.makeText(this, R.string.sync_join_device_already_registered, Toast.LENGTH_LONG).show();
                } else if (FOLDER_INACCESSIBLE.equals(throwable.getMessage())) {
                    Toast.makeText(this, R.string.sync_join_folder_inaccessible, Toast.LENGTH_LONG).show();
                } else if (MANIFEST_NOT_FOUND.equals(throwable.getMessage())) {
                    Toast.makeText(this, R.string.sync_join_manifest_not_found, Toast.LENGTH_LONG).show();
                } else if (VERSION_MISMATCH.equals(throwable.getMessage())) {
                    Toast.makeText(this, R.string.sync_join_version_mismatch, Toast.LENGTH_LONG).show();
                } else if (INVALID_WEBDAV_URL.equals(throwable.getMessage())) {
                    Toast.makeText(this, R.string.sync_webdav_invalid_url, Toast.LENGTH_LONG).show();
                } else if (WEBDAV_HTTP_LOCAL_ONLY.equals(throwable.getMessage())) {
                    Toast.makeText(this, R.string.sync_webdav_http_local_only, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, throwable.getMessage() != null ? throwable.getMessage() : getString(R.string.sync_pairing_error), Toast.LENGTH_LONG).show();
                }
                if (btnConfirm != null) btnConfirm.setEnabled(true);
                if (!PAIRING_EXPIRED.equals(throwable.getMessage())) {
                    promptForPinAndConfirmJoin();
                }
            });
    }

    private void showLocalSafFolderSelectionDialog(String pairingPin, boolean notFoundInCurrentFolder) {
        View btnConfirm = findViewById(R.id.btn_confirm_onboarding);
        new AlertDialog.Builder(this)
                .setTitle(notFoundInCurrentFolder
                        ? R.string.sync_local_saf_join_not_found_title
                        : R.string.sync_local_saf_join_select_title)
                .setMessage(notFoundInCurrentFolder
                        ? R.string.sync_local_saf_join_not_found_message
                        : R.string.sync_local_saf_join_select_message)
                .setPositiveButton(notFoundInCurrentFolder
                        ? R.string.sync_local_saf_select_other_folder
                        : R.string.sync_local_saf_select_folder, (dialog, which) -> {
                    pendingLocalSafPin = pairingPin;
                    safFolderPickerLauncher.launch(selectedJoinSafUri);
                })
                .setNegativeButton(R.string.cancel, (dialog, which) -> {
                    if (btnConfirm != null) btnConfirm.setEnabled(true);
                })
                .setOnCancelListener(dialog -> {
                    if (btnConfirm != null) btnConfirm.setEnabled(true);
                })
                .show();
    }

    private Single<PairingPayload> validateAndRegisterLocalSafJoin(PairingPayload payload) {
        return Single.fromCallable(() -> {
            LocalSafPairingHandler.LocalSafShareInfo info = LocalSafPairingHandler.parsePayload(payload);

            Uri safUri = selectedJoinSafUri;
            if (safUri == null) {
                String savedUri = PreferenceManager.getDefaultSharedPreferences(this)
                        .getString(LocalSafSyncProviderLoader.PREF_KEY_SAF_URI, null);
                if (savedUri != null && !savedUri.trim().isEmpty()) {
                    safUri = Uri.parse(savedUri.trim());
                }
            }

            if (safUri == null) {
                throw new IllegalStateException(LOCAL_SAF_FOLDER_REQUIRED);
            }

            DocumentFile rootDoc = DocumentFile.fromTreeUri(this, safUri);
            if (rootDoc == null || !rootDoc.exists() || !rootDoc.canRead() || !rootDoc.canWrite()) {
                throw new IllegalStateException(LOCAL_SAF_FOLDER_REQUIRED);
            }

            SafFolderStore store = new SafFolderStore(this, safUri);
            String pantryPath = SyncManager.getSyncPath(info.remoteId);
            RemoteManifestValidator.Result result = RemoteManifestValidator.validate(store, pantryPath);
            if (result.status == RemoteManifestValidator.Status.FOLDER_INACCESSIBLE_OR_DELETED
                    || result.status == RemoteManifestValidator.Status.MANIFEST_NOT_FOUND) {
                throw new IllegalStateException(LOCAL_SAF_PANTRY_NOT_FOUND);
            }
            if (result.status == RemoteManifestValidator.Status.VERSION_MISMATCH) {
                throw new IllegalStateException(VERSION_MISMATCH);
            }

            if (result.manifest != null
                    && (payload.data.get("ownerDeviceId") == null || payload.data.get("ownerDeviceId").trim().isEmpty())
                    && result.manifest.createdByDevice != null
                    && !result.manifest.createdByDevice.trim().isEmpty()) {
                payload.data.put("ownerDeviceId", result.manifest.createdByDevice.trim());
            }

            String deviceId = InstallationIdProvider.getOrCreateInstallationId(this);
            String devicePath = pantryPath + SyncManager.DEFAULT_DEVICES_FOLDER + deviceId + ".json";
            Boolean exists = store.exists(devicePath).blockingGet();
            if (Boolean.TRUE.equals(exists) && isPantryAlreadyJoinedLocally(info.remoteId, null)) {
                throw new IllegalStateException(DEVICE_ALREADY_REGISTERED);
            }

            String deviceName = PreferenceManager.getDefaultSharedPreferences(this)
                    .getString(SyncManager.KEY_DEVICE_NAME, android.os.Build.MODEL);
            PantryDevice device = new PantryDevice(deviceId, deviceName);
            String deviceJson = new com.google.gson.Gson().toJson(device);
            store.writeAtomic(devicePath, deviceJson.getBytes(StandardCharsets.UTF_8), null).blockingAwait();

            payload.data.put("safUri", safUri.toString());
            return payload;
        });
    }

    private String getWebDavPantryPath(PairingPayload payload) {
        String path = payload.data.get("path");
        String remoteId = payload.data.get("remoteId");
        JoinedPantryConfig dummyConfig = new JoinedPantryConfig();
        dummyConfig.providerId = SyncOnboardingHelper.PROVIDER_WEBDAV;
        dummyConfig.url = payload.data.get("url");
        dummyConfig.username = payload.data.get("user");
        dummyConfig.password = payload.data.get("pass");
        dummyConfig.path = path;
        dummyConfig.remotePantryId = remoteId;
        Dispensa dummyDisp = new Dispensa();
        dummyDisp.remoteId = remoteId;
        return PantrySharingService.getInstance().getPantryPath(this, dummyDisp, dummyConfig);
    }

    private SharedFolderStore getWebDavStore(PairingPayload payload) {
        String url = payload.data.get("url");
        String user = payload.data.get("user");
        String pass = payload.data.get("pass");
        WebDavClient client = WebDavClientFactory.getInstance().getClient(this, url, user, pass);
        return new WebDavFolderStore(client);
    }

    private void ensureValidWebDavPayloadUrl(String url) {
        WebDavUrlPolicy.ValidationResult validation = SyncOnboardingHelper.validateWebDavUrl(url);
        if (validation == WebDavUrlPolicy.ValidationResult.INVALID_URL) {
            throw new IllegalStateException(INVALID_WEBDAV_URL);
        }
        if (validation == WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST) {
            throw new IllegalStateException(WEBDAV_HTTP_LOCAL_ONLY);
        }
    }

    private Single<RemoteManifestValidator.Result> validateWebDavManifest(PairingPayload payload) {
        return Single.fromCallable(() -> {
            String url = payload.data.get("url");
            String pass = payload.data.get("pass");
            ensureValidWebDavPayloadUrl(url);
            if (pass == null) {
                return new RemoteManifestValidator.Result(RemoteManifestValidator.Status.FOLDER_INACCESSIBLE_OR_DELETED, null, -1);
            }

            String pantryPath = getWebDavPantryPath(payload);
            SharedFolderStore store = getWebDavStore(payload);
            RemoteManifestValidator.Result result = RemoteManifestValidator.validate(store, pantryPath);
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

    public boolean isPantryAlreadyJoinedLocally(String remoteId, String folderId) {
        AppDatabase db = AppDatabase.getDatabase(this);
        java.util.List<JoinedPantryConfig> configs = db.joinedPantryConfigDao().getAllConfigs();
        if (configs == null) return false;
        for (JoinedPantryConfig cfg : configs) {
            if (cfg == null) continue;
            boolean matchesFolder = folderId != null && !folderId.trim().isEmpty() && folderId.equals(cfg.url);
            boolean matchesRemote = remoteId != null && !remoteId.trim().isEmpty() && remoteId.equals(cfg.remotePantryId);
            if ((matchesFolder || matchesRemote) && db.dispensaDao().getDispensaByIdSync(cfg.dispensaId) != null) {
                return true;
            }
        }
        return false;
    }

    private Single<Boolean> checkDeviceAlreadyRegistered(PairingPayload payload) {
        return Single.fromCallable(() -> {
            String url = payload.data.get("url");
            String pass = payload.data.get("pass");
            ensureValidWebDavPayloadUrl(url);
            if (pass == null) return false;

            String pantryPath = getWebDavPantryPath(payload);
            SharedFolderStore store = getWebDavStore(payload);
            String deviceId = InstallationIdProvider.getOrCreateInstallationId(this);
            String devicePath = pantryPath + SyncManager.DEFAULT_DEVICES_FOLDER + deviceId + ".json";

            Boolean exists = store.exists(devicePath).blockingGet();
            return exists != null && exists;
        });
    }

    private Single<Boolean> registerDevice(PairingPayload payload) {
        return Single.fromCallable(() -> {
            String url = payload.data.get("url");
            String pass = payload.data.get("pass");
            ensureValidWebDavPayloadUrl(url);
            if (pass == null) return false;

            String pantryPath = getWebDavPantryPath(payload);
            SharedFolderStore store = getWebDavStore(payload);
            String deviceId = InstallationIdProvider.getOrCreateInstallationId(this);
            String deviceName = PreferenceManager.getDefaultSharedPreferences(this)
                    .getString(SyncManager.KEY_DEVICE_NAME, android.os.Build.MODEL);

            PantryDevice device = new PantryDevice(deviceId, deviceName);
            String deviceJson = new com.google.gson.Gson().toJson(device);
            String devicePath = pantryPath + SyncManager.DEFAULT_DEVICES_FOLDER + deviceId + ".json";

            store.writeAtomic(devicePath, deviceJson.getBytes(StandardCharsets.UTF_8), null).blockingAwait();
            return true;
        });
    }

    private String extractDataFromLink(String rawData) {
        if (rawData != null && (rawData.startsWith("dispensa://") || rawData.startsWith("https://enricofrigo.github.io/dispensa/syncjoin"))) {
            android.net.Uri uri = android.net.Uri.parse(rawData);
            String dataParam = uri.getQueryParameter("data");
            return dataParam != null ? dataParam : rawData;
        }
        return rawData;
    }
}
