pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            name = "RuStore"
            url = uri("https://nexus-external.rustore.ru/repository/maven-rustore-exposed")
            content { includeGroupAndSubgroups("ru.rustore.sdk") }
        }
        maven {
            name = "YandexMobileAds"
            url = uri("https://ads.maven.yandex.net/")
            content {
                includeGroup("com.yandex.android")
                includeGroupAndSubgroups("com.yandex.ads")
            }
        }
    }
}
rootProject.name = "MobileGameLite"
include(":app")
include(":macrobenchmark")
