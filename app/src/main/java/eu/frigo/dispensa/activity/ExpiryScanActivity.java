package eu.frigo.dispensa.activity;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.scanner.ExpiryDateOcrDelegate;
import eu.frigo.dispensa.util.LocaleHelper;

/**
 * Shared activity for scanning an expiry date via camera OCR.
 * Delegates the actual OCR engine to {@link ExpiryDateOcrDelegate} per flavor
 * ({@code play}: ML Kit, {@code fdroid}: ready for FOSS OCR in issue #113).
 */
public class ExpiryScanActivity extends AppCompatActivity {

    public static final String EXTRA_SCANNED_EXPIRY_DATE_MS = "EXTRA_SCANNED_EXPIRY_DATE_MS";

    private ExpiryDateOcrDelegate ocrDelegate;

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    if (ocrDelegate != null) {
                        ocrDelegate.startScanning();
                    }
                } else {
                    Toast.makeText(this, R.string.err_camera, Toast.LENGTH_SHORT).show();
                    finish();
                }
            });

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LocaleHelper.applyLocaleOnCreate(this);

        if (!ExpiryDateOcrDelegate.isAvailable()) {
            finish();
            return;
        }

        setContentView(R.layout.activity_expiry_scan);

        Toolbar toolbar = findViewById(R.id.toolbar_expiry_scan);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        PreviewView previewView = findViewById(R.id.previewViewExpiryScan);
        ocrDelegate = new ExpiryDateOcrDelegate(this, previewView, timestampMs -> {
            Intent data = new Intent();
            data.putExtra(EXTRA_SCANNED_EXPIRY_DATE_MS, timestampMs);
            setResult(RESULT_OK, data);
            finish();
        });
        ocrDelegate.onCreate();

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            ocrDelegate.startScanning();
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    @Override
    protected void onDestroy() {
        if (ocrDelegate != null) {
            ocrDelegate.onDestroy();
        }
        super.onDestroy();
    }
}
