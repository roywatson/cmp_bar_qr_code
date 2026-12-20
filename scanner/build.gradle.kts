import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// The barcode and QR scanner: a common API (ScannerSession, CameraPreview, permission,
// scan feedback) over ML Kit + CameraX, AVFoundation, and ZXing + webcam-capture.
// Explicit API mode makes every public declaration a deliberate choice, and ABI
// validation checks the result in (scanner/api/), so a change to the public API shows up
// in review. After an intended change, run ./gradlew :scanner:updateKotlinAbi.
kotlin {
    explicitApi()

    // The JVM and Android API, and the iOS API as a klib dump.
    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()

    iosArm64()
    iosSimulatorArm64()

    jvm()

    android {
        namespace = "com.roywatson.cmp_bar_qr_code.scanner"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        withHostTest {}
        optimization {
            consumerKeepRules.apply {
                publish = true
                file("consumer-rules.pro")
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.kotlinx.coroutinesCore)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.camera.core)
            implementation(libs.androidx.camera.camera2)
            implementation(libs.androidx.camera.lifecycle)
            implementation(libs.androidx.camera.view)
            implementation(libs.mlkit.barcodeScanning)
        }
        jvmMain.dependencies {
            implementation(libs.webcam.capture)
            // Native camera driver (AVFoundation on macOS, incl. Apple Silicon).
            implementation(libs.webcam.capture.driverNative)
            implementation(libs.zxing.core)
            implementation(libs.zxing.javase)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutinesTest)
        }
    }
}
