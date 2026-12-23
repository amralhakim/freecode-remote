plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
    alias(libs.plugins.screenshot)
}
android {
    namespace = "dev.freecode.remote"
    compileSdk = 37
    experimentalProperties["android.experimental.enableScreenshotTest"] = true
    defaultConfig {
        applicationId = "dev.freecode.remote"
        minSdk = 26
        targetSdk = 37
        versionCode = 6
        versionName = "1.5"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation(platform(libs.bom))
    implementation(libs.material)
    implementation(libs.foundation)
    implementation(libs.activity)
    implementation(libs.navigation)
    implementation(libs.store)
    implementation(libs.okhttp)
    implementation(libs.scanner)
    screenshotTestImplementation(platform(libs.bom))
    screenshotTestImplementation("com.android.tools.screenshot:screenshot-validation-api:0.0.1-alpha16")
    screenshotTestImplementation("androidx.compose.ui:ui-tooling")
}
