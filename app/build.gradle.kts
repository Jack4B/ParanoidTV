import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

fun getProps(propName: String): String {
    System.getenv(propName)?.takeIf { it.isNotBlank() }?.let { return it }
    val propsFile = rootProject.file("local.properties")
    if (propsFile.exists()) {
        val props = Properties()
        props.load(FileInputStream(propsFile))
        return props.getProperty(propName) ?: ""
    }
    return ""
}

val libboxAar = file("libs/libbox.aar")
val hasLibboxAar = libboxAar.exists()

if (!hasLibboxAar) {
    logger.lifecycle(
        "[ParanoidTV] app/libs/libbox.aar not found — compiling against :libbox-stub. " +
            "Drop libbox.aar (from VPN4TV/sing-box-xhttp bridge-udp) into app/libs/ for native VPN tunneling."
    )
}

android {
    namespace = "com.paranoidtv.app"
    compileSdk = 36

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    androidResources {
        localeFilters += listOf("pl", "en")
    }

    defaultConfig {
        applicationId = "com.paranoidtv.app"
        // Target devices: Leelbox L1 (Android TV 12, API 31) & Realme GT 7T (Android 15, API 35).
        minSdk = 26
        targetSdk = 36
        versionCode = 320
        versionName = "0.3.2"
        base.archivesName.set("ParanoidTV-${versionName}")

        buildConfigField("boolean", "HAS_LIBBOX_NATIVE", hasLibboxAar.toString())
        val autoConfigUrl = getProps("AUTOCONFIG_BASE_URL").replace("\"", "")
        buildConfigField("String", "AUTOCONFIG_BASE_URL", "\"$autoConfigUrl\"")

        if (hasLibboxAar) {
            ndk {
                abiFilters += listOf("armeabi-v7a", "arm64-v8a")
            }
        }
    }

    flavorDimensions += "formFactor"
    productFlavors {
        create("tv") {
            dimension = "formFactor"
            applicationId = "com.paranoidtv.app"
            buildConfigField("boolean", "IS_MOBILE_UI", "false")
            resValue("string", "app_name", "ParanoidTV")
        }
        create("mobile") {
            dimension = "formFactor"
            applicationId = "com.paranoidtv.mobile"
            buildConfigField("boolean", "IS_MOBILE_UI", "true")
            resValue("string", "app_name", "ParanoidVPN")
        }
    }

    signingConfigs {
        create("release") {
            val keystorePath = getProps("KEYSTORE_FILE")
            if (keystorePath.isNotEmpty()) {
                storeFile = file(keystorePath)
                storePassword = getProps("KEYSTORE_PASS")
                keyAlias = getProps("ALIAS_NAME")
                keyPassword = getProps("ALIAS_PASS")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (getProps("KEYSTORE_FILE").isNotEmpty()) {
                signingConfigs.getByName("release")
            } else {
                // Fallback to Android debug signing so CI & local release APKs install directly on Android TV
                signingConfigs.getByName("debug")
            }
            vcsInfo.include = false
        }
    }

    dependenciesInfo {
        includeInApk = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    // sing-box + wireproxy-awg core (native AAR when present, compile-safe stub otherwise)
    if (hasLibboxAar) {
        implementation(files("libs/libbox.aar"))
    } else {
        implementation(project(":libbox-stub"))
    }

    // AndroidX Core & Security (EncryptedSharedPreferences + Android Keystore)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Coroutines & Serialization
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")

    // Lifecycle
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")

    // Jetpack Compose + Compose for TV
    val composeBom = platform("androidx.compose:compose-bom:2025.05.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.navigation:navigation-compose:2.9.0")
    implementation("androidx.tv:tv-material:1.0.1")

    // QR code generation (local 60s LAN .conf import)
    implementation("com.google.zxing:core:3.5.3")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
