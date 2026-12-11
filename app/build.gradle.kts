plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "io.github.gwj0323.klang"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.gwj0323.klang"
        minSdk = 29
        targetSdk = 37
        versionCode = 30
        versionName = "0.8.2"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            // æµ‹è¯•åˆ†å‘é˜¶æ®µç”¨è°ƒè¯•è¯ä¹¦ç­¾åï¼Œå¯ä»¥ç›´æŽ¥å®‰è£…ï¼›æ­£å¼ä¸Šæž¶å‰å†æ¢æˆç‹¬ç«‹çš„å‘å¸ƒè¯ä¹¦
            signingConfig = signingConfigs.getByName("debug")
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
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all { it.systemProperty("probe", project.findProperty("probe") ?: "false") }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.androidx.media3.datasource.okhttp)

    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.zxing.core)
    implementation(libs.androidx.palette)
    implementation(libs.kyant.backdrop)
    // åŸºçº¿é…ç½®æ–‡ä»¶ï¼šå®‰è£…æ—¶æŒ‰ baseline-prof.txt é¢„ç¼–è¯‘å¯åŠ¨å’Œå¸¸ç”¨é¡µé¢çš„ä»£ç ï¼Œå†·å¯åŠ¨å’Œé¦–æ¬¡æ»‘åŠ¨æ›´å¿«
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20230227")
}
