plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.icansoft.island"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.icansoft.island"
        minSdk = 31
        targetSdk = 31
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.compose.ui.tooling.preview)
    testImplementation(libs.junit)
}

// ---------------------------------------------------------------------------
// Rust core (opsional). Jika Cargo/NDK tidak tersedia, build tetap berjalan
// memakai fallback Kotlin (lihat docs/blueprint/10-rust-kotlin-integration.md).
// ---------------------------------------------------------------------------
val cargoAvailable: Boolean = try {
    val p = ProcessBuilder("cargo", "--version").redirectErrorStream(true).start()
    p.waitFor() == 0
} catch (e: Exception) {
    false
}

if (cargoAvailable) {
    val rustDir = rootProject.file("rust/island-core")
    val rustJniOut = layout.buildDirectory.dir("generated/rustJniLibs")
    val uniffiOut = layout.buildDirectory.dir("generated/uniffi/kotlin")

    val buildRustRelease = tasks.register<Exec>("buildRustRelease") {
        workingDir = rustDir
        commandLine(
            "cargo", "ndk",
            "-t", "arm64-v8a",
            "-o", rustJniOut.get().asFile.absolutePath,
            "build", "--release"
        )
        isIgnoreExitValue = false
    }

    val generateUniffiBindings = tasks.register<Exec>("generateUniffiBindings") {
        dependsOn(buildRustRelease)
        workingDir = rustDir
        commandLine(
            "cargo", "run", "--bin", "uniffi-bindgen", "--",
            "generate",
            "--library", "target/aarch64-linux-android/release/libisland_core.so",
            "--language", "kotlin",
            "--out-dir", uniffiOut.get().asFile.absolutePath,
            "--no-format"
        )
        isIgnoreExitValue = false
    }

    tasks.named("preBuild") {
        dependsOn(generateUniffiBindings)
    }

    android {
        sourceSets["main"].jniLibs.srcDir(rustJniOut)
        sourceSets["main"].kotlin.srcDir(uniffiOut)
    }
} else {
    logger.lifecycle("Cargo/Cargo-NDK tidak terdeteksi: Rust core dilewati, aplikasi memakai fallback Kotlin.")
}
