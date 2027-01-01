plugins {
    id("com.android.application")
    kotlin("android")
}

val keystore = providers.environmentVariable("NOSCROOL_KEYSTORE").orNull
val keystorePassword = providers.environmentVariable("NOSCROOL_KEYSTORE_PASSWORD").orNull
val build = providers.gradleProperty("noscrool.build").map(String::toInt).getOrElse(1)

android {
    namespace = "app.noscrool"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.noscrool"
        minSdk = 29
        // 34 et pas plus : à partir de 35, Android refuse de couper le son des autres applis
        // quand l'écran de blocage s'affiche.
        targetSdk = 34
        versionCode = build
        versionName = "1.$build"
        buildConfigField("String", "REPO", "\"${providers.gradleProperty("noscrool.repo").get()}\"")
    }

    buildFeatures { buildConfig = true }

    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = keystorePassword
                keyAlias = "noscrool"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // Appli perso installée hors Play Store.
        disable += setOf("OldTargetApi", "ExpiredTargetSdkVersion", "SetTextI18n", "HardcodedText")
    }

    testOptions { unitTests.isIncludeAndroidResources = true }
}

kotlin {
    compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 }
}

dependencies {
    implementation(project(":core"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
