import java.util.Properties
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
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
        versionCode = 5
        versionName = "2.3.0"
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

    // The language is chosen in the app, so every package has to contain all of them.
    bundle { language { enableSplit = false } }

    androidResources {
        localeFilters += listOf("en", "in") // "in" is Android's name for Indonesian.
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
    implementation(libs.zxing)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

/** Fails when a library is in the app but not named on the About screen and in the notices. */
tasks.register("checkSources") {
    val names = mapOf(
        "androidx." to "AndroidX", "org.jetbrains.kotlin:" to "Kotlin",
        "org.jetbrains.kotlinx:kotlinx-coroutines" to "kotlinx.coroutines",
        "org.jetbrains.kotlinx:kotlinx-serialization" to "kotlinx.serialization",
        "org.jetbrains.kotlinx:kotlinx-io" to "kotlinx-io", "org.jetbrains:annotations" to "JetBrains Annotations",
        "com.squareup.okhttp3:" to "OkHttp", "com.squareup.okio:" to "Okio", "io.ktor:" to "Ktor",
        "in.dragonbra:javasteam" to "JavaSteam", "com.google.protobuf:" to "Protocol Buffers",
        "org.bouncycastle:" to "Bouncy Castle", "org.apache.commons:commons-lang3" to "Apache Commons Lang",
        "com.google.zxing:" to "ZXing", "org.slf4j:" to "SLF4J", "org.jspecify:" to "JSpecify", "com.google.guava:listenablefuture" to "ListenableFuture",
        "com.android.tools:desugar_jdk_libs" to "desugar_jdk_libs",
    )
    val modules = listOf("releaseRuntimeClasspath", "coreLibraryDesugaring").map { name ->
        configurations.named(name).flatMap { it.incoming.resolutionResult.rootComponent }
    }
    val texts = files("src/main/java/id/nggr/hourboost/ui/settings/AboutScreen.kt", "src/main/res/raw/third_party_notices.txt")
    inputs.files(texts)
    doLast {
        val found = sortedSetOf<String>()
        fun visit(component: ResolvedComponentResult) {
            component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach {
                val id = it.selected.moduleVersion ?: return@forEach
                if (found.add("${id.group}:${id.name}")) visit(it.selected)
            }
        }
        modules.forEach { visit(it.get()) }
        val missing = found.filter { module ->
            val name = names.entries.firstOrNull { module.startsWith(it.key) }?.value
            name == null || texts.any { name !in it.readText() }
        }
        check(missing.isEmpty()) { "Not credited: $missing" }
        println("${found.size} libraries are credited")
    }
}
