plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}
// v0.9.39: Firebase OPSIONAL. google-services.json TIDAK PERNAH di-commit (lihat .gitignore);
// plugin hanya diterapkan bila berkas ada lokal (atau ditulis CI dari secret
// GOOGLE_SERVICES_JSON_BASE64). Build fork tanpa Firebase tetap sukses & lolos semua tes.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.novera.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.novera.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 41
        versionName = "0.9.40"
        vectorDrawables { useSupportLibrary = true }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Keystore DEBUG tetap (bukan rahasia; password default 'android'; HANYA untuk build debug) agar APK dari tiap run CI
    // bertanda tangan sama -> dapat meng-update aplikasi terpasang tanpa uninstall. Rilis memakai GitHub Secrets (Milestone 9).
    // Bila berkas tidak ada, AGP otomatis memakai keystore debug bawaan (tidak gagal build).
    signingConfigs {
        getByName("debug") {
            val fixedDebugKeystore = file("debug.keystore")
            if (fixedDebugKeystore.exists()) {
                storeFile = fixedDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            // M7: rilis TIDAK boleh debuggable (dijaga tools/check_room_safety.py).
            isDebuggable = false
            isMinifyEnabled = false
            // v0.9.9: APK rilis ditandatangani keystore debug TETAP agar bisa memperbarui
            // aplikasi terpasang tanpa uninstall (distribusi via GitHub Release; Secrets
            // untuk keystore rilis resmi tetap di Milestone 9).
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        // v0.9.39: util notifikasi hybrid (AlarmPlanner, GreetingEngine, HijriDates,
        // NotificationDispatcher...) memakai java.time penuh — LocalDate, ZonedDateTime,
        // Instant, bahkan HijrahChronology. java.time bawaan baru tersedia sejak API 26,
        // padahal minSdk 24. Core library desugaring menjadikannya JALAN di API 24–25
        // (bukan sekadar membisukan lint NewApi), sehingga alarm & sapaan tidak crash
        // pada perangkat Android 7.0/7.1.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // BuildConfig dipakai layar Tentang untuk membaca `versionName` (tidak di-hardcode).
    buildFeatures { viewBinding = false; buildConfig = true } // prototype memakai findViewById eksplisit agar mudah ditelusuri

    // Robolectric dipakai tes Room/DataStore di JVM (CI utama), bukan emulator.
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    packaging {
        resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1")
        // M7: berkas probe debug Kotlin tidak ikut ke APK rilis.
        resources.excludes += "DebugProbesKt.bin"
    }
}

ksp {
    // Schema Room (v2 sejak v0.9.23) diekspor dan diunggah CI sebagai artifact. Jangan commit schema palsu.
    arg("room.schemaLocation", "$projectDir/schemas")
}

// ====== Splash sinematik: pastikan video tersedia sebelum resource diproses ======
// Menjalankan tools/assemble_splash.sh (rakit part base64 / unduh URL dari
// tools/splash_video/SOURCE_URLS). Gagal keras bila sha256 tidak cocok — APK tidak
// pernah berisi video splash yang rusak. Jalan otomatis di CI maupun build lokal
// (terhubung ke preBuild, jadi tidak perlu mengubah workflow CI).
val assembleSplashVideo by tasks.registering(Exec::class) {
    group = "build"
    description = "Menyiapkan res/raw/novera_splash.mp4 (rakit part base64 / unduh URL + verifikasi sha256)"
    workingDir = rootDir
    commandLine("bash", "tools/assemble_splash.sh")
}
tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(assembleSplashVideo)
}

dependencies {
    // v0.9.39: runtime desugared java.time untuk minSdk 24 (wajib saat
    // isCoreLibraryDesugaringEnabled = true; lihat compileOptions di atas).
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // v0.9.35: DocumentFile untuk validasi folder SAF (izin dicabut terdeteksi jelas).
    implementation("androidx.documentfile:documentfile:1.0.1")

    // M1 — persistensi offline-first. TIDAK ada fallbackToDestructiveMigration di kode.
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // M2: repeatOnLifecycle untuk status simpan editor (lifecycle-safe).
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    // v0.9.35: auto-backup ZIP periodik yang tahan restart (WorkManager).
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    // Identitas visual: AndroidX SplashScreen API untuk SplashActivity.
    implementation("androidx.core:core-splashscreen:1.0.1")
    // v0.9.39: FCM Topics (notifikasi online real-time). Aman tanpa google-services.json:
    // TopicSubscriber & NoveraFirebaseMessagingService memakai try/catch penuh.
    implementation("com.google.firebase:firebase-messaging:24.0.1")

    // M6 — Media3: satu engine pemutaran (ExoPlayer) + MediaSessionService + kontrol UI.
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    testImplementation("junit:junit:4.13.2")
    // org.json ASLI untuk tes JVM (stub android.jar melempar "not mocked") —
    // dipakai tes MusicYt (pilihan stream audio) dan parser lain di masa depan.
    testImplementation("org.json:json:20231013")
    // Room in-memory + DataStore persistence diuji di JVM lewat Robolectric.
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.5.0")

    // Tes instrumentasi (UI) — dijalankan di emulator lewat workflow manual 'Android instrumented tests'.
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:core:1.5.0")
    // Group yang benar = androidx.test.espresso. Commit bump v0.9.39 (33850f9) salah
    // mengubahnya menjadi "androidx.test:espresso:espresso-core" (artifact tidak ada
    // di Maven Central/Google) sehingga resolve debugAndroidTestCompileClasspath gagal
    // dan Android CI run #245 merah pada langkah assembleDebugAndroidTest / lintDebug,
    // sementara Release (hanya assembleRelease) tetap hijau. Dikembalikan persis
    // seperti v0.9.38 yang CI-nya hijau.
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation("androidx.room:room-testing:2.6.1")
}
