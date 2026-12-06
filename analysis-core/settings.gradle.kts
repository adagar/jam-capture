// Pure Kotlin/JVM analysis code: no Android dependencies, so its tests run anywhere
// with `./gradlew -p analysis-core test`. The app pulls it in with includeBuild.
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "analysis-core"
