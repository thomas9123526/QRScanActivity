package com.example.qrscanactivity;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

/**
 * A small demo screen that launches {@link QRScanActivity} and displays the
 * returned scan result. It shows exactly how a caller consumes the result.
 */
public class MainActivity extends AppCompatActivity {

    private TextView statusText;
    private TextView resultValue;

    private final ActivityResultLauncher<Intent> scanLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                Intent data = result.getData();
                if (result.getResultCode() == RESULT_OK && data != null) {
                    String text = data.getStringExtra(QRScanActivity.EXTRA_SCAN_RESULT);
                    String format = data.getStringExtra(QRScanActivity.EXTRA_SCAN_RESULT_FORMAT);
                    statusText.setText(getString(R.string.result_heading, format));
                    resultValue.setText(text);
                    resultValue.setVisibility(View.VISIBLE);
                } else {
                    statusText.setText(R.string.result_cancelled);
                    resultValue.setVisibility(View.GONE);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        statusText = findViewById(R.id.status_text);
        resultValue = findViewById(R.id.result_value);

        findViewById(R.id.scan_button).setOnClickListener(v -> launchScanner());
    }

    private void launchScanner() {
        // Launched here within the same app via its class. A separate app would
        // instead target the exported action:
        //     Intent i = new Intent(QRScanActivity.ACTION_SCAN);
        //     i.setPackage("com.example.qrscanactivity");
        Intent intent = new Intent(this, QRScanActivity.class);
        intent.putExtra(QRScanActivity.EXTRA_PROMPT_MESSAGE, getString(R.string.scan_prompt));
        scanLauncher.launch(intent);
    }
}
