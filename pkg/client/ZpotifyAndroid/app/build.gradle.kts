import java.net.URI
import java.util.Properties

fun loadDefaults(environment: String): Properties {
    val defaults = Properties()
    val defaultsFile = rootProject.file("config/$environment.properties")
    defaultsFile.inputStream().use { input -> defaults.load(input) }
    return defaults
}

fun quoted(value: String): String = "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

fun parsePort(value: String): Int {
    val port = value.toIntOrNull()
    require(port != null && port in 1..65535) { "Backend port must be an integer from 1 to 65535: $value" }
    return value.toInt()
}

fun parseUseTls(value: String): Boolean =
    when (value.lowercase()) {
        "true" -> true
        "false" -> false
        else -> throw IllegalArgumentException("Backend TLS must be true or false: $value")
    }

fun telegramRedirectHost(redirectUri: String): String =
    runCatching { URI(redirectUri) }
        .getOrNull()
        ?.takeIf { it.scheme == "https" && !it.host.isNullOrBlank() }
        ?.host
        ?: "unconfigured.invalid"

val devDefaults = loadDefaults("dev")
val prodDefaults = loadDefaults("prod")
val devBackendHost =
    providers
        .gradleProperty("zpotify.dev.backend.host")
        .orElse(providers.gradleProperty("zpotify.backend.host"))
        .orElse(providers.environmentVariable("ZPOTIFY_DEV_BACKEND_HOST"))
        .orElse(providers.environmentVariable("ZPOTIFY_BACKEND_HOST"))
        .getOrElse(devDefaults.getProperty("zpotify.backend.host"))
val devBackendPort =
    providers
        .gradleProperty("zpotify.dev.backend.port")
        .orElse(providers.gradleProperty("zpotify.backend.port"))
        .orElse(providers.environmentVariable("ZPOTIFY_DEV_BACKEND_PORT"))
        .orElse(providers.environmentVariable("ZPOTIFY_BACKEND_PORT"))
        .getOrElse(devDefaults.getProperty("zpotify.backend.port"))
val devBackendUseTls =
    providers
        .gradleProperty("zpotify.dev.backend.use.tls")
        .orElse(providers.gradleProperty("zpotify.backend.use.tls"))
        .orElse(providers.environmentVariable("ZPOTIFY_DEV_BACKEND_USE_TLS"))
        .orElse(providers.environmentVariable("ZPOTIFY_BACKEND_USE_TLS"))
        .getOrElse(devDefaults.getProperty("zpotify.backend.use.tls"))
val devTelegramRedirectUri =
    providers
        .gradleProperty("zpotify.dev.telegram.redirect.uri")
        .orElse(providers.gradleProperty("zpotify.telegram.redirect.uri"))
        .orElse(providers.environmentVariable("ZPOTIFY_DEV_TELEGRAM_REDIRECT_URI"))
        .orElse(providers.environmentVariable("ZPOTIFY_TELEGRAM_REDIRECT_URI"))
        .getOrElse(devDefaults.getProperty("zpotify.telegram.redirect.uri"))
val prodTelegramRedirectUri =
    providers
        .gradleProperty("zpotify.prod.telegram.redirect.uri")
        .orElse(providers.gradleProperty("zpotify.telegram.redirect.uri"))
        .orElse(providers.environmentVariable("ZPOTIFY_PROD_TELEGRAM_REDIRECT_URI"))
        .orElse(providers.environmentVariable("ZPOTIFY_TELEGRAM_REDIRECT_URI"))
        .getOrElse(prodDefaults.getProperty("zpotify.telegram.redirect.uri"))
val parsedDevBackendPort = parsePort(devBackendPort)
val parsedDevBackendUseTls = parseUseTls(devBackendUseTls)
val prodBackendHost = prodDefaults.getProperty("zpotify.backend.host")
val prodBackendPort = parsePort(prodDefaults.getProperty("zpotify.backend.port"))
val prodBackendUseTls = parseUseTls(prodDefaults.getProperty("zpotify.backend.use.tls"))
val devUpdateManifestUrl =
    providers
        .gradleProperty("zpotify.dev.update.manifest.url")
        .orElse(providers.environmentVariable("ZPOTIFY_DEV_UPDATE_MANIFEST_URL"))
        .getOrElse("https://avbukov-claude.kontora-pidorasov.ru/apk/dev/latest.json")
val prodUpdateManifestUrl =
    providers
        .gradleProperty("zpotify.prod.update.manifest.url")
        .orElse(providers.environmentVariable("ZPOTIFY_PROD_UPDATE_MANIFEST_URL"))
        .getOrElse("https://avbukov-claude.kontora-pidorasov.ru/apk/prod/latest.json")
val defaultDevVersionCode = (System.currentTimeMillis() / 1000L).toInt()

require(devBackendHost.isNotBlank()) { "Dev backend host must not be blank" }
require(prodBackendHost.isNotBlank()) { "Prod backend host must not be blank" }
require(prodBackendUseTls) { "Prod backend must use TLS" }

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "ru.zpotify"
    compileSdk = 36
    defaultConfig {
        applicationId = "ru.zpotify"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    flavorDimensions += "environment"
    productFlavors {
        create("dev") {
            dimension = "environment"
            applicationId = "ru.zpotify.dev"
            versionCode =
                providers
                    .gradleProperty("zpotify.versionCode")
                    .map(String::toInt)
                    .orElse(defaultDevVersionCode)
                    .get()
            manifestPlaceholders["telegramRedirectHost"] = telegramRedirectHost(devTelegramRedirectUri)
            manifestPlaceholders["backendUsesCleartextTraffic"] = (!parsedDevBackendUseTls).toString()
            buildConfigField("String", "ENVIRONMENT", quoted("dev"))
            buildConfigField("String", "BACKEND_HOST", quoted(devBackendHost))
            buildConfigField("int", "BACKEND_PORT", parsedDevBackendPort.toString())
            buildConfigField("boolean", "BACKEND_USE_TLS", parsedDevBackendUseTls.toString())
            buildConfigField("String", "TELEGRAM_REDIRECT_URI", quoted(devTelegramRedirectUri))
            buildConfigField("boolean", "DEV_UPDATER_ENABLED", "true")
            buildConfigField("String", "UPDATE_MANIFEST_URL", quoted(devUpdateManifestUrl))
        }
        create("prod") {
            dimension = "environment"
            applicationId = "ru.zpotify"
            manifestPlaceholders["telegramRedirectHost"] = telegramRedirectHost(prodTelegramRedirectUri)
            manifestPlaceholders["backendUsesCleartextTraffic"] = "false"
            buildConfigField("String", "ENVIRONMENT", quoted("prod"))
            buildConfigField("String", "BACKEND_HOST", quoted(prodBackendHost))
            buildConfigField("int", "BACKEND_PORT", prodBackendPort.toString())
            buildConfigField("boolean", "BACKEND_USE_TLS", "true")
            buildConfigField("String", "TELEGRAM_REDIRECT_URI", quoted(prodTelegramRedirectUri))
            buildConfigField("boolean", "DEV_UPDATER_ENABLED", "false")
            buildConfigField("String", "UPDATE_MANIFEST_URL", quoted(prodUpdateManifestUrl))
        }
    }
    androidComponents {
        beforeVariants(selector().withFlavor("environment", "prod").withBuildType("debug")) { variant ->
            variant.enable = false
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":feature:auth"))
    implementation(project(":feature:home"))
    implementation(project(":feature:playlist"))
    implementation(project(":feature:player"))
    implementation(project(":feature:search"))
    implementation(project(":feature:downloads"))
    implementation(project(":feature:artist"))
    implementation(project(":feature:upload"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:network"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.grpc.okhttp)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(project(":core:testing"))
}
