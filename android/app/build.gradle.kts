plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val bittuVersionCode = maxOf(
    139,
    System.getenv("BITTU_VERSION_CODE")?.toIntOrNull() ?: 139
)

val stableKeystorePath = System.getenv("BITTU_KEYSTORE_PATH")
val stableKeystorePassword = System.getenv("BITTU_KEYSTORE_PASSWORD")
val stableKeyAlias = System.getenv("BITTU_KEY_ALIAS")
val stableKeyPassword = System.getenv("BITTU_KEY_PASSWORD")
val hasStableSigning = !stableKeystorePath.isNullOrBlank() &&
    !stableKeystorePassword.isNullOrBlank() &&
    !stableKeyAlias.isNullOrBlank() &&
    !stableKeyPassword.isNullOrBlank()

android {
    namespace = "com.bittu.ai"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bittu.ai"
        minSdk = 23
        targetSdk = 36
        versionCode = bittuVersionCode
        versionName = "1.0.$bittuVersionCode"
    }

    signingConfigs {
        create("bittuStable") {
            if (hasStableSigning) {
                storeFile = file(stableKeystorePath!!)
                storePassword = stableKeystorePassword
                keyAlias = stableKeyAlias
                keyPassword = stableKeyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            // Use the same private keystore for every distributable APK.
            // Pull-request builds can still compile with Android's temporary debug key.
            signingConfig = if (hasStableSigning) {
                signingConfigs.getByName("bittuStable")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        getByName("release") {
            isMinifyEnabled = false
            if (hasStableSigning) {
                signingConfig = signingConfigs.getByName("bittuStable")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(
            org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        )
    }
}

dependencies {
    implementation("com.github.k2-fsa.sherpa-onnx:sherpa-onnx:v1.13.8")
    testImplementation("junit:junit:4.13.2")
}
