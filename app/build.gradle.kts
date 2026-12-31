plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "cn.jiangu.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "cn.jiangu.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("qa") {
            // The CI workflow supplies these values from protected repository
            // Actions Secrets. Never commit the keystore or credentials.
            val keystorePath = providers.environmentVariable("QA_KEYSTORE_PATH").orNull
            if (keystorePath == null) {
                // No protected QA keystore (ordinary CI): fall back to the
                // debug identity so the qa variant and its instrumentation
                // APK can be built and installed on the emulator. The
                // protected qa-signing job always supplies the stable key.
                initWith(getByName("debug"))
            } else {
                storeFile = file(keystorePath)
                storePassword = providers.environmentVariable("QA_KEYSTORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("QA_KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("QA_KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        create("qa") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".qa"
            versionNameSuffix = "-qa"
            signingConfig = signingConfigs.getByName("qa")
            // Library modules only publish debug/release variants; without a
            // fallback, qaCompileClasspath cannot resolve :core:designsystem.
            matchingFallbacks += listOf("debug")
        }
    }

    // Instrumentation tests target the co-installable qa variant
    // (cn.jiangu.app.qa), not the production package.
    testBuildType = "qa"

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:designsystem"))

    // Keep Supabase on the stable 3.8.0 line: 3.9.0 raises
    // its AndroidX Lifecycle requirement to 2.11.0 (compileSdk 37).
    implementation("io.github.jan-tennert.supabase:auth-kt:3.8.0")
    // Match the Ktor version recommended by Supabase 3.8.0.
    implementation("io.ktor:ktor-client-android:3.5.1")

    // Stable December 2025 BOM: Compose 1.10 / Material 3 1.4.
    val composeBom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.activity:activity-compose:1.12.2")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    // Instrumentation tests run against the qa variant (testBuildType),
    // so the Compose test activity manifest must be in qa too.
    add("qaImplementation", "androidx.compose.ui:ui-test-manifest")
}
