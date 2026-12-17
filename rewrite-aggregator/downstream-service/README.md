# Downstream Service

A Spring Boot MVC application that simulates the resolver, catalog, pricing,
and availability providers used by the aggregator.

## API

All endpoints accept the same JSON request body and return a response section
containing business `data` and response `techData`.

| Endpoint                     | Response data                                     |
|------------------------------|---------------------------------------------------|
| `POST /resolver/details`     | Product reference resolved by product ID or name. |
| `POST /catalog/details`      | Product information.                              |
| `POST /pricing/details`      | Price and currency.                               |
| `POST /availability/details` | Stock quantity and availability.                  |

Example request:

```json
{
  "productId": "product-100",
  "techData": {
    "requestId": "request-123"
  }
}
```

For `/resolver/details`, `productId` can be replaced by `productName`, for example
`"productName": "Wireless keyboard"`. The resolver returns at most one
`ProductReference` containing the resolved `productId` and product `name`.

Example pricing response:

```json
{
  "data": {
    "productId": "product-100",
    "amount": 79.90,
    "currency": "EUR"
  },
  "techData": {
    "requestId": "request-123",
    "serviceName": "pricing",
    "instanceId": "local",
    "elapsedMs": 3,
    "responseCode": "OK",
    "errorMessage": null
  }
}
```

Successful responses use response code `OK`. HTTP errors use `HTTP_ERROR` and
include an `errorMessage` where appropriate.

## Fixtures

| Product ID    | Name              | Category    | Price      | Quantity |
|---------------|-------------------|-------------|------------|----------|
| `product-100` | Wireless keyboard | Accessories | EUR 79.90  | 12       |
| `product-200` | External monitor  | Displays    | EUR 349.00 | 4        |
| `product-300` | USB-C dock        | Accessories | EUR 49.90  | 0        |

## Configuration

| Variable                      | Default | Purpose                                  |
|-------------------------------|---------|------------------------------------------|
| `INSTANCE_ID`                 | `local` | Value for `techData.instanceId`.         |
| `SPRING_PROFILES_ACTIVE`      | None    | Optional provider profile.               |
| `RESOLVER_DELAY_MS`           | `0`     | Resolver response delay in milliseconds. |
| `RESOLVER_FAILURE_STATUS`     | None    | Optional resolver HTTP failure code.     |
| `CATALOG_DELAY_MS`            | `0`     | Catalog response delay in milliseconds.  |
| `CATALOG_FAILURE_STATUS`      | None    | Optional catalog HTTP failure code.      |
| `PRICING_DELAY_MS`            | `0`     | Pricing response delay in milliseconds.  |
| `PRICING_FAILURE_STATUS`      | None    | Optional pricing HTTP failure code.      |
| `AVAILABILITY_DELAY_MS`       | `0`     | Availability delay in milliseconds.      |
| `AVAILABILITY_FAILURE_STATUS` | None    | Optional availability failure code.      |

Supported provider profiles are `resolver`, `catalog`, `pricing`, and `availability`.
Profiles change the default instance ID; all endpoints remain enabled.
An explicit `INSTANCE_ID` overrides the profile default.

## Build and container image

With JDK 21 configured and a Docker daemon running, build the image from
`rewrite-aggregator`:

```bash
./gradlew :downstream-service:bootBuildImage
```

The task builds the executable JAR and a Paketo image tagged as
`rewrite-downstream-service:1.9-CRTN`. Run tests from `rewrite-aggregator` with
`./gradlew :downstream-service:test`. When running the Compose stack with these
images, set `IMAGE_VERSION=1.9-CRTN` to override the baseline image tag. The
image runs with `BP_JVM_VERSION=21`.
