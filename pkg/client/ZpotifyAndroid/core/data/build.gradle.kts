plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "ru.zpotify.core.data"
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
    implementation(libs.androidx.datastore)
    implementation(libs.coroutines.android)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.junit)
}
