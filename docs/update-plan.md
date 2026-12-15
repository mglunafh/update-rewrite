# Update Plan

## Considerations

This document describes three alternative implementation options. 

- Preserve the public API, response shape, request normalization, fallback
  messages, response codes, elapsed-time semantics, and HTTP status behavior.
- Product-ID requests must call all four providers concurrently. Name-based
  requests must resolve the product first and then call catalog, pricing, and
  availability concurrently.
- Expected provider failures must become provider fallback sections so that one
  failure does not cancel otherwise successful provider responses. Unexpected
  aggregator failures must still propagate to the HTTP 500 handler.
- Structured downstream HTTP error responses must be reused unchanged while
  still counting as failures for circuit-breaker accounting.
- JDK 21 `StructuredTaskScope` is a preview API. Do not base the implementation
  on preview features or require `--enable-preview`.
- Enabling virtual threads does not itself make downstream calls concurrent.
  Explicit executor, future, coroutine, or reactive coordination is still
  required.
- Cancellation must reach unfinished downstream calls. Blocking `RestClient`
  calls need reliable thread interruption; coroutine and Reactor `WebClient`
  calls should use their native cancellation propagation.
- Use `TimeLimiter` and `CircuitBreaker` in every option. Use a semaphore
  `Bulkhead` with virtual threads, coroutines, and Reactor. A
  `ThreadPoolBulkhead` is appropriate only when blocking work is deliberately
  assigned to a fixed platform-thread pool.
- Define decorator order explicitly. The circuit breaker must observe HTTP,
  timeout, and decoding failures, while the outer fallback must handle open
  circuits, timeouts, bulkhead rejection, and provider errors.
- Version catalogs centralize dependency coordinates and versions but do not
  replace BOM alignment. Use native Gradle `platform(...)` imports for the
  Spring Boot and Resilience4j BOMs.
- Only the aggregator service needs its web stack changed. The reusable
  downstream simulator can remain a Spring MVC application.

## Target versions

| Component             | Target version or technology                                            |
|-----------------------|-------------------------------------------------------------------------|
| Gradle                | **8.14.7**, using Gradle Kotlin DSL                                     |
| Application JDK       | **21**                                                                  |
| Shared model bytecode | **Java 8**                                                              |
| Kotlin                | **1.9.25**                                                              |
| Kotlin coroutines     | **1.8.1**, managed by Spring Boot, for coroutine-based options          |
| Spring Boot           | **3.5.16**                                                              |
| Spring Framework      | **6.2.19**, managed by Spring Boot                                      |
| HTTP client           | **`RestClient`** for option 1; **`WebClient`** for options 2 and 3      |
| Resilience            | **Resilience4j 2.3.0**, using CircuitBreaker, TimeLimiter, and Bulkhead |
| Reactor               | **2024.0.18** BOM, managed by Spring Boot, where applicable             |
| Jackson               | **2.21.4** BOM, managed by Spring Boot                                  |
| Lombok                | **1.18.46**                                                             |
| JUnit Jupiter         | **5.12.2**, managed by Spring Boot                                      |
| Mockito               | **5.17.0**, managed by Spring Boot                                      |
| WireMock              | **3.13.3**, using `org.wiremock:wiremock-standalone`                    |
| Dependency versioning | Gradle **version catalogs** with native `platform(...)` BOM imports     |
| Container images      | Spring Boot **`bootBuildImage`**                                        |

Spring Cloud, OpenFeign, Hystrix, the Spring Dependency Management plugin, and
the Palantir Docker plugin are removed from the target stack.

## Common migration work

1. Upgrade the wrapper and convert the build to Gradle Kotlin DSL.
2. Introduce the version catalog and replace Spring Dependency Management with
   native Spring Boot and Resilience4j BOM platforms.
3. Configure a Java 21 toolchain for the applications and preserve Java 8
   bytecode for the shared model.
4. Remove Spring Cloud, Feign, Hystrix, their annotations, and their
   configuration from the aggregator.
5. Introduce typed Spring HTTP clients for resolver, catalog, pricing, and
   availability, retaining independent base URLs and the 1-second connect and
   2-second read timeouts.
6. Move downstream error extraction from Feign exceptions to the selected
   Spring client's HTTP exceptions. Decode structured error bodies inside the
   circuit-breaker-decorated operation and apply fallbacks outside it.
7. Configure separate resilience instances for each provider, with a 3-second
   overall time limit and an explicit concurrency limit.
8. Migrate focused client tests and preserve the existing integration tests for
   success, degraded responses, malformed responses, timeouts, connection
   failures, circuit opening and recovery, request metadata, and concurrency.
9. Add bulkhead saturation, cancellation, and decorator-order tests appropriate
   to the selected option.
10. Replace Palantir image tasks with `bootBuildImage` and update the README
    files and runtime configuration.

## Option 1: Spring MVC, virtual threads, and RestClient

### Implementation plan

1. Retain `spring-boot-starter-web` and replace each Feign interface with a
   typed `RestClient` adapter.
2. Enable virtual threads with `spring.threads.virtual.enabled=true` and manage
   any application-owned virtual-thread executor with a defined shutdown
   lifecycle.
3. Replace Hystrix decorators with programmatic Resilience4j decorators and an
   outer provider fallback.
4. Use a semaphore `Bulkhead`; do not introduce a fixed
   `ThreadPoolBulkhead` merely to reproduce Hystrix thread pools.

For the executor/future variant:

1. Submit the four independent calls to a virtual-thread executor and wait for
   their results on the virtual request thread.
2. Handle expected failures inside each task and cancel unfinished tasks if an
   unexpected failure or request interruption occurs.
3. Use Resilience4j future/`CompletionStage` integration for `TimeLimiter`,
   `CircuitBreaker`, and `Bulkhead` without assuming that every
   `CompletableFuture` cancellation interrupts its underlying task.
4. Do not use JDK 21 preview `StructuredTaskScope` APIs.

For the coroutine variant:

1. Add coroutine support and use suspending service methods. Spring MVC also
   supports suspending controller methods, so `runBlocking` is not required.
2. Use `coroutineScope` and `async` for parallel provider calls. Keep expected
   provider failures inside each child so an unexpected failure still cancels
   its siblings.
3. Execute blocking `RestClient` calls with `runInterruptible` on a
   virtual-thread dispatcher so coroutine cancellation interrupts the blocking
   operation.
4. Use Resilience4j Kotlin suspend-function decorators and add coroutine test
   support.

### Key validation

- Prove that virtual threads execute the downstream calls concurrently.
- Verify interruption for both HTTP read timeout and overall `TimeLimiter`
  expiry, including bulkhead-permit release and executor cleanup.
- For the future variant, test cancellation of unfinished sibling tasks rather
  than only waiting for every task to finish.
- For the coroutine variant, test cancellation through `runInterruptible` and
  avoid blocking bulkhead waits.

### Trade-offs

This option retains Tomcat and the existing MVC stack and works well with
blocking libraries. The future variant requires manual structured-concurrency
and cancellation logic. The coroutine variant is cleaner but combines blocking
HTTP, virtual threads, and coroutine bridging, making cancellation tests
especially important.

## Option 2: Spring WebFlux and coroutines

### Implementation plan

1. Replace the aggregator's web starter with `spring-boot-starter-webflux` and
   implement typed nonblocking `WebClient` adapters.
2. Add coroutine core, Reactor integration, Resilience4j Kotlin integration,
   and coroutine test dependencies using the Spring Boot BOM.
3. Change the controller and aggregation service to suspending functions and
   remove the final `.block()` boundary.
4. Implement product-ID aggregation with `coroutineScope` and four `async`
   calls. Implement name-based aggregation by awaiting resolution before
   entering a scope for the three remaining calls.
5. Use `coroutineScope`, not `supervisorScope`, so unexpected child failures
   cancel sibling calls and propagate to the existing HTTP 500 handler.
6. Decorate each suspending provider call conceptually as
   `CircuitBreaker(TimeLimiter(Bulkhead(WebClient call)))`, then apply the
   provider fallback outside the decorators.
7. Use a semaphore `Bulkhead` with `maxWaitDuration = 0` so bulkhead acquisition
   never blocks a coroutine or event-loop thread.
8. Use Resilience4j's coroutine `TimeLimiter`, which delegates to `withTimeout`
   and cancels the coroutine. Do not rely on `cancelRunningFuture`, which is
   ignored by the suspend-function integration.

### Key validation

- Verify that `async` calls are concurrent and that no `runBlocking` or blocking
  HTTP call enters the request path.
- Verify that coroutine cancellation cancels the underlying `WebClient` request
  and unfinished sibling calls.
- Verify circuit-breaker accounting for HTTP errors, decode failures, and
  timeout cancellation without converting expected failures into aggregator
  failures.
- Use coroutine test utilities for focused service and resilience tests while
  retaining random-port HTTP integration tests.

### Trade-offs

This option provides readable imperative-style Kotlin, native structured
concurrency, and nonblocking cancellation. It requires the broadest programming
model rewrite: controller, service, clients, decorators, and focused tests all
move away from the current Reactor implementation.

## Option 3: Spring WebFlux and Reactor

### Implementation plan

1. Replace the aggregator's web starter with `spring-boot-starter-webflux` and
   implement typed nonblocking `WebClient` adapters returning cold
   `Mono<ResponseSection<T>>` instances.
2. Remove `DownstreamCallExecutor` and its scheduler-based blocking adaptation.
3. Preserve the current `Mono.zip` product-ID flow and the resolver-then-
   `flatMap` name-based flow.
4. Return `Mono<ProductDetailsResponse>` from the controller and remove the
   final `.block()` call.
5. Apply Resilience4j Reactor `CircuitBreakerOperator`, `TimeLimiterOperator`,
   and `BulkheadOperator` with deferred transformation so decoration occurs per
   subscription.
6. Use the conceptual decorator order
   `CircuitBreaker(TimeLimiter(Bulkhead(WebClient call)))`, followed by
   `onErrorResume` for the provider fallback.
7. Use a semaphore `Bulkhead` with `maxWaitDuration = 0`; do not block Reactor
   event-loop threads.
8. Keep expected provider failures inside each provider pipeline so they become
   response sections before reaching `Mono.zip`. Allow unexpected errors and
   cancellation to propagate so `Mono.zip` cancels unfinished sibling
   subscriptions.

### Key validation

- Use `StepVerifier` for focused client, fallback, timeout, circuit, and
  aggregation tests.
- Verify that no provider call is subscribed before its intended point in the
  name-based flow and that all independent calls are subscribed concurrently.
- Verify that `TimeLimiterOperator` cancels the upstream `WebClient`
  subscription and that unexpected errors cancel sibling subscriptions.
- Retain suitable random-port `TestRestTemplate` integration tests; WebFlux as
  the server stack does not require all external HTTP tests to use
  `WebTestClient`.

### Trade-offs

This option preserves the existing reactive orchestration and has the smallest
semantic migration surface. It also removes scheduler-based blocking adaptation
and the servlet boundary block. Its main cost is reactive readability:
`Mono.zip` tuples and nested `onErrorResume` handling remain less direct than
coroutine `async`/`await` and `try`/`catch`.

## Containerized verification

Real application launches complement automated tests. Docker Compose runs the
aggregator and three independent instances of a reusable downstream
application. Each downstream container has its own hostname and independently
configurable response delays and failures.

The same smoke scenarios run against the Palantir-built baseline images and
the `bootBuildImage` target images. The migration must preserve image names,
environment variables, JVM options, ports, health checks, and runtime
permissions where applicable.
