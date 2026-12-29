import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Signing values come from the environment (CI) or from keystore.properties (local, not in Git).
val signingFile = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun signingValue(name: String): String? =
    providers.environmentVariable(name).orNull?.ifBlank { null } ?: signingFile.getProperty(name)

// Runs the device tests against the shrunk release build: ./gradlew connectedReleaseAndroidTest -PtestRelease
val testRelease = providers.gradleProperty("testRelease").isPresent

android {
    namespace = "id.nggr.hourboost"
    compileSdk = 36

    defaultConfig {
        applicationId = "id.nggr.hourboost"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val keystorePath = signingValue("HOURBOOST_KEYSTORE")
    if (keystorePath != null) {
        signingConfigs.create("release") {
            storeFile = rootProject.file(keystorePath)
            storePassword = signingValue("HOURBOOST_KEYSTORE_PASSWORD")
            keyAlias = signingValue("HOURBOOST_KEY_ALIAS")
            keyPassword = signingValue("HOURBOOST_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            if (testRelease) {
                signingConfig = signingConfigs.getByName("debug")
                proguardFile("proguard-device-test.pro")
                testProguardFile("proguard-test-apk.pro")
            }
        }
    }
    if (testRelease) testBuildType = "release"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        localeFilters += "en"
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/INDEX.LIST",
                "/META-INF/DEPENDENCIES",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*",
                "/META-INF/versions/**/OSGI-INF/MANIFEST.MF",
                // Schema sources that the generated protobuf classes do not read at run time.
                "**/*.proto",
            )
        }
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
        // Versions are pinned to the set that JavaSteam 1.8.0 was built with. See docs/RESEARCH.md.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.javasteam)
    implementation(libs.okhttp)
    implementation(libs.protobuf.java)
    implementation(libs.bouncycastle)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
