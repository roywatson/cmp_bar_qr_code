# Compose Multiplatform Barcode and QR Scanner

A Compose Multiplatform barcode and QR code scanner for Android, iOS, and desktop, using each platform's native camera and detector behind one small common API.

The scanning screen is written once, in common Compose code, and contains no platform code. Underneath it, Android uses ML Kit with CameraX, iOS uses AVFoundation, and the desktop JVM uses ZXing with webcam-capture. The goal is to show where a cross-platform camera feature can be shared and where it shouldn't be: the contract, the debouncing, the error model, the permission flow, and the tests are common, while the camera, the detector, the threading, and the scan feedback are native.

The project has three parts:

- **`scanner`** - the scanner as a library module: a common API (`ScannerSession`, `CameraPreview`, camera permission, scan feedback) with an implementation for each platform. It is built in explicit API mode, and its public API is checked in and verified by the build.
- **`shared`** - the app's UI (`App`, `ScannerScreen`), written once against the scanner's API, plus the iOS framework entry point.
- **`androidApp`, `iosApp`, `desktopApp`** - thin platform shells that host the shared UI.

The app scans continuously, shows the latest result with its symbology, and offers three toggles: **QR only**, **Torch** (when the camera has one), and **Beep**. Each new scan is confirmed with a vibration and an optional tone.

There is no dependency injection framework, no navigation library, and no third-party scanning SDK. The project keeps those out of the way so the camera and detector code on each platform is easy to follow.

---

## Running the project

### Prerequisites

- **IDE:** Android Studio or IntelliJ IDEA with the Kotlin Multiplatform plugin. The project uses AGP 9.4.1, so the IDE must support AGP 9.4.
- **JDK:** a JDK 17 or newer to launch Gradle. The build itself runs on JDK 21, which Gradle downloads if it isn't installed (see `gradle/gradle-daemon-jvm.properties`).
- **Android SDK:** platform 37 (the project compiles against SDK 37).
- **iOS:** a Mac with Xcode. The app targets iOS 18.2 and later.

Clone the repository and open the root folder in your IDE. The first Gradle sync downloads dependencies and can take several minutes.

The quickest way to run any of the apps is the run configurations in the IDE's toolbar. The command-line equivalents are below.

### Android

A physical device is the best target. The Android Emulator works too: its virtual camera shows a simulated scene, or it can use your computer's webcam (set in the AVD's advanced settings).

Build and install the debug build on a connected device:

```bash
./gradlew :androidApp:installDebug
```

Or build the APK only:

```bash
./gradlew :androidApp:assembleDebug
```

The app asks for camera permission on first launch.

Release builds are shrunk with R8. To try one, build it and sign it with any key. The debug keystore works for local testing:

```bash
./gradlew :androidApp:assembleRelease
apksigner sign --ks ~/.android/debug.keystore --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android \
    --out app-release.apk androidApp/build/outputs/apk/release/androidApp-release-unsigned.apk
adb install -r app-release.apk
```

(`apksigner` is in the Android SDK's `build-tools` folder.) Testing a release build matters here: the scanner module ships an R8 keep rule for an ML Kit issue that only appears in shrunk builds.

The app supports Android 7.0 (`minSdk 24`) and later.

### iOS

Open `iosApp/iosApp.xcodeproj` in Xcode.

To run on a device, Xcode needs your Apple development team. Create `iosApp/Configuration/Local.xcconfig` containing:

```
TEAM_ID=<your Apple team ID>
```

The file is gitignored, so your team ID stays on your machine. The team ID is also appended to the bundle identifier, so your build doesn't clash with anyone else's.

Select the `iosApp` scheme and your device, then Run. The first build runs Gradle to compile the shared Kotlin code into a framework, which takes a few minutes. Later builds are incremental.

The iOS Simulator has no camera. The app builds and runs there, but after the permission prompt it shows "No camera available on this device." That is the expected error path, and a quick way to see it.

### Desktop

```bash
./gradlew :desktopApp:run
```

For development with Compose Hot Reload:

```bash
./gradlew :desktopApp:hotRun --auto
```

On macOS, the system asks for camera access the first time the camera opens. Under `gradlew run`, the request is made on behalf of the terminal or IDE that launched it. If access was refused, the app says so and points to **System Settings → Privacy & Security → Camera**, where the terminal or IDE can be allowed.

To build a native installer (`.dmg` on macOS, `.msi` on Windows, `.deb` on Linux) for the current OS:

```bash
./gradlew :desktopApp:packageDistributionForCurrentOS
```

The packaged macOS app includes its own camera usage description, so macOS asks on behalf of the app itself.

The desktop camera was developed and tested on an Apple Silicon Mac. Windows and Linux use the camera driver's Nokhwa backend, and weren't part of this project's testing.

### Something to scan

Any barcode or QR code will do. Product packaging has EAN-13 and UPC-A codes, and an online generator shown on a second screen covers the rest. Scanning the same code with "QR only" on and off is a quick way to see the format sets at work.

This project was tested extensively on all three platforms with codes from [barcode-maker.com](https://barcode-maker.com/Qrcode). Many thanks to its creators for making such a useful free resource available. Being able to make a test code in seconds, display it on one screen, and scan it with a phone or a webcam made testing much faster.

---

## Permissions

Each platform gates the camera differently, and the scanner normalizes the differences behind `CameraPermissionController`, with three states: `Granted`, `Denied`, and `NotDetermined`.

**Android.** The scanner module's own manifest declares what it needs, so an app using it declares nothing:

```xml
<uses-permission android:name="android.permission.CAMERA"/>
<uses-permission android:name="android.permission.VIBRATE"/>
<uses-feature android:name="android.hardware.camera.any" android:required="false"/>
```

The camera is optional: on a device without one, the screen says so. Android can ask again after one refusal, but not after a second. The controller tracks that, so the screen offers "Allow camera access" while the system can still ask, and "Open settings" once it can't.

**iOS.** `Info.plist` carries `NSCameraUsageDescription`. iOS asks exactly once; after a refusal, the screen offers "Open settings."

**Desktop.** Windows and Linux don't gate the camera per app. macOS does, but it asks by itself the first time the camera opens, so the desktop controller always reports `Granted`, and a refusal shows up as a camera error with a hint pointing to System Settings.

The permission screen asks automatically once, and remembers that across recreation, so rotating an Android phone while the system dialog is showing doesn't ask a second time.

---

## What this demonstrates

### One contract, three native pipelines

`ScannerSession` is the whole common contract: a hot `Flow<Barcode>` of results, live-settable `formats` and `torchOn`, observable `torchAvailable` and `cameraError`, and `start()`/`stop()`. `rememberScannerSession()` and `CameraPreview()` are `expect` composables with an `actual` per platform. Common code never sees a platform type.

### Barcode or QR is a format set

`BarcodeFormat` lists every symbology at least one engine can decode. `CommonFormats` (the default) is what every platform decodes, `PlatformFormats` is everything the current platform decodes, and `QrOnly` is QR codes only. Each platform has one mapping file (`MlKitMapping.kt`, `AvMapping.kt`, `ZxingMapping.kt`), with exhaustive `when` expressions, so adding a format fails to compile until every platform decides what it means.

### Making the engines agree

- **UPC-A:** iOS reports UPC-A symbols as EAN-13 with a leading zero. The iOS session converts them back, so all three platforms report the same thing.
- **Several codes in view:** desktop uses ZXing's `GenericMultipleBarcodeReader`, so it finds every code in a frame, as ML Kit and AVFoundation do.
- **Repeats:** detectors report a code on every frame. The common `distinctWithin` operator emits each code once while it stays in view, tracking several codes independently, with an injectable `TimeSource` for testing.

### Android: CameraX and ML Kit

The camera is bound once. A format change swaps only the ML Kit detector, so the preview doesn't restart. Frames are analyzed off the main thread, and released on the thread that finishes decoding, so a busy main thread can't hold the camera's few buffers. A `CameraState` observer reports errors after binding, such as another app taking the camera, and reapplies the torch each time the camera reopens, because CameraX turns it off when the app goes to the background. The back camera is preferred, with a fallback to any available camera for devices that have only a front or USB one.

### iOS: AVFoundation

All capture-session work runs on a serial queue, as Apple recommends. The metadata output's types are only ever widened, never narrowed, because changing them on a running session rebuilds the pipeline and flashes the preview; results are filtered by the requested formats instead. The preview layer is rotated to match the interface, including 180° turns that don't trigger layout. Runtime errors and interruptions are observed and mapped to `CameraError`, and the session restarts after a media-services reset.

### Desktop: webcam-capture and ZXing

The JVM has no camera API, so frames come from webcam-capture. Its default driver loads an Intel-only macOS library, so a native driver is installed instead, which works on Apple Silicon. A stopped capture run is joined before the next one opens the webcam, because the blocking frame call ignores cancellation. The preview is mirrored, like any video-call app; ZXing decodes the original frame.

### Errors as data

`CameraError` is a sealed type: `NoCamera`, `OpenFailed`, `Stopped`, and `InUse`. The platform layer produces no user-facing text. The UI maps each case to a string resource, and each platform logs the error with its cause to its own log.

### Native scan feedback

`ScanFeedback` confirms each scan the way each platform expects:

- **Android:** a double pulse tagged as a notification vibration, and a short tone on the media stream, played only when the ringer is in normal mode.
- **iOS:** Compose's confirm haptic, and a short system sound that respects the silent switch.
- **Desktop:** a short synthesized tone, because the system alert sound reads as an error.

### Lifecycle, state, and accessibility

The camera runs while the screen is started (`LifecycleStartEffect`) and stops when the session leaves the composition. The toggles and the latest result survive rotation (`rememberSaveable`, with a small `Saver` for the result). The result text is selectable, so it can be copied, and long values scroll. New results and camera errors are announced by screen readers (live regions). The theme follows the system's light or dark setting.

### A library module with a checked API

`:scanner` uses `explicitApi()`, so every public declaration is deliberate, and Kotlin's ABI validation checks its public API into `scanner/api/`. Release builds are shrunk with R8, and the module ships a consumer keep rule for ML Kit, whose `firebase-components` dependency publishes an incomplete one.

---

## Incorporating this into your project

The UI in `shared` is a sample screen. The reusable part is the `scanner` module:

- **`Scanner.kt`** - `ScannerSession`, `CameraError`, `rememberScannerSession()`, `CameraPreview()`
- **`Model.kt`** - `BarcodeFormat`, `CommonFormats`, `PlatformFormats`, `QrOnly`, `Barcode`
- **`Flows.kt`** - `distinctWithin`, the debouncing operator
- **`Permission.kt`** - `CameraPermissionController` and `rememberCameraPermissionController()`
- **`ScanFeedback.kt`** - `ScanFeedback` and `rememberScanFeedback()`

Using it from Compose looks like this:

```kotlin
val session = rememberScannerSession(initialFormats = CommonFormats)
LifecycleStartEffect(session) {
    session.start()
    onStopOrDispose { session.stop() }
}
LaunchedEffect(session) {
    session.results.distinctWithin(2.seconds).collect { barcode -> /* use it */ }
}
CameraPreview(session, Modifier.fillMaxSize())
```

`ScannerScreen.kt` is a complete example, including permissions, errors, the toggles, and scan feedback.

This is not intended to be a general-purpose scanning library. If you bring the code into a production app, review the camera selection, the preview resolution for your codes, the permission UX, and the feedback behavior for your product.

---

## Running the tests

The scanner's tests run on each platform it targets. The UI tests run on the desktop JVM against fakes, with no device or emulator.

| What | Command | Covers |
|---|---|---|
| Desktop scanner tests | `./gradlew :scanner:jvmTest` | common debouncing, ZXing format mapping, decoding every code in generated QR images |
| Android scanner tests | `./gradlew :scanner:testAndroidHostTest` | common debouncing, ML Kit format mapping, CameraX error mapping |
| iOS scanner tests | `./gradlew :scanner:iosSimulatorArm64Test` | common debouncing, AVFoundation format mapping, UPC-A normalization, interruption and error mapping |
| UI tests | `./gradlew :shared:jvmTest` | the scanning screen and the permission screen |

The iOS tests need a Mac with Xcode. The Android tests are host tests and run on the JVM, without a device.

To run every scanner test the machine can build, plus the API check:

```bash
./gradlew :scanner:check
```

The UI tests drive the real `ScannerScreen` and `PermissionGate` with a fake scanner session, a recording scan-feedback fake, and a fake permission controller. They cover showing results, confirming each new scan once, the Beep toggle, format changes, the torch chip, every camera error, starting and stopping the camera, keeping the result across recreation, and each of the permission screen's decisions.

The scanner's public API is checked in under `scanner/api/`. `./gradlew :scanner:check` fails if it changes. After an intended change, update the dumps and commit them with the code:

```bash
./gradlew :scanner:updateKotlinAbi
```

Android lint:

```bash
./gradlew :androidApp:lintDebug
```

The camera pipelines themselves need real hardware. The most important validation for this project is still scanning codes on physical phones and a real webcam, including a release build on Android.

---

## Project structure

```
scanner/                                   # The scanner library module
  api/                                     # Checked-in public API dumps
  consumer-rules.pro                       # R8 keep rule shipped to apps
  src/
    commonMain/.../scanner/
      Scanner.kt                           # ScannerSession, CameraError, expect composables
      Model.kt                             # BarcodeFormat, format sets, Barcode
      Flows.kt                             # distinctWithin debouncing
      Permission.kt                        # CameraPermissionController
      ScanFeedback.kt                      # ScanFeedback
    androidMain/
      AndroidManifest.xml                  # Camera and vibrate permissions
      .../scanner/
        Scanner.android.kt                 # CameraX + ML Kit session and preview
        MlKitMapping.kt                    # Formats <-> ML Kit
        Permission.android.kt              # Runtime permission controller
        ScanFeedback.android.kt            # Vibrator and ToneGenerator
    iosMain/.../scanner/
      Scanner.ios.kt                       # AVCaptureSession and preview view
      AvMapping.kt                         # Formats <-> AVFoundation, error mapping
      Permission.ios.kt                    # AVCaptureDevice authorization
      ScanFeedback.ios.kt                  # Haptic and system sound
    jvmMain/.../scanner/
      Scanner.jvm.kt                       # webcam-capture + ZXing session and preview
      ZxingMapping.kt                      # Formats <-> ZXing
      Permission.jvm.kt                    # Always granted (see Permissions)
      ScanFeedback.jvm.kt                  # Synthesized tone
    commonTest/, androidHostTest/, iosTest/, jvmTest/

shared/                                    # The app's UI
  src/
    commonMain/
      kotlin/.../App.kt                    # Theme and permission screen
      kotlin/.../ScannerScreen.kt          # The scanning screen
      composeResources/values/strings.xml  # UI strings
    iosMain/.../MainViewController.kt      # iOS entry point
    jvmTest/                               # UI tests

androidApp/                                # Android app shell
iosApp/                                    # Xcode project and SwiftUI shell
desktopApp/                                # Desktop app shell and packaging
```

---

## Tech stack

| | |
|---|---|
| Language | Kotlin 2.4.21 |
| UI framework | Compose Multiplatform 1.12.2 with Material 3 |
| Android camera and detector | CameraX 1.7.0, ML Kit barcode scanning 17.3.0 |
| iOS camera and detector | AVFoundation |
| Desktop camera and detector | webcam-capture 0.3.12 with webcam-capture-driver-native 1.3.1, ZXing 3.6.0 |
| Android Gradle Plugin | 9.4.1 |
| Gradle | 9.9.4 |
| Android min SDK | 24 |
| Android compile / target SDK | 37 / 36 |
| iOS deployment target | 18.2 |
| Tests | kotlin.test, kotlinx-coroutines-test, Compose UI Test |

---

## About

Before Roy Watson wrote a line of Android code, he was programming the propellant management system for NASA's Delta launch vehicles, building radiation detection software for Los Alamos and Sandia National Laboratories, and developing embedded vision systems for IBM's autonomous vehicle research. After 30+ years as a systems developer, he approaches Android differently than most.

Over the past 16 years he has specialized in Android, staying current with every major evolution of the platform: Kotlin, Jetpack Compose, and now Compose Multiplatform (KMP) for iOS, Desktop, and Web. Recent clients include the New York Public Library, Auddia, Bechtel, and Goodyear. When performance work requires dropping into C/C++, SIMD intrinsics, or custom memory management, he does not hand it off.

His personal published apps have accumulated 70,000+ Android downloads (4.5-star) and 207,000+ iOS downloads (4.6-star). He studied Physics and Mathematics at Purdue University and is a member of Mensa International.

This project is part of a series of public examples demonstrating current Android and Compose Multiplatform architecture and patterns. The series begins with [Android Custom Theme](https://github.com/roywatson/android_custom_theme) and [Compose Multiplatform Custom Theme](https://github.com/roywatson/cmp_custom_theme), which build a complete custom theming system from first principles. Subsequent projects introduce [Dependency Injection with Koin](https://github.com/roywatson/cmp_di_koin), [DataStore Preferences](https://github.com/roywatson/cmp_di_koin_datastore_prefs), [HTTP networking with Ktor](https://github.com/roywatson/cmp_ktor), [Custom JVM Titlebars](https://github.com/roywatson/cmp_jvm_custom_titlebar), [Compose Multiplatform WebView](https://github.com/roywatson/cmp_webview), and [Android BLE Tools](https://github.com/roywatson/android_ble_tools). This project returns to Compose Multiplatform with a feature that has to work on three very different camera stacks: barcode and QR scanning, with native detectors behind one shared screen.

Questions, corrections, or suggestions are welcome. Reach out through [roywatson.app](https://www.roywatson.app) or directly at rwatson@roywatson.com.

Available for contract and full-time engagements - [roywatson.app](https://www.roywatson.app)

[roywatson.app](https://www.roywatson.app) | [linkedin.com/in/roywatson3](https://linkedin.com/in/roywatson3) | [github.com/roywatson](https://github.com/roywatson)
