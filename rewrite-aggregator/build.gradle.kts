import org.gradle.api.tasks.wrapper.Wrapper

plugins {
    id("base")
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spring.dependency.management) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.spring) apply false
}

group = "dev.burufi.rewrite"
version = "1.3-CRTN"

repositories {
    mavenCentral()
}

subprojects {
    group = rootProject.group
    version = rootProject.version

    repositories {
        mavenCentral()
    }
}

tasks.named<Wrapper>("wrapper") {
    distributionUrl = "https://services.gradle.org/distributions/gradle-7.6.6-bin.zip"
}
