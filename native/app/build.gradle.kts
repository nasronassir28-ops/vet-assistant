plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.vetassistant.app"
    compileSdk = 34
    defaultConfig {
        // نفس معرّف التطبيق القديم ليحلّ محلّه عند التثبيت (التوقيع بالمفتاح الدائم نفسه في CI)
        applicationId = "com.vetassistant.app"
        minSdk = 24
        targetSdk = 34
        val build = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1
        // أعلى من نسخة Capacitor القديمة حتى يقبل النظام التحديث فوقها
        versionCode = 1000 + build
        versionName = "2.0.$build"
    }
    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
