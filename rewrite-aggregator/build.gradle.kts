plugins {
    id("base")
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spring.dependency.management) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.spring) apply false
}

group = "dev.burufi.rewrite"
version = "1.8-CRTN"

repositories {
    mavenCentral()
}

// OpenRewrite is applied through rewrite.gradle due to its Gradle 7.6.6 Kotlin DSL incompatibility.
apply(from = "rewrite.gradle")

subprojects {
    group = rootProject.group
    version = rootProject.version

    repositories {
        mavenCentral()
    }
}

tasks.wrapper {
    distributionUrl = "https://services.gradle.org/distributions/gradle-7.6.6-bin.zip"
}
