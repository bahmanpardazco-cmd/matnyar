pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "matnyar"
include(":app")
include(":e2e") // drives the finished app on an emulator
