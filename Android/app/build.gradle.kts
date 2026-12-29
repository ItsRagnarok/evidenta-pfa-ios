plugins { id("com.android.application"); kotlin("plugin.compose") }

/** Valori din mediu sau din gradle.properties; fără SERVER, aplicația merge doar pe telefon, fără cont. */
fun valoare(nume: String) = (System.getenv(nume) ?: findProperty(nume) as String?).orEmpty()

android {
    namespace = "ro.evidentapfa.app"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "ro.tincont.app"
        minSdk = 28
        targetSdk = 37
        versionCode = valoare("VERSIUNE").toIntOrNull() ?: 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Numele aplicației înregistrate la Google și dacă serverul poate trimite coduri pe email.
        buildConfigField("String", "GOOGLE_CLIENT", "\"${valoare("GOOGLE_CLIENT")}\"")
        buildConfigField("boolean", "COD_EMAIL", "${valoare("COD_EMAIL").isNotEmpty()}")
        buildConfigField("String", "SERVER", "\"${valoare("SERVER")}\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    androidResources { localeFilters += "ro" }
    signingConfigs {
        if (valoare("SEMNATURA_FISIER").isNotEmpty()) create("lansare") {
            storeFile = file(valoare("SEMNATURA_FISIER")); storePassword = valoare("SEMNATURA_PAROLA"); keyAlias = "evidenta"; keyPassword = valoare("SEMNATURA_PAROLA")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "reguli.pro")
            // Fără cheia de lansare, semnătura de test: bună doar pentru probe pe emulator.
            signingConfig = signingConfigs.findByName("lansare") ?: signingConfigs.getByName("debug")
            val procesor = valoare("PROCESOR") // „x86_64” pentru emulatoarele de pe calculator
            if (valoare("TOATE_PROCESOARELE").isEmpty()) ndk { abiFilters += if (procesor.isEmpty()) listOf("arm64-v8a", "armeabi-v7a") else listOf(procesor) }
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "3g"; it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2"); it.systemProperty("robolectric.graphicsMode", "NATIVE"); it.systemProperty("capturi", rootProject.file("capturi").path) } } }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    lint { checkReleaseBuilds = false; disable += "MissingTranslation" }
}
kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }

dependencies {
    implementation(project(":core"))
    val bom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.biometric:biometric:1.4.0")
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("androidx.browser:browser:1.10.0")
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.2.1")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")
    for (c in listOf("testImplementation", "androidTestImplementation")) {
        c(bom); c("androidx.compose.ui:ui-test-junit4"); c("androidx.test.ext:junit:1.3.0"); c("junit:junit:4.13.2")
    }
    testImplementation("org.robolectric:robolectric:4.18.1")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
