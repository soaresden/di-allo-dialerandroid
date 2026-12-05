import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ---- Même numéro de version que l'appli du téléphone (lu, jamais avancé ici) ----
val verProps = Properties().apply { rootProject.file("version.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
val verDay: String = verProps.getProperty("day", "2026-01-01")
val verN = verProps.getProperty("n", "1").toInt()
val verName = "%s-%02d".format(verDay, verN)
// numéro à part sur le Play Store : le téléphone a yyMMddXX, la montre 2yyMMddXX (toujours plus haut)
val verCode = 200_000_000 + verDay.replace("-", "").drop(2).toInt() * 100 + verN

android {
    namespace = "fr.soaresden.diallo.wear"
    compileSdk = 36

    defaultConfig {
        // même identifiant que l'appli du téléphone : c'est ce qui permet à la montre de lui parler
        applicationId = "fr.soaresden.diallo"
        minSdk = 30
        targetSdk = 36
        versionCode = verCode
        versionName = verName
    }

    val ksFile = rootProject.file("keystore.properties")
    signingConfigs {
        if (ksFile.exists()) create("upload") {
            val k = Properties().apply { ksFile.inputStream().use { load(it) } }
            storeFile = rootProject.file(k.getProperty("storeFile"))
            storePassword = k.getProperty("storePassword")
            keyAlias = k.getProperty("keyAlias")
            keyPassword = k.getProperty("keyPassword")
        }
    }

    // mêmes versions que le téléphone : Di-Allô F (GitHub) et Di-Allô (Play Store)
    flavorDimensions += "dist"
    productFlavors {
        create("github") {
            dimension = "dist"
            applicationIdSuffix = ".github"
            versionNameSuffix = "f-w"   // -w : la montre (2026-12-05-01f-w)
            signingConfig = signingConfigs.getByName("debug")
        }
        create("play") {
            dimension = "dist"
            versionNameSuffix = "p-w"
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
        }
    }

    buildTypes {
        release {
            // appli montre : on réduit la taille (20 Mo sinon)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.4" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.wear.compose:compose-material:1.3.1")
    implementation("androidx.wear.compose:compose-foundation:1.3.1")
    implementation("androidx.wear.compose:compose-navigation:1.3.1")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.2.1")
    implementation("com.google.android.gms:play-services-wearable:18.1.0")
}
