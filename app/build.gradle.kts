import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun localProp(name: String): String =
    localProps.getProperty(name, "")
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")

fun rawLocalProp(name: String): String =
    localProps.getProperty(name, "").trim()

android {
    namespace = "com.example.memoapp"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.memoapp"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.4.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "LOCAL_DEEPSEEK_API_KEY", "\"\"")
        buildConfigField("String", "LOCAL_DEEPSEEK_BASE_URL", "\"\"")
        buildConfigField("String", "LOCAL_DEEPSEEK_MODEL", "\"\"")
        buildConfigField("String", "LOCAL_VISION_API_KEY", "\"\"")
        buildConfigField("String", "LOCAL_VISION_BASE_URL", "\"\"")
        buildConfigField("String", "LOCAL_VISION_MODEL", "\"\"")
    }

    val releaseStoreFile = rawLocalProp("memo.release.storeFile")
    val hasReleaseSigning = releaseStoreFile.isNotBlank() && file(releaseStoreFile).exists()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = rawLocalProp("memo.release.storePassword")
                keyAlias = rawLocalProp("memo.release.keyAlias")
                keyPassword = rawLocalProp("memo.release.keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "LOCAL_DEEPSEEK_API_KEY", "\"${localProp("memo.deepseek.apiKey")}\"")
            buildConfigField("String", "LOCAL_DEEPSEEK_BASE_URL", "\"${localProp("memo.deepseek.baseUrl")}\"")
            buildConfigField("String", "LOCAL_DEEPSEEK_MODEL", "\"${localProp("memo.deepseek.model")}\"")
            buildConfigField("String", "LOCAL_VISION_API_KEY", "\"${localProp("memo.vision.apiKey")}\"")
            buildConfigField("String", "LOCAL_VISION_BASE_URL", "\"${localProp("memo.vision.baseUrl")}\"")
            buildConfigField("String", "LOCAL_VISION_MODEL", "\"${localProp("memo.vision.model")}\"")
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
    }

    bundle {
        language {
            // 应用内动态指定简体中文 Locale，关闭语言拆分避免 AAB 裁剪语言资源
            enableSplit = false
        }
    }
}

dependencies {
    val roomVersion = "2.6.1"
    val workVersion = "2.10.0"

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.room:room-ktx:$roomVersion")
    implementation("androidx.room:room-runtime:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    implementation("androidx.work:work-runtime-ktx:$workVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")

    androidTestImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.room:room-testing:$roomVersion")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")

    debugImplementation("androidx.compose.ui:ui-test-manifest")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
