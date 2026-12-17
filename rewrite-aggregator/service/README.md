# Aggregator Service

A Spring Boot WebFlux service that aggregates product resolution, catalog,
pricing, and availability data. It uses suspending controller and service
functions, Kotlin coroutine `coroutineScope`/`async` orchestration, nonblocking
typed `WebClient` adapters, and Resilience4j circuit breakers, time limiters,
and semaphore bulkheads. It uses the shared Java models from the `model`
submodule.

## API

### `POST /products/details`

Accepts a product ID or product name. A nonblank product ID takes precedence
when both are supplied.

ID-based request:

```json
{
  "productId": "product-100",
  "techData": {
    "requestId": "request-123"
  }
}
```

Name-based request:

```json
{
  "productName": "Wireless keyboard",
  "techData": {
    "requestId": "request-123"
  }
}
```

`techData` and `techData.requestId` are optional. The service preserves a
nonblank incoming request ID or generates a UUID. It creates a normalized
request rather than mutating the supplied object.

A request in which both `productId` and `productName` are missing or blank is
rejected with HTTP 400.

### Successful response

Each provider section contains the original business `data` and `techData`. The
top-level `techData` describes the aggregator's own execution.

```json
{
  "resolution": {
    "data": {
      "productId": "product-100",
      "name": "Wireless keyboard"
    },
    "techData": {
      "requestId": "request-123",
      "serviceName": "resolver",
      "instanceId": "resolver",
      "elapsedMs": 3,
      "responseCode": "OK",
      "errorMessage": null
    }
  },
  "product": {
    "data": {
      "id": "product-100",
      "name": "Wireless keyboard",
      "description": "Compact wireless keyboard",
      "category": "Accessories"
    },
    "techData": {
      "requestId": "request-123",
      "serviceName": "catalog",
      "instanceId": "catalog",
      "elapsedMs": 4,
      "responseCode": "OK",
      "errorMessage": null
    }
  },
  "price": {
    "data": {
      "productId": "product-100",
      "amount": 79.90,
      "currency": "EUR"
    },
    "techData": {
      "requestId": "request-123",
      "serviceName": "pricing",
      "instanceId": "pricing",
      "elapsedMs": 3,
      "responseCode": "OK",
      "errorMessage": null
    }
  },
  "availability": {
    "data": {
      "productId": "product-100",
      "quantity": 12,
      "inStock": true
    },
    "techData": {
      "requestId": "request-123",
      "serviceName": "availability",
      "instanceId": "availability",
      "elapsedMs": 2,
      "responseCode": "OK",
      "errorMessage": null
    }
  },
  "techData": {
    "requestId": "request-123",
    "serviceName": "aggregator",
    "instanceId": "local",
    "elapsedMs": 12,
    "responseCode": "OK",
    "errorMessage": null
  }
}
```

Provider failures can produce a degraded HTTP 200 response. Consumers should
inspect each section's `techData.responseCode` and `errorMessage` to determine
which business data is unavailable.

## Aggregation logic

### Product ID supplied

1. Normalize the request and its request ID.
2. Enter a `coroutineScope` and start four `async` calls for resolver, catalog,
   pricing, and availability before awaiting any result.
3. Execute the decorated nonblocking calls through `WebClient`.
4. Await all four results and preserve their sections with the aggregator's
   top-level technical metadata.

The four calls are independent because the incoming product ID can be sent
directly to catalog, pricing, and availability. Total elapsed time normally
approximates the slowest call rather than the sum of all four calls.

### Only product name supplied

1. Call the resolver first and await its result.
2. Require a successful resolver section containing a nonblank product ID.
3. Create a new downstream request containing the resolved ID and the same
   request ID.
4. Enter a new `coroutineScope` and start catalog, pricing, and availability
   with three `async` calls before awaiting them.
5. Preserve the original resolution section together with the three subsequent
   sections.

If resolution fails, returns no product, or contains no usable product ID, the
remaining providers are not called. Their response sections stay `null`; the
service does not fabricate sections for calls that never happened. Total
elapsed time for a successful name-based request normally approximates the
resolution time plus the slowest of the three subsequent calls.

`ProductDetailsService` uses `coroutineScope`, not `supervisorScope`. Expected
provider failures are caught inside each child call and converted to fallback
sections, so successful sibling sections are preserved. Unexpected failures
propagate out of the scope, cancel unfinished sibling calls, and reach the HTTP
500 exception handler. Client disconnects and parent cancellation propagate
through the suspend call chain to WebClient and release any held bulkhead
permits.

## Errors and fallbacks

Each typed `WebClient` adapter has separate Resilience4j circuit-breaker and
time-limiter instances, named with the original command key, and a
provider-specific semaphore bulkhead. The decorators are applied in this order:

```text
circuitBreaker.withCircuitBreaker {
    timeLimiter.withTimeLimiter {
        bulkhead.withBulkhead {
            webClientCall()
        }
    }
}
```

Fallback handling is outside all decorators. WebClient calls are already
nonblocking, and coroutine cancellation is rethrown rather than turned into a
fallback section.

For downstream HTTP 4xx/5xx responses, the failed WebClient call passes through
the circuit breaker as a failure before the outer fallback attempts to decode
the structured `ResponseSection` body from the `WebClientResponseException`
with the application-context `ObjectMapper`. A valid downstream error section
is reused unchanged, including its original `techData` and `elapsedMs`.
Connection, read-timeout, and decoding failures are classified into local
fallbacks.

If a coroutine is cancelled while waiting, cancellation propagates through the
TimeLimiter and Bulkhead decorators to the underlying WebClient request. The
semaphore bulkhead permits are released when the decorated call exits.

The bulkhead is a semaphore bulkhead with `maxConcurrentCalls = 10` and
`maxWaitDuration = 0`: calls beyond the limit fail immediately with a local
fallback instead of queuing.

A local fallback is created when no usable structured error body is available,
or when another failure occurs. Local fallbacks:

- contain `data: null`;
- preserve the request ID;
- use the logical provider name as `serviceName`;
- identify the aggregator instance executing the fallback;
- include a safe error message and total call-plus-fallback elapsed time.

Supported response codes are:

| Code | Meaning |
| --- | --- |
| `OK` | Successful provider or aggregator execution. |
| `TIMEOUT` | WebClient response/read timeout or Resilience4j TimeLimiter timeout. |
| `CIRCUIT_OPEN` | The Resilience4j circuit breaker short-circuited the call. |
| `CONNECTION_ERROR` | The downstream connection failed. |
| `HTTP_ERROR` | A downstream HTTP error or invalid API request. |
| `UNKNOWN` | An unexpected decoding, provider, or aggregator failure. |

Invalid requests and unexpected aggregator failures use the same response shape
as a regular response, with all provider sections set to `null` and only the
top-level `techData` populated:

```json
{
  "resolution": null,
  "product": null,
  "price": null,
  "availability": null,
  "techData": {
    "requestId": "generated-request-id",
    "serviceName": "aggregator",
    "instanceId": "local",
    "elapsedMs": 0,
    "responseCode": "HTTP_ERROR",
    "errorMessage": "Either productId or productName must be provided"
  }
}
```

Invalid or malformed requests return HTTP 400 with `HTTP_ERROR`. Unexpected
aggregation failures return HTTP 500 with `UNKNOWN` and the safe message
`Product details aggregation failed`.

## Configuration

Provider base URLs are independent, so the service can call one combined
downstream application or four separately deployed providers.

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `INSTANCE_ID` | `local` | Aggregator `techData.instanceId`. |
| `RESOLVER_URL` | `http://localhost:8081` | Product resolver base URL. |
| `CATALOG_URL` | `http://localhost:8081` | Catalog provider base URL. |
| `PRICING_URL` | `http://localhost:8081` | Pricing provider base URL. |
| `AVAILABILITY_URL` | `http://localhost:8081` | Availability provider base URL. |
| `DOWNSTREAM_CONNECT_TIMEOUT_MS` | `1000` | WebClient connection timeout. |
| `DOWNSTREAM_READ_TIMEOUT_MS` | `2000` | WebClient response/read timeout. |

The corresponding YAML properties are:

```yaml
aggregator:
  instance-id: ${INSTANCE_ID:local}

downstream:
  resolver-url: ${RESOLVER_URL:http://localhost:8081}
  catalog-url: ${CATALOG_URL:http://localhost:8081}
  pricing-url: ${PRICING_URL:http://localhost:8081}
  availability-url: ${AVAILABILITY_URL:http://localhost:8081}
  connect-timeout-ms: ${DOWNSTREAM_CONNECT_TIMEOUT_MS:1000}
  read-timeout-ms: ${DOWNSTREAM_READ_TIMEOUT_MS:2000}
```

Default HTTP and Resilience4j settings:

| Setting | Value |
| --- | --- |
| WebClient connect timeout | 1000 ms |
| WebClient response/read timeout | 2000 ms |
| TimeLimiter timeout | 3000 ms |
| Circuit sliding window | 10 seconds, time-based |
| Minimum calls before circuit failure-rate evaluation | 20 |
| Circuit failure-rate threshold | 50% |
| Circuit open wait duration | 5000 ms |
| Permitted calls in half-open state | 1 |
| Resolver circuit/time-limiter and bulkhead keys | `resolverDetails` / `resolver` |
| Catalog circuit/time-limiter and bulkhead keys | `catalogDetails` / `catalog` |
| Pricing circuit/time-limiter and bulkhead keys | `pricingDetails` / `pricing` |
| Availability circuit/time-limiter and bulkhead keys | `availabilityDetails` / `availability` |
| Maximum concurrent calls per provider bulkhead | 10 |
| Bulkhead maximum wait duration | 0 ms |

The longer TimeLimiter timeout allows WebClient's response/read timeout to fire
first during normal operation. All four providers use Resilience4j 2.3.0.
Resilience4j instances are created explicitly through registries in
`ResilienceRegistries`; the service does not rely on Spring AOP annotations.

## Container image

With JDK 21 configured and a Docker daemon running, build the image from
`rewrite-aggregator`:

```bash
./gradlew :service:bootBuildImage
```

The task builds the executable JAR and a Paketo image tagged as
`rewrite-aggregator:1.9-CRTN`. When running the Compose stack with these
images, set `IMAGE_VERSION=1.9-CRTN` to override the baseline image tag. The
image runs with `BP_JVM_VERSION=21`.

## Tests

From `rewrite-aggregator`, run:

```bash
./gradlew :service:test
```

The test suite includes focused coroutine/WebClient adapter decorator tests
covering circuit breaking, timeouts, semaphore bulkhead rejection, cancellation
propagation, structured downstream errors, and local fallbacks; WebFlux
request-validation tests; and random-port Spring Boot integration tests using
`TestRestTemplate` and WireMock against the embedded Netty server.
