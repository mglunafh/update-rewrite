# WebFlux and Coroutines Update Plan

## Architecture

Migrate the aggregator service to **Spring WebFlux, Kotlin coroutines, and
nonblocking WebClient**. The downstream simulator remains a Spring MVC
application, and the shared model remains Java 8 bytecode.

At the final milestone, the controller and aggregation service are suspending
functions. Provider calls use `coroutineScope` and `async`; no `runBlocking` or
final `.block()` remains in the application request path.

Expected provider failures become response sections inside their respective
child coroutines. Unexpected failures propagate out of `coroutineScope`, cancel
unfinished sibling calls, and reach the existing HTTP 500 handler.

## Target versions

These are the final target versions. Intermediate versions in the roadmap are
compatibility bridges, not additional targets.

| Component             | Target version or technology                                                      |
|-----------------------|-----------------------------------------------------------------------------------|
| Gradle                | **8.14.7**, using Gradle Kotlin DSL                                               |
| Application JDK       | **21**                                                                            |
| Shared model bytecode | **Java 8**                                                                        |
| Kotlin                | **1.9.25**                                                                        |
| Kotlin coroutines     | **1.8.1**, managed by Spring Boot                                                 |
| Spring Boot           | **3.5.16**                                                                        |
| Spring Framework      | **6.2.19**, managed by Spring Boot                                                |
| Web stack             | **Spring WebFlux** in the aggregator; Spring MVC in the downstream simulator      |
| HTTP client           | Spring **`WebClient`**                                                            |
| Resilience            | **Resilience4j 2.3.0**, using CircuitBreaker, TimeLimiter, and semaphore Bulkhead |
| Reactor               | **2024.0.18** BOM, managed by Spring Boot                                         |
| Jackson               | **2.21.4** BOM, managed by Spring Boot                                            |
| Lombok                | **1.18.46**                                                                       |
| JUnit Jupiter         | **5.12.2**, managed by Spring Boot                                                |
| Mockito               | **5.17.0**, managed by Spring Boot                                                |
| WireMock              | **3.13.3**, using `org.wiremock:wiremock-standalone`                              |
| Dependency versioning | Gradle **version catalogs** with native `platform(...)` BOM imports               |
| Container images      | Spring Boot **`bootBuildImage`**                                                  |

Spring Cloud, OpenFeign, Hystrix, the Spring Dependency Management plugin, and
the Palantir Docker plugin are absent from the final stack.

---

## Migration roadmap

Each stage must compile and pass its relevant tests before the next stage
starts. Keep stages as separate commits so a compatibility failure can be
isolated and reverted without losing unrelated work.

### 1. Establish the baseline

1. Run the model, aggregator, and downstream-service tests with JDK 11 and
   Gradle 6.0.1.
2. Capture dependency reports and exercise the existing Palantir image tasks.
3. Record API responses, elapsed-time behavior, concurrency behavior, image
   names, environment variables, ports, and health checks as acceptance
   criteria.

**Exit check:** the unmodified baseline builds and its tests pass.

### 2. Stage A: stabilize the legacy build

1. Keep JDK 11, Groovy DSL, Spring Boot 2.2.6, Kotlin 1.3.50, Spring Cloud
   Hoxton, Palantir Docker, and all other plugins unchanged.
2. Upgrade only the wrapper from **Gradle 6.0.1 to 6.9.4**.
3. Run compilation, tests, and the existing Palantir image tasks.
4. If a legacy plugin blocks even this upgrade, record the failure and continue
   to Stage B instead of introducing unplanned plugin upgrades.

**Exit check:** Gradle 6.9.4 builds the unmodified legacy application, and the
existing Palantir-built images pass their smoke scenarios.

#### Optional: OpenRewrite tooling

OpenRewrite is optional migration assistance, not part of the required target
stack. No stage or acceptance criterion depends on recipe availability or
compatibility, and every migration step remains executable manually.

1. After the Gradle 6.9.4 checkpoint, smoke-test the selected OpenRewrite
   Gradle plugin and recipe modules without relying on them for the next stage.
   If they are incompatible, defer activation until the JDK 17 bridge or skip
   them entirely.
2. Pin the plugin and `rewrite-recipe-bom` versions and configure any required
   artifact-repository credentials locally and in CI. If the tooling is used,
   move these versions into the version catalog during Stage B2.
3. Apply the plugin to the root project and use a committed `rewrite.yml` for
   stage-specific recipes. Run `rewriteDryRun`, inspect the patch, review the
   subsequent `rewriteRun` diff, and complete tests before committing. Activate
   only one migration stage's recipes at a time.
4. Optionally evaluate `org.openrewrite.java.spring.boot2.UpgradeSpringBoot_2_7`
   for Stage B1, `org.openrewrite.java.spring.boot3.UpgradeSpringBoot_3_2` for
   Stage C, `org.openrewrite.java.spring.boot3.UpgradeSpringBoot_3_5` for Stage
   D, and the applicable Spring Cloud 2025 recipe.
5. Use dependency recipes only after verifying their behavior with version
   catalog aliases and TOML. Update entries manually when a recipe would create
   duplicate or conflicting version declarations.
6. Keep Hystrix and Feign replacement, WebFlux and coroutine migration,
   resilience semantics, image configuration, and Groovy-to-Kotlin DSL
   conversion under manual control unless a suitable recipe has been verified
   on this codebase.

### 3. Stage B: reach the Spring Boot 2.7 and Gradle 7.6.6 bridge

#### B1. Move the legacy platform to Boot 2.7 and JDK 17

**Purpose:** establish the final Spring Boot 2.x platform, replace Hystrix and
Palantir, and retain Feign, MVC, and the existing Reactor orchestration.

1. Upgrade **Spring Boot 2.2.6 to 2.7.18** and **Spring Cloud Hoxton to
   2021.0.9** so OpenFeign remains available during the bridge.
2. Upgrade **Kotlin 1.3.50 to 1.6.21**, Spring Dependency Management to
   **1.1.7**, and **Gradle 6.9.4 to 7.6.6** as the corresponding build-plugin
   compatibility change.
3. Run the Gradle daemon and applications on **JDK 17**. Upgrade Lombok to
   **1.18.46** for the newer compiler.
4. Keep Groovy DSL and the existing dependency-management mechanism.
5. Replace Palantir with Spring Boot 2.7's `bootBuildImage` task as part of the
   build-script migration so the legacy Docker plugin is not carried into
   Gradle 7.x. Preserve image names and runtime configuration and compare the
   resulting images with the baseline.
6. Replace Hystrix with Boot-managed **Resilience4j 1.7.0**, temporarily using
   `resilience4j-spring-boot2` plus `resilience4j-reactor`.
7. Keep the existing Feign clients and `Mono` aggregation. Apply Reactor
   `CircuitBreakerOperator`, `TimeLimiterOperator`, and semaphore
   `BulkheadOperator` around the current provider calls, with fallback handling
   outside the decorators.
8. Migrate Hystrix configuration and tests to explicit Resilience4j instances
   and registries. Preserve circuit accounting, timeouts, structured downstream
   errors, fallbacks, and elapsed-time behavior.
9. When using Docker 29 or newer, apply the documented temporary
   `min-api-version=1.24` daemon workaround for the Boot 2.7 image tasks.
   Restore the daemon setting after reaching Spring Boot 3.5.8 or newer.

**Exit check:** Boot 2.7.18 and Gradle 7.6.6 run on JDK 17 with Feign, MVC,
Reactor, and Resilience4j; all tests and `bootBuildImage` smoke scenarios pass
without Hystrix or Palantir.

#### B2. Introduce version catalogs after reaching Gradle 7.6.6

**Purpose:** centralize dependency declarations without changing any resolved
versions or replacing the dependency-management mechanism yet.

1. Add `gradle/libs.versions.toml` using the versions that are already working
   after the B1 migration.
2. Convert dependency declarations to catalog aliases while retaining Spring
   Dependency Management and the existing BOM imports.
3. Use the catalog for plugin versions and subsequent Spring Boot, Kotlin,
   Spring Cloud, Resilience4j, and test-library upgrades.
4. Compare resolved dependencies before and after the conversion and rerun all
   tests and image tasks.

**Exit check:** version catalogs are adopted on Gradle 7.6.6, dependency reports
are unchanged, and the build remains green.

#### B3. Convert the build to Kotlin DSL

**Purpose:** change only the build-script language after the legacy Docker
plugin has been removed and version catalogs have been established.

1. Convert settings and build scripts from Groovy DSL to Kotlin DSL without
   changing plugin versions, dependency versions, or application code.
2. Stay on Gradle 7.6.6 and JDK 17, preserving the Java and Kotlin compilation
   settings established in B1.
3. Verify equivalent plugin configuration, version-catalog aliases, compiler
   options, Java release settings, task dependencies, tests, and
   `bootBuildImage` configuration.
4. Compare resolved dependencies before and after the conversion and rerun all
   tests and image tasks.

**Exit check:** the Kotlin DSL build produces equivalent dependencies, tasks,
test results, and images, and the build remains green.

### 4. Stage C: cross the Spring Boot 3 boundary

**Purpose:** address the Spring Boot 3/Jakarta migration independently of the
final Boot patch level, HTTP client, and coroutine rewrite.

1. Upgrade **Spring Boot 2.7.18 to 3.2.12** and **Spring Cloud 2021.0.9 to
   2023.0.6**.
2. Upgrade **Kotlin 1.6.21 to 1.9.25** and switch from
   `resilience4j-spring-boot2` to `resilience4j-spring-boot3`, using the
   Resilience4j version managed by Spring Boot 3.2.
3. Stay on JDK 17, Gradle 7.6.6, Feign, MVC, and Reactor.
4. Apply required Spring Boot 3 and Spring Framework 6 configuration changes.
   The current source has no `javax.*` imports, but dependency and configuration
   behavior still need verification.
5. Update tests for the new Spring and Resilience4j integration without
   changing the public API or aggregation model.

**Exit check:** the Feign/MVC/Reactor application runs on Boot 3.2.12 and JDK
17, with all tests passing.

### 5. Stage D: reach the target Spring Boot and Java versions

1. Upgrade **Spring Boot 3.2.12 to 3.5.16** and **Spring Cloud 2023.0.6 to
   2025.0.3**. Spring Cloud remains only as a temporary OpenFeign bridge.
2. Keep Kotlin 1.9.25, Gradle 7.6.6, Feign, MVC, and Reactor.
3. Upgrade **Resilience4j to 2.3.0** and align all Resilience4j modules with
   that version.
4. Run the Gradle daemon on **JDK 17** because Gradle 7.6.6 must not run on JDK 21.
   Configure a **Java 21 toolchain** for application compilation, tests,
   and runtime verification.
5. Preserve the shared model's Java 8 bytecode with an explicit Java release
   setting.
6. Replace `kotlin-stdlib-jdk8` with `kotlin-stdlib` and use Kotlin 1.9.25
   compiler configuration supported by this Gradle version.
7. Upgrade WireMock to **3.13.3** using `org.wiremock:wiremock-standalone` and
   migrate its test dependency coordinates.

**Exit check:** the unchanged Feign/MVC/Reactor architecture passes all tests
on Boot 3.5.16 with a Java 21 application toolchain.

### 6. Stage E: replace Feign with WebClient

**Purpose:** remove Spring Cloud and migrate only the downstream HTTP client;
do not change the server stack or coroutine model in this stage.

1. Add the WebFlux client dependency alongside the existing MVC server stack.
2. Replace the four Feign interfaces with typed `WebClient` adapters returning
   cold `Mono<ResponseSection<T>>` instances.
3. Preserve provider URLs, endpoints, request bodies, response types, and the
   1-second connection and 2-second response/read timeouts.
4. Remove `DownstreamCallExecutor` and scheduler-based blocking adaptation;
   WebClient is already nonblocking.
5. Replace Feign exception handling with `WebClientResponseException` and
   WebClient connection/decoding exception handling.
6. Allow HTTP errors to pass through the circuit breaker. Decode structured
   error bodies only in the outer fallback, preserving circuit-breaker failure
   accounting and unchanged downstream error sections.
7. Keep the existing Reactor `Mono.zip` orchestration and temporary servlet
   boundary `.block()` unchanged in this stage.
8. Remove OpenFeign, `@EnableFeignClients`, `@EnableCircuitBreaker`, the Spring
   Cloud BOM, and every remaining Spring Cloud dependency.

**Exit check:** there are no Spring Cloud or Feign dependencies; the application
still uses MVC and Reactor and passes all API, resilience, and concurrency
tests using WebClient.

### 7. Stage F: move the server from MVC to WebFlux

**Purpose:** change only the server boundary while retaining the Reactor
service implementation.

1. Replace the aggregator's `spring-boot-starter-web` with
   `spring-boot-starter-webflux`.
2. Return `Mono<ProductDetailsResponse>` from the controller and remove the
   final `.block()` call.
3. Keep `Mono.zip`, `flatMap`, WebClient, and the Resilience4j Reactor operators
   unchanged.
4. Keep the downstream simulator on `spring-boot-starter-web`.
5. Verify Netty server configuration, ports, Actuator endpoints, exception
   handling, and graceful shutdown.
6. Retain suitable random-port `TestRestTemplate` tests; they can test a WebFlux
   server as an external HTTP client.

**Exit check:** the aggregator is fully reactive at the controller boundary,
with no application `.block()` and all integration tests passing.

### 8. Stage G: replace Reactor composition with coroutines

**Purpose:** change only the application concurrency and resilience APIs;
WebFlux and WebClient remain in place.

1. Add Boot-managed **coroutines 1.8.1** using `kotlinx-coroutines-core` and
   `kotlinx-coroutines-reactor`, plus coroutine test support.
2. Add `resilience4j-kotlin` and replace Reactor resilience operators with
   suspend-function decorators.
3. Change the controller and `ProductDetailsService` to suspending functions.
   Do not introduce `runBlocking`.
4. Implement product-ID aggregation with `coroutineScope` and four `async`
   calls started before awaiting results.
5. Implement name-based aggregation by awaiting resolution first, then starting
   catalog, pricing, and availability in a new `coroutineScope`.
6. Use `coroutineScope`, not `supervisorScope`, so unexpected child failures
   cancel siblings and reach the HTTP 500 handler.
7. Catch expected provider failures inside each child and return fallback
   sections so successful sibling responses are preserved.
8. Apply decorators conceptually as
   `CircuitBreaker(TimeLimiter(Bulkhead(WebClient call)))`, with fallback
   handling outside all decorators.
9. Use semaphore bulkheads with `maxWaitDuration = 0`. Verify that timeout and
   sibling cancellation reach WebClient and release bulkhead permits.
10. Remove application-level `Mono` orchestration and Reactor scheduler usage.
    Reactor remains underneath WebFlux and WebClient.

**Exit check:** the target WebFlux/coroutine architecture is running, with no
application `Mono` pipeline, `runBlocking`, or `.block()` in the request path,
and all tests passing.

### 9. Stage H: replace Spring Dependency Management with native BOM platforms

**Purpose:** change only the dependency-management mechanism. Version catalogs
were already introduced in Stage B2 and continue to supply dependency
coordinates and versions.

1. Replace Spring Dependency Management and all `dependencyManagement` blocks
   with native `platform(...)` imports of the catalog aliases for
   `spring-boot-dependencies:3.5.16` and `resilience4j-bom:2.3.0`.
2. Keep plugin versions, library versions, and application code unchanged in
   this stage.
3. Compare resolved dependencies before and after the change.
4. Run all tests and image tasks to detect differences in transitive dependency
   alignment.

**Exit check:** dependency reports are equivalent, no Spring Dependency
Management plugin remains, and the build is green.

### 10. Stage I: upgrade to the final Gradle version

1. Upgrade the wrapper from **7.6.6 to 8.14.7** only after all previous stages
   are green.
2. Switch the Gradle daemon to **JDK 21** and retain the Java 21 application
   toolchain.
3. Resolve Gradle 8 deprecations and verify the Kotlin 1.9.25 Gradle plugin
   against Gradle 8.14.7. Kotlin 1.9.25 predates full Gradle 8.14 support, so
   warnings or incompatibilities must be reviewed explicitly rather than
   silently changing the agreed Kotlin target.
4. Compare dependency reports and rerun compilation, tests, and image builds.

**Exit check:** the final Gradle 8.14.7/Kotlin DSL/JDK 21 build passes all
verification without unapproved dependency or Kotlin version changes.

### 11. Complete documentation and runtime verification

1. Update README files to describe the final WebFlux, coroutine, WebClient, and
   Resilience4j architecture.
2. Document version-catalog usage, Java toolchain requirements, image tasks,
   resilience configuration, and timeout/cancellation behavior.
3. Run the full clean build and test suite on the final stack.
4. Build both target images and run the same containerized smoke scenarios used
   for the baseline.
5. Verify success and degraded responses, concurrent timing, timeouts,
   connection failures, circuit recovery, bulkhead rejection, cancellation,
   health checks, and graceful shutdown.

**Final acceptance:** the public API and operational behavior remain compatible,
all tests and container scenarios pass, and no legacy Spring Cloud, Feign,
Hystrix, Spring Dependency Management, or Palantir configuration remains.
