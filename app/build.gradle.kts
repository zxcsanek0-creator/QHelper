plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val minor = System.getenv("VERSION_MINOR")?.toIntOrNull() ?: 0

android {
    namespace = "app.helper"
    compileSdk = 35
    defaultConfig { applicationId = "app.qhelper"; minSdk = 30; targetSdk = 35; versionCode = minor + 1; versionName = "1.$minor" }
    signingConfigs { getByName("debug") {
        storeFile = file("debug.p12"); storeType = "pkcs12"
        storePassword = "android"; keyAlias = "k"; keyPassword = "android"
    } }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
}
