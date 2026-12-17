# Rewrite Aggregator

This module represents a Spring Boot service upgrade scenario with a shared
Java model and an aggregation endpoint.

## Initial stack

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

## Final stack

1. Gradle **8.14.7** with **Gradle Kotlin DSL** and the wrapper.
2. Gradle daemon on **JDK 21**, with a Java 21 toolchain for applications and tests.
3. Kotlin **1.9.25**, coroutines **1.8.1**, Spring Boot **3.5.16**.
4. Shared model bytecode remains **Java 8**.
5. Aggregator: **Spring WebFlux**, suspending controller/service functions,
   `coroutineScope`/`async` concurrency, nonblocking **`WebClient`**, and
   **Resilience4j 2.3.0** CircuitBreaker, TimeLimiter, and semaphore Bulkhead.
6. Dependency versions are centralized in `gradle/libs.versions.toml`; Spring
   Boot and Resilience4j BOMs use native `platform(...)` imports. Spring
   Dependency Management, Spring Cloud, OpenFeign, Hystrix, Palantir Docker,
   and application-level Reactor `Mono` pipelines are absent.
7. Container images are built with Spring Boot's **`bootBuildImage`** task.

## Modules

| Module | Purpose |
| --- | --- |
| `model` | Shared Java model compiled to **Java 8 bytecode** for the service and external consumers. |
| `service` | Aggregator using **Spring WebFlux**, suspending Kotlin functions, coroutine `async` calls, nonblocking `WebClient`, and Resilience4j. |
| `downstream-service` | Spring MVC simulator for resolver, catalog, pricing, and availability providers. |

## Build and image tasks

Run builds with the wrapper from `rewrite-aggregator` on JDK 21:

```bash
./gradlew clean test
./gradlew :service:bootBuildImage :downstream-service:bootBuildImage
```

The image tasks produce `rewrite-aggregator:1.9-CRTN` and
`rewrite-downstream-service:1.9-CRTN`. Use the Compose stack with
`IMAGE_VERSION=1.9-CRTN` from the repository `compose` directory.

## Stage B1 Docker 29 compatibility

Spring Boot 2.7.18's buildpack client uses Docker API 1.24. Docker 29 normally
requires API 1.44 or newer, so `bootBuildImage` fails with HTTP 400 when it uses
that older API. Boot 2.7 did not receive the compatibility fix.

For the B1 and Stage C image builds, temporarily allow the older API:

1. Back up `%USERPROFILE%\.docker\daemon.json` on Windows, or
   `~/.docker/daemon.json` on Linux/macOS.
2. Add the following top-level property while preserving the other daemon
   settings:

   ```json
   "min-api-version": "1.24"
   ```

3. Restart Docker Desktop, or run `docker desktop restart`.
4. Run `docker version` and verify that the server reports minimum API version
   1.24.

This is a temporary daemon compatibility setting, not an application setting.
Remove `min-api-version` and restart Docker after reaching Spring Boot 3.5.8 or
newer in Stage D, or restore the daemon configuration backup when the legacy
image tasks are no longer needed.
