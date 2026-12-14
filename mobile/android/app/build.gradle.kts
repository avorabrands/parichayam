import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Firebase config is optional at build time so the project compiles before Firebase is set up.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

fun props(name: String) = Properties().apply {
    val f = rootProject.file(name)
    if (f.exists()) f.inputStream().use { load(it) }
}
val localProps = props("local.properties")
val keystoreProps = props("keystore.properties")

android {
    namespace = "com.parichayam.cafe"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.parichayam.cafe"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.0.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val mapsKey = localProps.getProperty("MAPS_API_KEY", "")
        manifestPlaceholders["MAPS_API_KEY"] = mapsKey
        buildConfigField("boolean", "MAPS_ENABLED", mapsKey.isNotBlank().toString())
        // Truecaller one-tap login: client id from sdk-console.truecaller.com (public, not a secret)
        val truecallerId = localProps.getProperty("TRUECALLER_CLIENT_ID", "")
        manifestPlaceholders["TRUECALLER_CLIENT_ID"] = truecallerId
        buildConfigField("boolean", "TRUECALLER_ENABLED", truecallerId.isNotBlank().toString())
        buildConfigField("String", "TRUECALLER_CLIENT_ID", "\"$truecallerId\"")
        buildConfigField("String", "FUNCTIONS_REGION", "\"asia-south1\"")
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
            // Truecaller client ids are per package: the real app (com.parichayam.cafe) needs its own.
            // Until TRUECALLER_CLIENT_ID_RELEASE is set, the release app hides the Truecaller button.
            val tcRelease = localProps.getProperty("TRUECALLER_CLIENT_ID_RELEASE", "")
            manifestPlaceholders["TRUECALLER_CLIENT_ID"] = tcRelease
            buildConfigField("boolean", "TRUECALLER_ENABLED", tcRelease.isNotBlank().toString())
            buildConfigField("String", "TRUECALLER_CLIENT_ID", "\"$tcRelease\"")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        // Fast test build to share before Play: optimised like release, but signed with the
        // debug key and the same app id as debug, so login, maps and Firebase keep working.
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-preview"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            // Same package as debug, so it uses the debug Truecaller client id.
            val tcDebug = localProps.getProperty("TRUECALLER_CLIENT_ID", "")
            manifestPlaceholders["TRUECALLER_CLIENT_ID"] = tcDebug
            buildConfigField("boolean", "TRUECALLER_ENABLED", tcDebug.isNotBlank().toString())
            buildConfigField("String", "TRUECALLER_CLIENT_ID", "\"$tcDebug\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.navigation:navigation-compose:2.9.0")
    implementation("androidx.datastore:datastore-preferences:1.1.7")

    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // Applies Compose's built-in startup/scroll profiles on install, so first launches aren't janky.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    implementation(platform("com.google.firebase:firebase-bom:33.16.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.firebase:firebase-storage")
    implementation("com.google.firebase:firebase-analytics")

    implementation("com.razorpay:checkout:1.6.41")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // SMS User Consent: fills in the login code from our own SMS sender, no SMS permission needed
    implementation("com.google.android.gms:play-services-auth-api-phone:18.2.0")
    implementation("com.truecaller.android.sdk:truecaller-sdk:3.3.0")
    // Sign in with Google (Credential Manager)
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.maps.android:maps-compose:6.4.1")
    implementation("com.google.android.play:app-update-ktx:2.1.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
