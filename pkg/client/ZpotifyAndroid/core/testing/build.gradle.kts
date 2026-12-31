plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "ru.zpotify.core.testing"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    flavorDimensions += "environment"
    productFlavors {
        create("dev") { dimension = "environment" }
        create("prod") { dimension = "environment" }
    }
    androidComponents {
        beforeVariants(selector().withFlavor("environment", "prod").withBuildType("debug")) { variant ->
            variant.enable = false
        }
    }
}

dependencies {
    api(libs.coroutines.test)
    api(libs.junit)
}
