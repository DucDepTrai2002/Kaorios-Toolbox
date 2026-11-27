plugins {
    id("com.android.application")
    id("org.lsposed.lsparanoid")
}

android {
    namespace = "com.kousei.framework"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.kousei.framework"
        minSdk = 31  // Android 12 — keystore2 ton tai tu SDK 31
        targetSdk = 37
        versionCode = 2062
        versionName = "2.0.6.2"
        
        multiDexEnabled = false
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    sourceSets.getByName("main").java.srcDir("../keybox-contract/src/main/java")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// LOẠI BỎ TRIỆT ĐỂ KOTLIN STDLIB
configurations.all {
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-common")
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk7")
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk8")
}

dependencies {
    implementation(libs.lsparanoid.core)
    implementation(libs.bouncycastle.bcpkix)
    // Full JCA provider for EC/RSA keygen (platform "BC" is stripped; see KeyboxChainGenerator)
    implementation(libs.bouncycastle.bcprov)
}
