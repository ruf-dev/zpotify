pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://maven.pkg.github.com/TelegramMessenger/telegram-login-android")
            credentials {
                username = providers.gradleProperty("gpr.user").orNull ?: System.getenv("GITHUB_USERNAME")
                password = providers.gradleProperty("gpr.key").orNull ?: System.getenv("GITHUB_TOKEN")
            }
        }
    }
}
rootProject.name = "ZpotifyAndroid"
include(
    ":app",
    ":core:data",
    ":core:network",
    ":core:designsystem",
    ":core:testing",
    ":feature:auth",
    ":feature:home",
    ":feature:playlist",
    ":feature:player",
    ":feature:search",
    ":feature:downloads",
    ":feature:artist",
    ":feature:upload",
)
