package eu.frigo.dispensa.scanner;

import android.util.Log;
import android.util.Size;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.util.DateConverter;
import eu.frigo.dispensa.util.ExpiryDateParser;

/**
 * Play-flavor OCR delegate using CameraX + ML Kit Text Recognition.
 * Mirrors the contract implemented as a stub in {@code src/fdroid} (ready for issue #113).
 */
public class ExpiryDateOcrDelegate {

    private final AppCompatActivity activity;
    private final PreviewView previewView;
    private final Consumer<Long> onDateFound;

    private ExecutorService cameraExecutor;
    private TextRecognizer textRecognizer;
    private boolean found = false;

    public static boolean isAvailable() {
        return true;
    }

    public ExpiryDateOcrDelegate(
            @NonNull AppCompatActivity activity,
            @NonNull PreviewView previewView,
            @NonNull Consumer<Long> onDateFound) {
        this.activity = activity;
        this.previewView = previewView;
        this.onDateFound = onDateFound;
    }

    public void onCreate() {
        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        cameraExecutor = Executors.newSingleThreadExecutor();
    }

    public void startScanning() {
        found = false;
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(activity);
        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();
                bindCamera(cameraProvider);
            } catch (ExecutionException | InterruptedException e) {
                Toast.makeText(activity, activity.getString(R.string.err_camera), Toast.LENGTH_SHORT).show();
                Log.e("ExpiryDateOcr", "Failed to start camera", e);
            }
        }, ContextCompat.getMainExecutor(activity));
    }

    @androidx.annotation.OptIn(markerClass = androidx.camera.core.ExperimentalGetImage.class)
    private void bindCamera(@NonNull ProcessCameraProvider cameraProvider) {
        Preview preview = new Preview.Builder().build();
        preview.setSurfaceProvider(previewView.getSurfaceProvider());

        CameraSelector cameraSelector = new CameraSelector.Builder()
                .requireLensFacing(CameraSelector.LENS_FACING_BACK)
                .build();

        ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                .setTargetResolution(new Size(1280, 720))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build();

        imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
            if (found || imageProxy.getImage() == null) {
                imageProxy.close();
                return;
            }
            InputImage image = InputImage.fromMediaImage(
                    imageProxy.getImage(),
                    imageProxy.getImageInfo().getRotationDegrees());
            textRecognizer.process(image)
                    .addOnSuccessListener(visionText -> {
                        if (found) {
                            return;
                        }
                        String raw = visionText.getText();
                        String parsed = ExpiryDateParser.parseExpiryDateFullOnly(raw);
                        Long ts = parsed != null ? DateConverter.parseDisplayDateToTimestampMs(parsed) : null;
                        if (ts != null && ts > 0L) {
                            found = true;
                            activity.runOnUiThread(() -> onDateFound.accept(ts));
                        }
                    })
                    .addOnCompleteListener(task -> imageProxy.close());
        });

        try {
            cameraProvider.unbindAll();
            cameraProvider.bindToLifecycle(activity, cameraSelector, preview, imageAnalysis);
        } catch (Exception e) {
            Log.e("ExpiryDateOcr", "Failed to bind camera use cases", e);
        }
    }

    public void onDestroy() {
        if (textRecognizer != null) {
            textRecognizer.close();
        }
        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }
    }
}
