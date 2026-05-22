# QRScanActivity

A small Android app (Java) that provides a **reusable, custom-camera QR-code
scanner activity**. It does **not** use a pre-built scanner UI — the camera
screen, the highlighted scan window, the animations and the result handling are
all implemented here. Decoding is done with **ZXing, bundled offline** inside
the project.

## Features

- **Custom camera activity** (`QRScanActivity`) built on **CameraX** — no
  third-party scanner Activity is used.
- **Centered highlight area**: a dimmed scrim with a clear square scan window,
  framed by teal corner brackets.
- **Scanning animation**: a glowing scan line sweeps up and down the window.
- **"Recognised" animation**: on a successful decode the brackets turn green,
  a green flash fades out, and the device gives a short vibration.
- **Returns the result via `Intent`** so any other app/module can launch this
  activity and read the scanned value.
- **ZXing is fully offline** — the complete ZXing `core` library **source**
  (v3.5.3, Apache-2.0, 238 `.java` files) is vendored into
  `app/src/main/java/com/google/zxing/` and compiled together with the app. No
  ZXing artifact is fetched from the network.
- Java only. `minSdk 24`, `targetSdk 34`.

## Project layout

```
app/
 └─ src/main/
     ├─ AndroidManifest.xml
     ├─ java/
     │   ├─ com/google/zxing/           ← ZXing core SOURCE, vendored (Apache-2.0)
     │   └─ com/example/qrscanactivity/
     │       ├─ QRScanActivity.java     ← the reusable custom camera + result
     │       ├─ ScannerOverlayView.java ← highlight window + animations
     │       ├─ QrCodeAnalyzer.java     ← CameraX frame → ZXing decoding
     │       └─ MainActivity.java       ← demo screen that launches the scanner
     └─ res/ ...
```

## Building

This project was created in Android Studio.

1. Open the `QRScanActivity` folder in **Android Studio**.
2. Let it sync — Android Studio creates `local.properties` (the SDK path) and
   downloads Gradle 8.7 automatically.
3. Run the **app** configuration on a device or emulator with a camera.

> **JDK note:** the Android Gradle Plugin requires a **JDK 17 or 21**. This
> machine's command-line Java is 25, which the toolchain does not support, so
> building with `./gradlew` from a terminal will fail. Build from Android
> Studio (it uses its own bundled JDK), or, in
> *Settings → Build, Execution, Deployment → Build Tools → Gradle*, set
> **Gradle JDK** to a bundled JDK 17/21.

## Using QRScanActivity from another app/module

`QRScanActivity` is `exported`, so a separate application can launch it and get
the result back.

```java
// In the caller:
ActivityResultLauncher<Intent> scan = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), result -> {
    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
        String text   = result.getData().getStringExtra("SCAN_RESULT");
        String format = result.getData().getStringExtra("SCAN_RESULT_FORMAT");
        // use the scanned value...
    }
});

Intent intent = new Intent("com.example.qrscanactivity.SCAN");
intent.setPackage("com.example.qrscanactivity");
// optional prompt shown above the scan window:
intent.putExtra("PROMPT_MESSAGE", "Scan the product code");
scan.launch(intent);
```

Within this same app, `MainActivity` shows the simpler in-app form
(`new Intent(this, QRScanActivity.class)`).

### Result contract

| Extra key            | When           | Meaning                              |
|----------------------|----------------|--------------------------------------|
| `SCAN_RESULT`        | `RESULT_OK`    | The decoded QR-code text             |
| `SCAN_RESULT_FORMAT` | `RESULT_OK`    | Barcode format name, e.g. `QR_CODE`  |
| `ERROR_MESSAGE`      | `RESULT_CANCELED` | Set only if the camera failed to start |

`RESULT_CANCELED` with no extras means the user dismissed the scanner.

## Why the ZXing source is vendored

The requirement is for ZXing to work **offline**, with "all the material in the
project". Rather than a pre-built JAR, the complete official ZXing `core`
library **source** (release `zxing-3.5.3`, Apache License 2.0 — 238 `.java`
files spanning `qrcode`, `common`, `aztec`, `datamatrix`, `oned`, `pdf417`,
`maxicode`, `multi`, `client`) is vendored under:

```
app/src/main/java/com/google/zxing/
```

It is compiled from source together with the app — `app/build.gradle` has **no
ZXing dependency at all**, so resolving ZXing never touches a network
repository. (The AndroidX/CameraX libraries are still normal Gradle
dependencies and are fetched on first sync.)

To update ZXing later, replace the contents of `com/google/zxing/` with the
`core/src/main/java/com/google/zxing/` tree from a newer ZXing release.
