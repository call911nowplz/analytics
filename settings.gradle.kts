rootProject.name = "analytics"

include("common")
include("paper")
include("velocity")

pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://repo.papermc.io/repository/maven-public/")
    }
}
