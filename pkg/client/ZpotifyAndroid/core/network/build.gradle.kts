import com.google.protobuf.gradle.id
import com.google.protobuf.gradle.proto

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.protobuf)
}

android {
    namespace = "ru.zpotify.core.network"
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
    sourceSets {
        getByName("main") {
            proto {
                srcDir("../../../../../api/grpc")
                srcDir("../../../../../proto_modules/mod/go.redsock.ru/protoc-gen-npm/v0.0.17")
                srcDir(
                    "../../../../../proto_modules/mod/github.com/googleapis/googleapis/d3e4b45d316b4fb8ad120d04882cd7b1065fc333",
                )
                includes.clear()
                include("zpotify_service_playback.proto")
                include("zpotify_service_files.proto")
                include("zpotify_service_auth.proto")
                include("zpotify_service_user.proto")
                include("zpotify_user_settings.proto")
                include("zpotify_service_playlist.proto")
                include("zpotify_service_song.proto")
                include("zpotify_service_artists.proto")
                include("zpotify_service_torrents.proto")
                include("zpotify_service_search.proto")
                include("zpotify_common.proto")
                include("zpotify_user.proto")
                include("npm.proto")
                include("google/api/annotations.proto")
                include("google/api/http.proto")
            }
        }
    }
}

protobuf {
    protoc {
        artifact =
            libs.protobuf.protoc
                .get()
                .toString()
    }
    plugins {
        id("grpc") {
            artifact =
                libs.protoc.gen.grpc.java
                    .get()
                    .toString()
        }
        id("grpckt") {
            artifact = libs.protoc.gen.grpc.kotlin
                .get()
                .toString() + ":jdk8@jar"
        }
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                id("java") {
                    option("lite")
                }
            }
            task.plugins {
                id("grpc") {
                    option("lite")
                }
                id("grpckt") {
                    option("lite")
                }
            }
        }
    }
}

dependencies {
    api(project(":core:data"))
    api(libs.grpc.kotlin.stub)
    api(libs.protobuf.javalite)
    implementation(libs.coroutines.android)
    implementation(libs.grpc.okhttp)
    implementation(libs.grpc.protobuf.lite)
    implementation(libs.grpc.stub)
    implementation(libs.javax.inject)
    implementation(libs.okhttp)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.junit)
}
