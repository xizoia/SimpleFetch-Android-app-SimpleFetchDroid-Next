plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "cn.b4qaq.simplefetchdroid"
    compileSdk = 36

    defaultConfig {
        applicationId = "cn.b4qaq.simplefetchdroid.next"
        minSdk = 24
        targetSdk = 36
        versionCode = 231
        versionName = "1.5.224-sfnext-full"
    }

    signingConfigs {
        create("next") {
            // 与既有 SF Next 正式版使用同一证书，保证可直接覆盖安装
            storeFile = file(System.getProperty("user.home") + "/.android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("next")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("next")
            isDebuggable = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.13.1")

    // Mochi Compose：iOS 风格动效、G2 连续曲率圆角、AGSL 液态玻璃（核心库不依赖 material3）
    implementation("io.github.feice11:mochi-compose:0.6.6")

    // 旧 View UI 与业务层仍为纯 Java 源码，位于本模块 src/main/java，无需额外依赖
}
