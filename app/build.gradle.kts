plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "non.finite.time.vortex"
    // 37.1 rather than 37: Compose 1.13 refuses to link against 37.0.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "non.finite.time.vortex"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        // Needed for BuildConfig.DEBUG, which gates destructive Room migrations and the debug-only
        // sample-data receiver. Off by default since AGP 8.
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
}

// Room writes its schema JSON here. Committing these files is what makes
// writing migrations possible later (stage 2 onwards).
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    // [colour] A timer's whole scheme from one seed colour (PLAN §18.1): Google's Material Color
    // Utilities, whose own Kotlin form ships only inside the view-system MDC library this app avoids.
    implementation(libs.materialkolor)
    debugImplementation(libs.androidx.compose.ui.tooling)
    // Experiment: does a Shizuku daemon outlive a force stop of the app? Debug only for now.
    debugImplementation(libs.shizuku.api)
    debugImplementation(libs.shizuku.provider)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // For MigrationTest. The -jvm variants by name: the plain coordinates resolve to the Android
    // variants here, whose SQLite native library is built for the phone and cannot load on the host JVM.
    testImplementation(libs.androidx.room.migration.jvm)
    testImplementation(libs.androidx.sqlite.bundled.jvm)
}
