# Test scenarios

## 1. Success responses

**Description:** Verify a normal request by product ID or product name returns
all four provider sections with `responseCode: OK`.

Success request by product ID:

```bash
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{
    "productId": "product-100",
    "techData": { "requestId": "success-id-1" }
  }'
```

Success request by product name:

```bash
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{
    "productName": "Wireless keyboard",
    "techData": { "requestId": "success-name-1" }
  }'
```

---
## 2. Degraded responses

**Description:** Verify a provider failure returns HTTP 200 with a degraded
provider section while the other provider sections stay `OK`.

Set up downstream to fail the catalog provider:

```bash
CATALOG_FAILURE_STATUS=503 IMAGE_VERSION=1.9-CRTN \
  docker compose up -d --force-recreate downstream
```

Degraded request:

```bash
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{
    "productId": "product-100",
    "techData": { "requestId": "degraded-1" }
  }'
```

---
## 3. Concurrent timing

**Description:** Verify an ID-based request calls all four providers
concurrently, and a name-based request resolves the product first and then
calls the remaining three concurrently.

Set up downstream with a 400 ms delay on every provider:

```bash
RESOLVER_DELAY_MS=400 CATALOG_DELAY_MS=400 PRICING_DELAY_MS=400 \
  AVAILABILITY_DELAY_MS=400 IMAGE_VERSION=1.9-CRTN \
  docker compose up -d --force-recreate downstream
```

ID-based request:

```bash
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{
    "productId": "product-100",
    "techData": { "requestId": "timing-id-1" }
  }'
```

Name-based request:

```bash
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{
    "productName": "Wireless keyboard",
    "techData": { "requestId": "timing-name-1" }
  }'
```

Expected: the ID-based request takes roughly 400 ms (the slowest provider), and
the name-based request takes roughly 800 ms (resolution plus the slowest of the
three parallel calls).

---
## 4. Timeouts

**Description:** Verify a provider that exceeds the WebClient response timeout
returns a `TIMEOUT` fallback while the other provider sections stay `OK`.

Set up downstream to delay the catalog provider beyond the 2000 ms read timeout:

```bash
CATALOG_DELAY_MS=2500 IMAGE_VERSION=1.9-CRTN \
  docker compose up -d --force-recreate downstream
```

Timeout request:

```bash
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{
    "productId": "product-100",
    "techData": { "requestId": "timeout-1" }
  }'
```

Expected: HTTP 200 after roughly 2000 ms, with `resolution`, `price`, and
`availability` `OK` and `product` set to `data: null`, `responseCode: TIMEOUT`,
and `errorMessage: "Catalog request timed out"`.

---
## 5. Connection failures

**Description:** Verify failed downstream connections return `CONNECTION_ERROR`
fallbacks while the aggregator still returns HTTP 200.

Start the stack, send one warm-up request, then stop downstream:

```bash
IMAGE_VERSION=1.9-CRTN docker compose up -d
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{"productId":"product-100"}'
docker compose stop downstream
```

Connection failure request:

```bash
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{
    "productId": "product-100",
    "techData": { "requestId": "connection-1" }
  }'
```

Expected: HTTP 200 with all four provider sections set to `data: null` and
`responseCode: CONNECTION_ERROR`; the aggregator top-level `responseCode`
remains `OK`.

---
## 6. Circuit recovery

**Description:** Verify repeated catalog failures open the catalog circuit
breaker, subsequent calls fail with `CIRCUIT_OPEN` without calling the
provider, and the circuit recovers after the 5-second open wait window.

Set up downstream so the catalog provider returns HTTP 500:

```bash
CATALOG_FAILURE_STATUS=500 IMAGE_VERSION=1.9-CRTN \
  docker compose up -d --force-recreate downstream
```

Send enough requests to reach the 20-call minimum evaluation threshold:

```bash
for i in $(seq 1 22); do
  curl -sS -X POST http://localhost:8080/products/details \
    -H 'Content-Type: application/json' \
    -d "{\"productId\":\"product-100\",\"techData\":{\"requestId\":\"circuit-$i\"}}"
  echo
done
```

Restore the catalog provider, wait past the open-state wait duration, then send
a recovery request:

```bash
IMAGE_VERSION=1.9-CRTN docker compose up -d --force-recreate downstream
sleep 6
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{
    "productId": "product-100",
    "techData": { "requestId": "circuit-recovery-1" }
  }'
```

Expected: the failing calls return `product.techData.responseCode: HTTP_ERROR`,
then subsequent calls return `CIRCUIT_OPEN` while the circuit is open. After
restoring downstream and waiting 5 seconds, the recovery request has all four
provider sections `OK`.

---
## 7. Bulkhead rejection

**Description:** Verify each provider's semaphore bulkhead rejects calls beyond
10 concurrent requests immediately with a fallback section, then releases its
permits.

Set up downstream with a 1500 ms delay on every provider:

```bash
RESOLVER_DELAY_MS=1500 CATALOG_DELAY_MS=1500 PRICING_DELAY_MS=1500 \
  AVAILABILITY_DELAY_MS=1500 IMAGE_VERSION=1.9-CRTN \
  docker compose up -d --force-recreate downstream
```

Send 15 concurrent requests:

```bash
seq 1 15 | xargs -P 15 -I{} sh -c '
  curl -sS -X POST http://localhost:8080/products/details \
    -H "Content-Type: application/json" \
    -d "{\"productId\":\"product-100\",\"techData\":{\"requestId\":\"bulkhead-{}\"}}"
  echo
'
```

Send a follow-up request after all concurrent requests finish:

```bash
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{
    "productId": "product-100",
    "techData": { "requestId": "bulkhead-follow-up-1" }
  }'
```

Expected: excess provider sections have `data: null`,
`responseCode: UNKNOWN`, and an error message like
`"Catalog request failed"`. The follow-up request returns all four provider
sections `OK`, confirming bulkhead permits were released.

---
## 8. Cancellation

**Description:** Verify client disconnects cancel in-flight coroutine calls,
propagate cancellation to WebClient, and release bulkhead permits.

Set up downstream with a 1500 ms delay on every provider:

```bash
RESOLVER_DELAY_MS=1500 CATALOG_DELAY_MS=1500 PRICING_DELAY_MS=1500 \
  AVAILABILITY_DELAY_MS=1500 IMAGE_VERSION=1.9-CRTN \
  docker compose up -d --force-recreate downstream
```

Start 12 requests and abort each connection after 200 ms:

```bash
for i in $(seq 1 12); do
  curl -sS --max-time 0.2 -X POST http://localhost:8080/products/details \
    -H 'Content-Type: application/json' \
    -d "{\"productId\":\"product-100\",\"techData\":{\"requestId\":\"cancel-$i\"}}" \
    >/dev/null &
done
wait
sleep 0.3
```

Send a follow-up request:

```bash
curl -sS -X POST http://localhost:8080/products/details \
  -H 'Content-Type: application/json' \
  -d '{
    "productId": "product-100",
    "techData": { "requestId": "cancel-follow-up-1" }
  }'
```

Expected: aborted `curl` calls time out locally, and the follow-up request
returns all four provider sections `OK`, confirming cancelled calls released
their bulkhead permits.
