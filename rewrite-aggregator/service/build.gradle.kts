import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.spring)
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":model"))
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.cloud.starter.openfeign)
    implementation(libs.resilience4j.spring.boot3)
    implementation(libs.resilience4j.reactor)
    implementation(libs.reactor.core)
    implementation(libs.kotlin.stdlib)
    implementation(libs.kotlin.reflect)
    implementation(libs.jackson.module.kotlin)

    testImplementation(libs.spring.boot.starter.test) {
        exclude(group = "org.junit.vintage", module = "junit-vintage-engine")
    }
    testImplementation(libs.reactor.test)
    testImplementation(libs.feign.jackson)
    testImplementation(libs.wiremock.standalone)
}

val springCloudBom = libs.spring.cloud.dependencies.get()
val resilience4jBom = libs.resilience4j.bom.get()

dependencyManagement {
    imports {
        mavenBom("${springCloudBom.module.group}:${springCloudBom.module.name}:${springCloudBom.versionConstraint.requiredVersion}")
        mavenBom("${resilience4jBom.module.group}:${resilience4jBom.module.name}:${resilience4jBom.versionConstraint.requiredVersion}")
    }
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

tasks.test {
    useJUnitPlatform()
}

tasks.bootBuildImage {
    builder.set("paketobuildpacks/builder-jammy-base:latest")
    imageName.set("rewrite-aggregator:${project.version}")
    environment.set(mapOf("BP_JVM_VERSION" to "21"))
}
