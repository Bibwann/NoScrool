plugins {
    id("com.android.application")
    kotlin("android")
}

val keystore = providers.environmentVariable("NOSCROOL_KEYSTORE").orNull
val keystorePassword = providers.environmentVariable("NOSCROOL_KEYSTORE_PASSWORD").orNull
/** L'Android simulé des tests. Téléchargé par Gradle, qui réessaie et garde en cache ; Robolectric, lui, abandonne au premier échec. */
val testAndroid: Configuration by configurations.creating { isTransitive = false }
val testAndroidDir = layout.buildDirectory.dir("test-android")
val copyTestAndroid by tasks.registering(Sync::class) {
    from(testAndroid)
    into(testAndroidDir)
}

val build = providers.gradleProperty("noscrool.build").map(String::toInt).getOrElse(1)

android {
    namespace = "app.noscrool"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.noscrool"
        minSdk = 29
        versionCode = build
        versionName = "1.$build"
        buildConfigField("String", "REPO", "\"${providers.gradleProperty("noscrool.repo").get()}\"")
    }

    flavorDimensions += "store"
    productFlavors {
        create("direct") {
            dimension = "store"
            // 34 et pas plus : à partir de 35, Android peut refuser de couper le son des autres applis
            // quand l'écran de blocage s'affiche.
            targetSdk = 34
        }
        create("play") {
            dimension = "store"
            // Exigé par le Play Store pour toute nouvelle appli.
            targetSdk = 36
        }
    }

    // Les textes légaux affichés dans l'appli sont ceux du dépôt.
    sourceSets["main"].assets.srcDir("../docs/legal")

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
        // La version directe garde volontairement une cible plus ancienne. L'appli n'existe qu'en français.
        disable += setOf("OldTargetApi", "ExpiredTargetSdkVersion", "SetTextI18n", "HardcodedText")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.dependsOn(copyTestAndroid)
            it.systemProperty("robolectric.offline", "true")
            it.systemProperty("robolectric.dependency.dir", testAndroidDir.get().asFile.path)
        }
    }
}

kotlin {
    compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 }
}

dependencies {
    implementation(project(":core"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testAndroid("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7")
}
