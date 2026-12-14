plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.studenthelper.app.core.network"
    compileSdk = 37

    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            val debugApiUrl = (project.findProperty("EXAMSAATHI_DEBUG_API_URL") as? String)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "http://192.168.31.178:4000/api/v1/"
            buildConfigField("String", "API_BASE_URL", "\"$debugApiUrl\"")
        }
        release {
            val releaseApiUrl = (project.findProperty("EXAMSAATHI_API_BASE_URL") as? String)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "https://api.examsaathi.in/api/v1/"
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiUrl\"")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.logging)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.truth)
}
