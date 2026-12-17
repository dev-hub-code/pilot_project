plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

import java.util.Properties

/** -PsealeaseApiUrl=… overrides the address for every build type. */
fun apiUrl(buildType: String): String =
    (findProperty("sealeaseApiUrl") ?: findProperty("sealeaseApiUrl$buildType")) as String

fun properties(file: File): Properties? =
    file.takeIf { it.isFile }?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

/** android/version.properties, raised by release.sh. */
val appVersion = properties(rootProject.file("version.properties")) ?: error("android/version.properties is missing")

/**
 * The release signing key, outside the repository (.secrets/ is never committed). Every update must be signed with the
 * same key, or Android refuses to install it over the app people have: keep the key and its passwords backed up.
 *   storeFile=/absolute/path/sealease-release.jks
 *   storePassword=…   keyAlias=sealease   keyPassword=…
 * Without it, release builds come out unsigned (fine for checking that the build works, not for publishing).
 */
val releaseSigning = properties(rootProject.file("../.secrets/android-release.properties"))

/** Where installed apps look for a newer release; empty turns the check off. -PsealeaseUpdateUrl=… overrides it. */
fun updateUrl(default: String): String = (findProperty("sealeaseUpdateUrl") as String?) ?: default

android {
    namespace = "com.sealease.app"
    // 37.2: the Compose libraries need at least 37.1 to compile against.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.sealease.app"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersion.getProperty("VERSION_CODE").toInt()
        versionName = appVersion.getProperty("VERSION_NAME")
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = file(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "API_URL", "\"${apiUrl("Debug")}\"")
            buildConfigField("String", "UPDATE_URL", "\"${updateUrl("")}\"")
            // Plain HTTP only to the local backend, and only in debug builds (see network_security_config_debug).
            manifestPlaceholders["networkSecurityConfig"] = "@xml/network_security_config_debug"
        }
        // A debug build for a phone on the same Wi-Fi as the developer's computer:
        //   ./gradlew assembleLan -PsealeaseApiUrlLan=http://192.168.1.19:8080/
        // Plain HTTP is allowed (to the computer's address) and the app asks for the local-network permission.
        create("lan") {
            initWith(getByName("debug"))
            matchingFallbacks += "debug"
            val url = (findProperty("sealeaseApiUrl") ?: findProperty("sealeaseApiUrlLan") ?: "http://localhost:8080/") as String
            buildConfigField("String", "API_URL", "\"$url\"")
            buildConfigField("String", "UPDATE_URL", "\"${updateUrl("")}\"")
            manifestPlaceholders["networkSecurityConfig"] = "@xml/network_security_config_lan"
        }
        release {
            buildConfigField("String", "API_URL", "\"${apiUrl("Release")}\"")
            buildConfigField("String", "UPDATE_URL", "\"${updateUrl("https://www.sealease.in/downloads/android.json")}\"")
            signingConfig = signingConfigs.findByName("release")
            manifestPlaceholders["networkSecurityConfig"] = "@xml/network_security_config_debug"
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    // Online payments (UPI, net banking, card): the gateway's own checkout, as on the website.
    implementation(libs.razorpay.checkout)
    constraints {
        implementation(libs.razorpay.standard.core) {
            version { strictly(libs.versions.razorpay.standard.core.get()) }
            because("checkout asks for latest.integration, which would change the app with every Razorpay release")
        }
    }

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
}
