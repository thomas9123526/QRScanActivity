package com.example.qrscanactivity;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Size;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.zxing.Result;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A self-contained, reusable QR-code scanner built on a <b>custom camera</b>
 * (CameraX) and the bundled offline ZXing library.
 *
 * <h3>Using it from another app</h3>
 * This activity is exported. Another application can launch it and receive the
 * scan result back through {@code onActivityResult} /
 * {@code registerForActivityResult}:
 *
 * <pre>{@code
 * Intent intent = new Intent("com.example.qrscanactivity.SCAN");
 * intent.setPackage("com.example.qrscanactivity");
 * // optional: intent.putExtra(QRScanActivity.EXTRA_PROMPT_MESSAGE, "Scan a ticket");
 * startActivityForResult(intent, REQUEST_SCAN);
 * }</pre>
 *
 * On success the result {@link Intent} carries:
 * <ul>
 *   <li>{@link #EXTRA_SCAN_RESULT} — the decoded text</li>
 *   <li>{@link #EXTRA_SCAN_RESULT_FORMAT} — the barcode format, e.g. {@code "QR_CODE"}</li>
 * </ul>
 */
public class QRScanActivity extends AppCompatActivity {

    /** Intent action other apps can use to launch this scanner. */
    public static final String ACTION_SCAN = "com.example.qrscanactivity.SCAN";

    /** Optional input extra (String): a prompt shown above the scan window. */
    public static final String EXTRA_PROMPT_MESSAGE = "PROMPT_MESSAGE";

    /** Output extra (String) on RESULT_OK: the decoded QR-code text. */
    public static final String EXTRA_SCAN_RESULT = "SCAN_RESULT";

    /** Output extra (String) on RESULT_OK: the barcode format name. */
    public static final String EXTRA_SCAN_RESULT_FORMAT = "SCAN_RESULT_FORMAT";

    /** Output extra (String) on RESULT_CANCELED: why scanning could not start. */
    public static final String EXTRA_ERROR_MESSAGE = "ERROR_MESSAGE";

    /** Delay before returning, so the success animation has time to play. */
    private static final long RESULT_DELAY_MS = 850L;

    private PreviewView previewView;
    private ScannerOverlayView overlayView;
    private TextView resultText;
    private ImageButton torchButton;

    private ExecutorService cameraExecutor;
    private QrCodeAnalyzer analyzer;
    private Camera camera;
    private boolean torchOn;

    /** Guards against handling more than one decoded result. */
    private boolean handled;

    private final ActivityResultLauncher<String> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                } else {
                    finishWithError(getString(R.string.error_camera_permission));
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_qr_scan);

        previewView = findViewById(R.id.preview_view);
        overlayView = findViewById(R.id.overlay_view);
        resultText = findViewById(R.id.result_text);
        torchButton = findViewById(R.id.torch_button);
        TextView promptText = findViewById(R.id.prompt_text);
        ImageButton closeButton = findViewById(R.id.close_button);

        // Let the caller override the on-screen prompt.
        String prompt = getIntent().getStringExtra(EXTRA_PROMPT_MESSAGE);
        if (prompt != null && !prompt.trim().isEmpty()) {
            promptText.setText(prompt);
        }

        closeButton.setOnClickListener(v -> cancelScan());
        torchButton.setOnClickListener(v -> toggleTorch());

        cameraExecutor = Executors.newSingleThreadExecutor();

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    /** Asynchronously obtain the camera provider, then bind the use cases. */
    private void startCamera() {
        final ListenableFuture<ProcessCameraProvider> future =
                ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                bindUseCases(future.get());
            } catch (Exception e) {
                finishWithError(getString(R.string.error_camera_start));
            }
        }, ContextCompat.getMainExecutor(this));
    }

    /** Wire up the preview + frame-analysis use cases to this activity's lifecycle. */
    private void bindUseCases(@NonNull ProcessCameraProvider cameraProvider) {
        Preview preview = new Preview.Builder().build();
        preview.setSurfaceProvider(previewView.getSurfaceProvider());

        // ~720p analysis frames: a good balance of decode range vs. speed.
        ResolutionSelector resolutionSelector = new ResolutionSelector.Builder()
                .setResolutionStrategy(new ResolutionStrategy(new Size(1280, 720),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                .build();

        ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                .setResolutionSelector(resolutionSelector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build();

        analyzer = new QrCodeAnalyzer(result -> runOnUiThread(() -> onQrDecoded(result)));
        imageAnalysis.setAnalyzer(cameraExecutor, analyzer);

        try {
            cameraProvider.unbindAll();
            camera = cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA,
                    preview, imageAnalysis);
            torchButton.setVisibility(
                    camera.getCameraInfo().hasFlashUnit() ? View.VISIBLE : View.GONE);
        } catch (Exception e) {
            finishWithError(getString(R.string.error_camera_bind));
        }
    }

    /** Called on the UI thread once a QR code has been decoded. */
    private void onQrDecoded(@NonNull Result result) {
        if (handled) {
            return;
        }
        handled = true;
        if (analyzer != null) {
            analyzer.stop();
        }

        // Play the "recognised" animation and give haptic feedback.
        overlayView.showSuccess();
        resultText.setText(result.getText());
        resultText.setVisibility(View.VISIBLE);
        vibrate();

        final String text = result.getText();
        final String format = result.getBarcodeFormat() != null
                ? result.getBarcodeFormat().name() : "QR_CODE";

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Intent data = new Intent();
            data.putExtra(EXTRA_SCAN_RESULT, text);
            data.putExtra(EXTRA_SCAN_RESULT_FORMAT, format);
            setResult(RESULT_OK, data);
            finish();
        }, RESULT_DELAY_MS);
    }

    private void toggleTorch() {
        if (camera == null || !camera.getCameraInfo().hasFlashUnit()) {
            return;
        }
        torchOn = !torchOn;
        camera.getCameraControl().enableTorch(torchOn);
        torchButton.setImageResource(torchOn ? R.drawable.ic_torch_on : R.drawable.ic_torch_off);
        torchButton.setSelected(torchOn);
    }

    private void vibrate() {
        Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(140, VibrationEffect.DEFAULT_AMPLITUDE));
        } else {
            vibrator.vibrate(140);
        }
    }

    /** User dismissed the scanner — return RESULT_CANCELED. */
    private void cancelScan() {
        setResult(RESULT_CANCELED);
        finish();
    }

    /** Camera could not be started — report the reason back to the caller. */
    private void finishWithError(@NonNull String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        Intent data = new Intent();
        data.putExtra(EXTRA_ERROR_MESSAGE, message);
        setResult(RESULT_CANCELED, data);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (analyzer != null) {
            analyzer.stop();
        }
        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }
        super.onDestroy();
    }
}
