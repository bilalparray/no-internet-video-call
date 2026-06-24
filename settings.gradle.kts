pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // WebRTC pre-built artifacts (webrtc-sdk) are hosted on Maven Central / JitPack.
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "OfflineVideoCall"
include(":app")
