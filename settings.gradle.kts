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
        exclusiveContent {
            forRepository {
                ivy {
                    name = "libjpegTurbo"
                    url = uri("https://github.com/libjpeg-turbo/libjpeg-turbo/releases/download")
                    patternLayout { artifact("[revision]/[artifact]-[revision].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("org.libjpeg-turbo", "libjpeg-turbo") }
        }
    }
}

rootProject.name = "Meowra"
include(":app")
