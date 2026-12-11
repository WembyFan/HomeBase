plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.homebase.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.homebase.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.3.0"
    }

    buildTypes {
        release {
            // Kept unminified: JavaMail finds its IMAP provider by reflection, and this avoids keep-rule surprises.
            isMinifyEnabled = false
            // Signed with the debug key: fine for installing on your own phone.
            signingConfig = signingConfigs.getByName("debug")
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
    packaging {
        resources {
            excludes += setOf("META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module", "META-INF/versions/**")
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    // Reads the Gmail inbox over IMAP (with an app password) for the inbox scan.
    implementation("com.sun.mail:android-mail:1.6.8")

    testImplementation("junit:junit:4.13.2")
    // A throwaway local IMAP server, so the inbox scan is tested without a real mailbox.
    testImplementation("com.icegreen:greenmail:1.6.15")
}
