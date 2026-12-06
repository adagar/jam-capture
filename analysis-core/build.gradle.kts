import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // Keep in sync with `kotlin` in ../gradle/libs.versions.toml.
    kotlin("jvm") version "2.1.0"
}

group = "io.github.adagar.jamcapture"
version = "1.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
