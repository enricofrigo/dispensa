package eu.frigo.dispensa.scanner;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.view.PreviewView;

import java.util.function.Consumer;

/**
 * F-Droid stub for expiry-date OCR scanning.
 * Ready to be replaced by a FOSS OCR engine (e.g. Tesseract) in issue #113
 * without modifying {@code ExpiryScanActivity} or {@code ShoppingTransferActivity}.
 */
public class ExpiryDateOcrDelegate {

    public static boolean isAvailable() {
        return false;
    }

    public ExpiryDateOcrDelegate(
            @NonNull AppCompatActivity activity,
            @NonNull PreviewView previewView,
            @NonNull Consumer<Long> onDateFound) {
        // No-op until FOSS OCR is implemented (issue #113).
    }

    public void onCreate() {
        // No-op
    }

    public void startScanning() {
        // No-op
    }

    public void onDestroy() {
        // No-op
    }
}
