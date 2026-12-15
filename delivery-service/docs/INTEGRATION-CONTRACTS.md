# Integration contracts: Member 4 ↔ Members 1, 2 and 3

Member 4 delivers the Delivery & Notification Service (port 8085) and three aspects. This page covers:

- how the service is wired to order-service in this repository
- what the other members still need to do
- which decisions are still open

## 1. The three aspects (for Member 2's campusdash-common)

Source: `src/main/java/com/example/campusdashcommon/`. This is the same package as order-service's
`TransactionAspect` and `AuditAspect`. Services find the classes by scanning `com.example.campusdashcommon`. The
same 8 files are copied, unchanged, into `order-service/src/main/java/com/example/campusdashcommon/`.

| File | Purpose |
|---|---|
| `ThrottlingAspect`, `Throttled` | rush-hour limit on place order → `429 ORDER_LIMIT_REACHED` |
| `RetryAspect`, `Retry` | retries transient failures of payment and inter-service calls; never 4xx |
| `ExceptionHandlingAspect` | `@AfterThrowing` on every `@RestController`: Feign errors → clear 503 / 4xx, logging |
| `GlobalExceptionHandler`, `ApiException`, `ApiError` | `@ControllerAdvice`: one error body for all services |

Dependencies:

- spring-boot-starter-webmvc
- spring-boot-starter-aspectj
- spring-tx (for the DAO exceptions)
- feign-core (from spring-cloud-starter-openfeign)

**Aspect order** (lower runs first, outermost):

| Order | Aspect | Owner |
|---|---|---|
| -400 | ExceptionHandlingAspect | Member 4 |
| -300 / -250 | SecurityAspect / LoggingAspect (suggested) | Member 2 |
| -200 | ThrottlingAspect | Member 4 |
| -100 | RetryAspect | Member 4 |
| 0 | TransactionAspect | Member 1 |
| 10 | AuditAspect | Member 1 |

Do not use `Ordered.HIGHEST_PRECEDENCE` for an aspect: it then runs before Spring's `ExposeInvocationInterceptor`,
and the advice fails.

**Open decision for Member 2**: should campusdash-common become a Maven module, or should each service keep its own
copy of the package (what both services do today)? The aspects work either way. If the package changes, the copies
must be kept identical.

## 2. Identity and roles (Member 2)

- The gateway verifies the JWT and forwards `X-User-Id`, `X-Role` and, for restaurant staff, `X-Restaurant-Id`.
  These are the same headers as order-service's `Actor`. The gateway must remove these headers from incoming
  client requests; otherwise a client could set them itself.
- Until `@RequiresRole` / SecurityAspect exists, this service checks roles with `Actor.requireRole(...)` in the
  controllers. When Member 2 publishes `@RequiresRole`, these calls become annotations. This service has no JWT
  code of its own that would compete with Member 2's.
- Gateway routes to 8085: `/api/deliveries/**`, `/api/locations/**`, `/api/notifications/**`.
- **Internal endpoints**, called only by order-service. Block them at the gateway for outside clients:
  - `POST /api/deliveries`
  - `GET /api/deliveries/order/{orderId}`
  - `POST /api/notifications`

## 3. Order Service (Member 1): what is wired in this repository

**Calls that order-service makes to this service.** The formats match its `DeliveryClient`:

| Call | When |
|---|---|
| `GET /api/locations/{id}` | validate the delivery location (`active`) when an order is placed |
| `POST /api/deliveries` | the order becomes READY (FR-25) |
| `GET /api/deliveries/order/{orderId}` | check the courier before OUT_FOR_DELIVERY / DELIVERED |
| `POST /api/notifications` | every status change (FR-28) |

**Calls that this service makes to order-service.** It calls `PUT /api/orders/{id}/status` with
`{"status": ..., "reason": null}` and the headers `X-User-Id: <courier>` and `X-Role: COURIER`. The status is
`OUT_FOR_DELIVERY` when a courier accepts, or `DELIVERED`.

**Changes made in order-service for the integration:**

| File | Change |
|---|---|
| `campusdashcommon/*` | the 8 aspect files from section 1 |
| `client/Integrations.java` | `@Retry` on every remote call; delivery calls use `campusdash.mock.delivery`; a 404 from `GET /api/locations/{id}` now gives 400 "Invalid campus delivery location" (it was 503) |
| `service/OrderService.java` | `@Throttled(key = "@cartRepository.findById(#actor.userId()).orElse(null)?.restaurantId")` on `placeOrder`: the restaurant is the one in the customer's cart |
| `application.properties` | `campusdash.mock.delivery=false`; retry and throttling defaults |

`campusdash.mock.delivery` defaults to `campusdash.mock`. With it set to `false`, order-service calls the real
delivery service while user, restaurant and payment stay mocked. Order-service's own logic is unchanged.

The `GlobalExceptionHandler` now formats order-service's errors (including its `ResponseStatusException`s) as
`ApiError`, for example `{"status":404,"error":"Not Found","code":"NOT_FOUND","message":"Order not found",...}`.

**Payment retry (Members 1 and 3)**: `processPayment` and `refund` are retried like the other calls. This is only
safe if payment-service ignores a repeated request for the same `orderId`; otherwise a customer could be charged
or refunded twice. **Member 3 must make payment and refund idempotent per `orderId`.**

## 4. Run both services together

```
# order-service (port 8083)
cd order-service && mvnw spring-boot:run
# delivery-service (port 8085), H2, real calls to order-service
cd delivery-service && set CAMPUSDASH_MOCK=false && mvnw spring-boot:run -Dspring-boot.run.profiles=h2
```

Use `ORDER_SERVICE_URL` if order-service runs on another port.

## 5. Known issues and open questions

- If order-service rejects OUT_FOR_DELIVERY when a courier accepts, the delivery request is released back to
  PENDING. A delivery request cannot belong to a cancelled order: requests are created at READY, and
  `OrderStatus.canMoveTo` only allows cancellation from PLACED or ACCEPTED.
- NFR-07 (audit of every admin action): the campus-location changes are admin actions. AuditAspect belongs to
  Member 1 and writes to order-service's database, so it is still open how other services record audits.
- Throttling counts orders in memory: with several order-service instances, each one applies its own limit.
