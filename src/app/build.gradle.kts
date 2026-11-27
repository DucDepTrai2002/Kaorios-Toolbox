import org.gradle.api.GradleException
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.time.Duration
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.protobuf)
}

android {
    namespace = "com.kousei.kaorios"
    compileSdk = 37
    ndkVersion = "28.2.13676358"

    defaultConfig {
        val customAppId = providers.gradleProperty("kaoriosApplicationId").orNull
            ?: System.getenv("KAORIOS_APPLICATION_ID")
        val resolvedAppId = if (customAppId != null) {
            val valid = customAppId.trim().isNotEmpty() &&
                customAppId.matches(Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*){2,}$"))
            if (!valid) {
                throw GradleException("Invalid kaoriosApplicationId: $customAppId")
            }
            customAppId
        } else {
            "com.kousei.kaorios"
        }
        applicationId = resolvedAppId
        minSdk = 31  // Android 12 — keystore2 ton tai tu SDK 31
        targetSdk = 37
        versionCode = 2062
        versionName = "2.0.6.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        multiDexEnabled = true

        ndk {
            abiFilters.clear()
            abiFilters += "arm64-v8a"
        }
    }

    val keySignDir = rootProject.file("KeySign")
    val keySignProps = File(keySignDir, "keystore.properties")
    val envKsPath = System.getenv("KAORIOS_KEYSTORE_PATH")
    val envStorePass = System.getenv("KAORIOS_STORE_PASSWORD")
    val envKeyAlias = System.getenv("KAORIOS_KEY_ALIAS")
    val envKeyPass = System.getenv("KAORIOS_KEY_PASSWORD")

    val hasEnvSigning = !envKsPath.isNullOrBlank() && !envStorePass.isNullOrBlank() &&
            !envKeyAlias.isNullOrBlank() && !envKeyPass.isNullOrBlank()
    val hasPropsSigning = keySignProps.exists()

    if (hasEnvSigning || hasPropsSigning) {
        signingConfigs {
            create("release") {
                if (hasEnvSigning) {
                    storeFile = file(envKsPath!!)
                    storePassword = envStorePass
                    keyAlias = envKeyAlias
                    keyPassword = envKeyPass
                } else {
                    val p = Properties().apply { keySignProps.inputStream().use { load(it) } }
                    val storeName = p.getProperty("storeFile")
                        ?: throw GradleException("keystore.properties: thieu storeFile")
                    storeFile = file(File(keySignDir, storeName))
                    storePassword = p.getProperty("storePassword")
                        ?: throw GradleException("keystore.properties: thieu storePassword")
                    keyAlias = p.getProperty("keyAlias")
                        ?: throw GradleException("keystore.properties: thieu keyAlias")
                    keyPassword = p.getProperty("keyPassword")
                        ?: throw GradleException("keystore.properties: thieu keyPassword")
                }
            }
        }
    }

    buildTypes {
        release {
            if (hasEnvSigning || hasPropsSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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
    buildFeatures {
        compose = true
        aidl = false
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2g"
            it.forkEvery = 1
            // A wedged Robolectric native renderer can spin on the JVM main thread
            // indefinitely; bound the task so it fails with test output instead of
            // consuming the whole CI job ceiling.
            it.timeout.set(Duration.ofMinutes(20))
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.systemProperty("kaorios.uiGoldenMode", providers.gradleProperty("uiGoldenMode").getOrElse("verify"))
            it.testLogging.events("started", "passed", "failed", "skipped")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
            excludes += listOf(
                "lib/armeabi/**",
                "lib/armeabi-v7a/**",
                "lib/x86/**",
                "lib/x86_64/**",
                "lib/mips*/**",
                "lib/riscv64/**"
            )
        }
    }
}

val rustJniLibs = objects.directoryProperty().convention(layout.buildDirectory.dir("rustJniLibs"))
val buildRust by tasks.registering(Exec::class) {
    workingDir(rootProject.file("rust_core"))
    inputs.dir(rootProject.file("rust_core/src"))
    inputs.file(rootProject.file("rust_core/Cargo.toml"))
    inputs.file(rootProject.file("rust_core/Cargo.lock"))
    outputs.dir(rustJniLibs)
    doFirst {
        rustJniLibs.get().asFile.deleteRecursively()
        val ndkDir = android.sdkDirectory.resolve("ndk/${android.ndkVersion}").absolutePath
        environment("ANDROID_NDK_HOME", ndkDir)
        environment("ANDROID_NDK_ROOT", ndkDir)
        commandLine(
            "cargo", "ndk", "-t", "arm64-v8a", "-p", "31",
            "-o", rustJniLibs.get().asFile.absolutePath,
            "build", "--locked", "--release", "--features", "jni"
        )
    }
    doLast {
        val abiDir = rustJniLibs.get().file("arm64-v8a").asFile
        val coreLibrary = abiDir.resolve("libkaorios_core.so")
        val toolboxLibrary = abiDir.resolve("libkaorios_toolbox.so")
        if (coreLibrary.exists() && !coreLibrary.renameTo(toolboxLibrary)) {
            throw GradleException("Failed to rename Rust JNI library to libkaorios_toolbox.so")
        }
        if (!toolboxLibrary.isFile || coreLibrary.exists()) {
            throw GradleException("Rust JNI packaging must produce only libkaorios_toolbox.so")
        }
    }
}

androidComponents {
    onVariants(selector().all()) { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(buildRust) { rustJniLibs }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

tasks.withType<Test>().configureEach {
    val publicDataProp = System.getProperty("PUBLIC_TOOLBOX_DATA")
        ?: System.getenv("PUBLIC_TOOLBOX_DATA")
    if (!publicDataProp.isNullOrBlank()) {
        systemProperty("PUBLIC_TOOLBOX_DATA", publicDataProp)
    }
    val reqContract = System.getProperty("KAORIOS_REQUIRE_PUBLIC_CONTRACT")
        ?: System.getenv("KAORIOS_REQUIRE_PUBLIC_CONTRACT")
    if (!reqContract.isNullOrBlank()) {
        systemProperty("KAORIOS_REQUIRE_PUBLIC_CONTRACT", reqContract)
        environment("KAORIOS_REQUIRE_PUBLIC_CONTRACT", reqContract)
    }
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:4.34.1"
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                register("java") {
                    option("lite")
                }
                register("kotlin") {
                    option("lite")
                }
            }
        }
    }
}

dependencies {
    providers.gradleProperty("kaoriosFrameworkBootApi").orNull?.let {
        compileOnly(files(it))
    }
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.coil.compose)
    implementation(libs.protobuf.kotlin.lite)
    implementation(libs.commons.compress)
    implementation(libs.commons.io)
    implementation(libs.okhttp)
    implementation(libs.xz)
    implementation(libs.kyant.backdrop)
    implementation(libs.kyant.shapes)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation("com.google.android.play:integrity:1.6.0")

    implementation(libs.bouncycastle.bcpkix)

    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.76.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.76.0")
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("net.sf.kxml:kxml2:2.3.0")
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
