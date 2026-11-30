# Rewrite Aggregator

This module represents a Spring Boot service upgrade scenario with a shared
Java model and an aggregation endpoint.

## Given

1. Gradle **6.0.1**.
2. Spring Boot **2.2.6**.
3. Kotlin **1.3.50**.
4. JVM **11**.
5. A Gradle submodule contains the Java model, compiled to **Java 8 bytecode**.
   It is used by the service submodule and implicitly by external services.
6. A Gradle `service` submodule provides a **Spring Boot WebMVC** service
   running on **JDK 11** with **Kotlin 1.3**.
7. The service calls **three external services in parallel** using a Reactor
   **`Mono` call chain**, then **`zip`s and aggregates their results**. The
   final result is obtained through a **`.block()`** call before the response
   is returned.
8. The application is containerized using the **Palantir Docker Gradle
   plugin**.

## Target

1. Gradle **8.14.7** with **Gradle Kotlin DSL**.
2. JVM **21**.
3. Kotlin **1.9.25**.
4. Spring Boot **8.5.16**.
5. Build application images with Spring Boot's **`bootBuildImage`** task.
