plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystore: String? = System.getenv("PHONOSCOPE_KEYSTORE")

android {
    namespace = "io.github.andreiculeva.phonoscope"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.andreiculeva.phonoscope"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("PHONOSCOPE_KEYSTORE_PASSWORD")
            keyAlias = "phonoscope"
            keyPassword = System.getenv("PHONOSCOPE_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = true }
    androidResources { noCompress += listOf("ttf") }
    testOptions { unitTests.isReturnDefaultValues = true }
    lint {
        abortOnError = true
        checkReleaseBuilds = false
        textReport = true
        textOutput = file("stdout")
        // The unlock permissions can only be granted from a computer, which is the point of them
        disable += listOf("ProtectedPermissions", "OldTargetApi", "GradleDependency", "AndroidGradlePluginVersion")
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    testImplementation(kotlin("test-junit"))
}
