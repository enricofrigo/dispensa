package eu.frigo.dispensa.activity;

import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Objects;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.sync.SyncOnboardingHelper;
import eu.frigo.dispensa.sync.WebDavCertTrustDialog;
import eu.frigo.dispensa.sync.core.engine.SyncCoordinatorImpl;
import eu.frigo.dispensa.sync.core.engine.SyncDiagnosticLog;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.webdav.client.UntrustedCertificateException;
import eu.frigo.dispensa.sync.webdav.client.WebDavCertInfo;
import eu.frigo.dispensa.sync.webdav.client.WebDavCertificatePinStore;
import eu.frigo.dispensa.sync.webdav.client.WebDavClient;
import eu.frigo.dispensa.sync.webdav.client.WebDavClientFactory;
import eu.frigo.dispensa.sync.webdav.client.WebDavUrlPolicy;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;
import okhttp3.Response;

public class SyncWebDavConfigActivity extends AppCompatActivity {

    private TextInputEditText urlEdit, userEdit, passEdit, pathEdit;
    private TextInputLayout userLayout, passLayout;
    private MaterialSwitch sharedModeSwitch;
    private Button saveBtn;
    private ProgressBar progressBar;
    private View pinnedCertLayout;
    private TextView pinnedCertText;
    private Button removePinBtn;
    private String savedPassword;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sync_config);

        MaterialToolbar toolbar = findViewById(R.id.toolbar_sync_config);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            }
        }

        urlEdit = findViewById(R.id.edit_webdav_url);
        userEdit = findViewById(R.id.edit_webdav_user);
        userLayout = findViewById(R.id.til_webdav_user);
        sharedModeSwitch = findViewById(R.id.switch_webdav_shared_mode);
        passEdit = findViewById(R.id.edit_webdav_pass);
        passLayout = findViewById(R.id.til_webdav_pass);
        pathEdit = findViewById(R.id.edit_webdav_path);
        saveBtn = findViewById(R.id.btn_save_sync_config);
        progressBar = findViewById(R.id.progress_sync_config);
        pinnedCertLayout = findViewById(R.id.layout_webdav_pinned_cert);
        pinnedCertText = findViewById(R.id.tv_webdav_pinned_cert);
        removePinBtn = findViewById(R.id.btn_webdav_remove_pin);

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        urlEdit.setText(prefs.getString(SyncManager.KEY_WEBDAV_URL, ""));
        userEdit.setText(prefs.getString(SyncManager.KEY_WEBDAV_USER, ""));

        savedPassword = prefs.getString(SyncManager.KEY_WEBDAV_PASS, "");
        passEdit.setText(savedPassword);

        pathEdit.setText(prefs.getString(SyncManager.KEY_WEBDAV_PATH, SyncManager.DEFAULT_PATH));

        boolean isShared = prefs.getBoolean(SyncManager.KEY_WEBDAV_MODE_SHARED, false);
        sharedModeSwitch.setChecked(isShared);
        userLayout.setVisibility(isShared ? View.GONE : View.VISIBLE);

        sharedModeSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            userLayout.setVisibility(isChecked ? View.GONE : View.VISIBLE);
        });

        updatePasswordToggle(savedPassword);
        passEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updatePasswordToggle(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        updatePinnedCertUi();
        urlEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                updatePinnedCertUi();
            }
        });
        if (removePinBtn != null) {
            removePinBtn.setOnClickListener(v -> {
                String currentUrl = urlEdit.getText() != null ? urlEdit.getText().toString().trim() : "";
                WebDavCertificatePinStore.removePin(this, currentUrl);
                WebDavClientFactory.getInstance().reset();
                updatePinnedCertUi();
                Toast.makeText(this, R.string.sync_webdav_cert_pin_removed, Toast.LENGTH_SHORT).show();
            });
        }

        saveBtn.setOnClickListener(v -> startSetupFlow());

        View openGuideBtn = findViewById(R.id.btn_webdav_open_guide);
        if (openGuideBtn != null) {
            openGuideBtn.setOnClickListener(v -> SyncOnboardingHelper.openSyncDocs(this, SyncOnboardingHelper.PROVIDER_WEBDAV));
        }
    }

    private void updatePinnedCertUi() {
        if (pinnedCertLayout == null || pinnedCertText == null) return;
        String currentUrl = urlEdit.getText() != null ? urlEdit.getText().toString().trim() : "";
        String pin = WebDavCertificatePinStore.getPin(this, currentUrl);
        if (pin != null && !pin.isEmpty()) {
            String shortPin = pin.length() > 17 ? pin.substring(0, 17) + "…" : pin;
            pinnedCertText.setText(getString(R.string.sync_webdav_cert_pinned_status, shortPin));
            pinnedCertLayout.setVisibility(View.VISIBLE);
        } else {
            pinnedCertLayout.setVisibility(View.GONE);
        }
    }

    private void updatePasswordToggle(String currentText) {
        if (currentText.equals(savedPassword) && !currentText.isEmpty()) {
            passLayout.setEndIconMode(TextInputLayout.END_ICON_NONE);
        } else {
            passLayout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        }
    }

    private void setUILocked(boolean locked) {
        urlEdit.setEnabled(!locked);
        userEdit.setEnabled(!locked);
        passEdit.setEnabled(!locked);
        pathEdit.setEnabled(!locked);
        sharedModeSwitch.setEnabled(!locked);
        saveBtn.setEnabled(!locked);
        progressBar.setVisibility(locked ? View.VISIBLE : View.GONE);
    }

    @SuppressLint("CheckResult")
    private void startSetupFlow() {
        String url = Objects.requireNonNull(urlEdit.getText()).toString().trim();
        boolean isShared = sharedModeSwitch.isChecked();
        String user = isShared ? "" : Objects.requireNonNull(userEdit.getText()).toString().trim();
        String pass = Objects.requireNonNull(passEdit.getText()).toString().trim();
        String path = pathEdit.getText() != null ? pathEdit.getText().toString().trim() : "";

        if (url.isEmpty() || (!isShared && user.isEmpty()) || pass.isEmpty()) {
            Toast.makeText(this, R.string.warn_mandatory_fields, Toast.LENGTH_SHORT).show();
            return;
        }

        WebDavUrlPolicy.ValidationResult urlValidation = WebDavUrlPolicy.validate(url);
        if (urlValidation == WebDavUrlPolicy.ValidationResult.INVALID_URL) {
            Toast.makeText(this, R.string.sync_webdav_invalid_url, Toast.LENGTH_LONG).show();
            return;
        }
        if (urlValidation == WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST) {
            Toast.makeText(this, R.string.sync_webdav_http_local_only, Toast.LENGTH_LONG).show();
            return;
        }

        setUILocked(true);

        WebDavClient client = WebDavClientFactory.getInstance().getClient(this, url, user, pass);

        // Validazione credenziali (semplice propfind sulla root o path base)
        SyncDiagnosticLog.init(this);
        Single.fromCallable(() -> {
            try (Response response = client.propfind("")) {
                int code = response.code();
                if (!(response.isSuccessful() || code == 207 || code == 404)) {
                    SyncDiagnosticLog.warn("WebDavConfig", "Connection test rejected: HTTP " + code);
                }
                return response.isSuccessful() || code == 207 || code == 404; // 404 is ok, means path doesn't exist yet but credentials work
            }
        })
        .subscribeOn(Schedulers.io())
        .observeOn(AndroidSchedulers.mainThread())
        .subscribe(valid -> {
            if (valid) {
                save(url, user, pass, path, isShared);
                SyncManager.getInstance().getOrInitProvider(this)
                        .subscribe(provider -> {
                            SyncCoordinatorImpl.getInstance(this).triggerManualSync();
                            Toast.makeText(this, R.string.sync_webdav_config_saved, Toast.LENGTH_SHORT).show();
                            finish();
                        }, throwable -> {
                            Log.e("SyncConfig", "Failed to init provider", throwable);
                            Toast.makeText(this, R.string.sync_setup_saved, Toast.LENGTH_SHORT).show();
                            finish();
                        });
            } else {
                setUILocked(false);
                Toast.makeText(this, R.string.sync_webdav_invalid_credentials, Toast.LENGTH_LONG).show();
            }
        }, throwable -> {
            UntrustedCertificateException certErr = UntrustedCertificateException.findInCauseChain(throwable);
            if (certErr != null && certErr.getCertInfo() != null) {
                setUILocked(false);
                WebDavCertInfo info = certErr.getCertInfo();
                WebDavCertTrustDialog.show(
                        this,
                        info,
                        certErr.isPinMismatch(),
                        null,
                        () -> {
                            WebDavCertificatePinStore.setPin(this, url, info.sha256Fingerprint);
                            WebDavClientFactory.getInstance().reset();
                            updatePinnedCertUi();
                            startSetupFlow();
                        },
                        () -> {}
                );
                return;
            }
            setUILocked(false);
            Log.e("SyncConfig", "Setup failed", throwable);
            SyncDiagnosticLog.error("WebDavConfig", "Connection test failed", throwable);
            String msg = throwable.getMessage() != null ? throwable.getMessage() : "";
            Toast.makeText(this, getString(R.string.sync_webdav_connection_error, msg), Toast.LENGTH_LONG).show();
        });
    }

    private void save(String url, String user, String pass, String path, boolean isShared) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        prefs.edit()
                .putString(SyncManager.KEY_WEBDAV_URL, url)
                .putString(SyncManager.KEY_WEBDAV_USER, user)
                .putString(SyncManager.KEY_WEBDAV_PASS, pass)
                .putString(SyncManager.KEY_WEBDAV_PATH, path)
                .putBoolean(SyncManager.KEY_WEBDAV_MODE_SHARED, isShared)
                .putBoolean(SyncManager.KEY_SYNC_ENABLED, true)
                .apply();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}

