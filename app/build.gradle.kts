plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * Версия приложения приходит из метки релиза: метка v1.2.3 даёт APP_VERSION=1.2.3.
 * versionCode = major * 1_000_000 + minor * 1_000 + patch, он растёт вместе с версией:
 * 0.0.1 → 1, 0.0.2 → 2, 0.1.0 → 1000, 1.0.0 → 1000000.
 * Без APP_VERSION (обычная проверочная сборка) версия 0.0.0-dev, код 1.
 */
val devVersion = "0.0.0-dev"
val appVersionName: String = providers.environmentVariable("APP_VERSION").getOrElse(devVersion)

fun versionCodeOf(version: String): Int {
    if (version == devVersion) return 1
    val match = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})""").matchEntire(version)
        ?: throw GradleException("APP_VERSION должна выглядеть как 1.2.3, а получено: '$version'")
    val (major, minor, patch) = match.destructured
    return major.toInt() * 1_000_000 + minor.toInt() * 1_000 + patch.toInt()
}

val appVersionCode: Int = versionCodeOf(appVersionName)

fun requiredEnv(name: String): String =
    providers.environmentVariable(name).orNull
        ?: throw GradleException("Для подписи релиза нужна переменная окружения $name")

android {
    namespace = "io.github.dumahuch.pogodaapp"
    // Compose 1.13 требует компиляции против API 37.1. Работа на телефонах не меняется: minSdk 36, targetSdk 36.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "io.github.dumahuch.pogodaapp"
        minSdk = 36
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        // Проверка раскладки на эмуляторе изнутри приложения (src/androidTest, запуск run-layout.bat на ПК Димы).
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Библиотека карты (MapLibre) несёт машинный код. Pixel это arm64; x86_64 только для эмулятора на ПК (стенд),
        // в выпуск он не идёт (см. androidComponents ниже).
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    // Только три языка интерфейса: библиотеки не тянут лишние переводы в APK.
    androidResources {
        localeFilters += listOf("en", "ru", "de")
    }

    // Подпись релиза включается, только если задан путь к ключу (на GitHub его кладёт сборка релиза).
    signingConfigs {
        val keystorePath = providers.environmentVariable("KEYSTORE_PATH").orNull
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = requiredEnv("KEYSTORE_PASSWORD")
                keyAlias = requiredEnv("KEY_ALIAS")
                keyPassword = requiredEnv("KEY_PASSWORD")
                // v3 даёт цепочку доверия: сменить ключ без потери обновлений можно только подписью СТАРЫМ ключом.
                // Потерян ключ: друзьям придётся удалить приложение и поставить заново.
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }
    val releaseSigning = signingConfigs.findByName("release")

    buildTypes {
        debug {
            // Проверочная сборка не конфликтует с настоящим приложением на телефоне.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = releaseSigning
        }
        // Замерная сборка для стенда на ПК: код как в выпуске (R8, без отладки), но подпись отладочным ключом и имя
        // отладочной сборки, чтобы ставиться поверх неё. Разрешён сбор трассы с ПК (profileable). Друзьям не раздаётся.
        create("bench") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-bench"
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
            isProfileable = true
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Сетка окон, данные и проба раскладки общие для проверки на JVM (src/test) и на эмуляторе (src/androidTest).
    sourceSets {
        getByName("test").kotlin.srcDir("src/sharedTest/kotlin")
        getByName("androidTest").kotlin.srcDir("src/sharedTest/kotlin")
    }

    // Robolectric берёт ресурсы приложения (строки ru/de/en, размеры) из сборки.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // Roborazzi без своего плагина пишет снимки только при этом признаке.
            all { it.systemProperty("roborazzi.test.record", "true") }
            // Файлы Android для Robolectric он докачивает сам при запуске: тоже с зеркала Google.
            all { it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/") }
            // Снимки для магазинов (store/shots.sh): часы тестов идут с заданного времени, чтобы небо и лента часов совпадали.
            all { test ->
                val faketime = System.getenv("STORE_FAKETIME") ?: return@all
                test.environment("LD_PRELOAD", faketime)
                test.environment("FAKETIME", System.getenv("STORE_CLOCK"))
                test.environment("FAKETIME_DONT_FAKE_MONOTONIC", "1")
                test.environment("TZ", "Europe/Berlin")
            }
        }
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        // Сознательные решения: цель 36 (телефоны на Android 16), только портрет.
        disable += setOf("OldTargetApi", "LockedOrientationActivity", "DiscouragedApi")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// Выпуск ставится только на Pixel (arm64): машинный код для эмулятора в выпускной APK не кладётся.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.packaging.jniLibs.excludes.add("lib/x86_64/**")
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.maplibre.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json)
    // Проверка вёрстки на JVM (src/test/.../layout): экран рисуется Robolectric, снимки пишет Roborazzi.
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)

    // Проверка раскладки на эмуляторе (src/androidTest): тот же Compose, настоящий Android, в приложение не попадает.
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

// Для проверки в CI: печатает версию, которую получит сборка.
tasks.register("printVersion") {
    val name = appVersionName
    val code = appVersionCode
    doLast { println("versionName=$name versionCode=$code") }
}
