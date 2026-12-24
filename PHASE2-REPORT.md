# CampusDash: Phase 2 report

State of the local project on 23/12/2026, after the corrective work that followed the final audit. It is compared with `main`
on GitHub (7cb8e2d). GitHub was only read; nothing was committed or pushed.

## Result

The six services are integrated and work end to end. The project does **not** meet 100% of the documents:

| Requirement | State |
|---|---|
| **NFR-01** (95% of requests under 2 seconds with 100 users) | **Not met** in the measurements: 86% on a normal start. |
| **NFR-04** (each service can be scaled independently) | **Partly verified.** Two copies of each of the five services work on a shared database. The gateway knows one address per service, so real scaling also needs a load balancer, which is not part of the project. |

Everything else in the tables below was checked in a running system or by an automated test.

## Corrective work after the audit

### Data consistency

| Problem found | Correction | Checked by |
|---|---|---|
| Databases were in memory. After restarting only order-service, its order numbers began at 1 again, and a new order was treated as paid with **another customer's** payment. | Every service keeps its data in an H2 file. Every order also has a unique reference (UUID) that is never used twice. | every service killed and restarted alone, 15 of 15 |
| payment- and delivery-service recognised an order by its number only. | They use the order's reference. A payment request with the same reference but another order, customer or amount is refused (`409 PAYMENT_MISMATCH`). | PaymentServiceTest, PaymentAdminIntegrationTest |
| Two copies of delivery-service saved the same notification twice. | Unique constraint on order, status and recipient. The same protection exists for delivery requests. | 20 of 20 rounds, 4 calls at once on two copies |
| An order could be refunded while the restaurant started preparing it. | The status is changed first, and only one of two simultaneous changes can be saved. The refund follows, only for an order that is really cancelled or rejected. | 20 of 20 rounds on two copies of order-service |
| A refund, delivery request or notification could be lost if order-service stopped at the wrong moment. | It is saved in the same transaction as the status change and sent afterwards. | OrderFlowIntegrationTest; order-service killed with a waiting refund |
| Two copies of order-service could, in a very short window, create two unpaid orders for one customer. | Checked again inside the transaction. | 5 of 5 rounds, 4 calls at once |
| `HEAD` requests could reach two internal `GET` endpoints through the gateway (status code only, no data). | Blocked like `GET`. | ApiGatewayTest, live |

One consequence: when payment-service is down, a cancellation now succeeds at once and the refund follows when payment-service is
back. Before, the cancellation failed with 503.

### Features removed because the documents do not ask for them

1. The gateway no longer asks user-service about the account on every request (`401 ACCOUNT_CHANGED` is gone).
2. Messages are no longer sent again endlessly; see the next section.
3. An order that is still waiting for its payment cannot be cancelled. UC-08 covers paid orders. The customer retries the payment.
4. The setting that declined the first payment attempts is gone.

### Limited retries (NFR-03)

- A call to another service is tried 3 times, with short waits (0.5 and 1 second) in between.
- A refund, delivery request or notification that still fails is tried again later: at most 10 attempts, waiting 5 seconds at
  first and up to 5 minutes, about 20 minutes in total.
- After the last attempt, or when the other service rejects it, the message is logged as `PERMANENTLY FAILED` and stays in the
  table `outgoing_messages` with `failed = true` and its last error. It is not sent again by itself and does not hold up others.

This needs one table and one scheduled task in order-service. It replaces the endless resending.

### Documentation

`docs/INTEGRATION-CONTRACTS.md` is again the original file. It had been rewritten during phase 2 without permission, and the
earlier report wrongly listed it as new. Its copy in delivery-service had the same text and was
removed. It describes the plan **before** the integration, so some parts differ from the code: the aspects are now in one
library, and the courier's updates go to `/api/internal/orders/{id}/status`. The paths they list for payments, deliveries and notifications are
still right; the calls now also carry `orderReference`. The three PDFs are unchanged.

## Tests

All of these were run again after the last code change they concern.

| Module | Tests | Result |
|---|---|---|
| campusdash-common | 49 | pass |
| order-service | 27 | pass |
| user-service | 21 | pass |
| restaurant-service | 8 | pass |
| payment-service | 32 | pass |
| delivery-service | 38 | pass |
| api-gateway | 13 | pass |
| **Total** | **188** | **all pass** |

The tests for the web pages and for the courier's list were added last; only api-gateway and delivery-service were run again
after that. It was 178 before the corrective work. Tests of the removed features were deleted, and tests for the corrections were added.

Live checks with the real services, over HTTPS unless noted, mocks off:

| Check | Result |
|---|---|
| End to end, all roles and use cases | 53 of 53 |
| Outages of payment-, delivery- and user-service | 9 of 9 |
| Kill and restart each of the five services alone | 15 of 15 |
| Access: 29 path tricks, 44 endpoints with wrong roles, other people's data, restart | 14 of 14 |
| Two copies of order-service: refund race, 24 orders at once (called directly) | 4 of 4 |
| Two copies of order-service: same cart, rush-hour limit (called directly) | 7 of 7 |
| Two copies of user-, restaurant-, payment- and delivery-service (called directly; delivery without order-service) | 8 of 8 |
| Limited retries, with 4 attempts and short waits to save time (called directly) | 5 of 5 |
| `start-all.ps1` and `demo.ps1` in a copy of the project | 37 of 37 |

Two of the 53 end-to-end checks changed: the one that expected a deactivated user's token to be refused now confirms that it
stays valid until it expires, and the one that reads a delivery directly now sends the order's reference.

### NFR-01: 100 users, full workflow

Each user browses, fills the cart, asks for the total, orders, tracks the order, and reads the history and notifications, without
pauses. Everything, including the 100 users, ran on one laptop with its processor at about 80%.

| Start | Under 2 s in the first round | Best round | Last rounds together |
|---|---|---|---|
| `start-all.ps1` (normal start), 14 rounds | 62% | 91% | 86% (last 7) |
| Test setup with other Java options, 5 rounds | 63% | 99% | 95% (94.8%, last 3) |

The target is 95%. It was reached only in two single rounds of the second setup, so NFR-01 is **not** satisfied. No request
failed. The slowest step is placing an order, which calls three other services. Separate computers might be faster; this was not
tested. The other half of NFR-01, logging slow calls, works (`SLOW CALL`).

### Verified, and only possible

| Topic | Verified | Not verified |
|---|---|---|
| NFR-04 | each service starts alone; two copies of five services on a shared H2 database | a load balancer, two gateways, copies on several computers |
| SQL Server (optional, delivery-service only) | run on SQL Server 2022 Express (2026-12-23): setup script, new database, upgrade from V1, 37/37 module tests, 53/53 full workflow, kill and restart, two copies at once | other SQL Server versions; performance (NFR-01) on SQL Server |
| Data after a crash | the process was killed at once, several times | a power failure of the computer |

## Functional requirements

"Live" = checked with all services running.

| ID | Requirement | Status | Evidence |
|---|---|---|---|
| FR-01, 02 | Register; log in and get a token | met | live |
| FR-03 | One role per user | met | live, AdminUserTest |
| FR-04 | View and update profile | met | live |
| FR-05 | Reject missing, invalid or expired token | met | live, ApiGatewayTest |
| FR-06, 07 | List restaurants; menu search and filter | met | live |
| FR-08 to 10 | Manage menu, availability, open/close | met | live |
| FR-11 | Admin manages restaurants | met | live, RestaurantAdminIntegrationTest |
| FR-12 to 15 | Cart, validation, place order, total | met | live |
| FR-16, 17 | Accept/reject; status flow, invalid steps refused | met | live, OrderStatusTest |
| FR-18, 19 | Track, history, cancel before preparation | met | live |
| FR-20, 21 | Mock payment, coupon | met | live |
| FR-22 | Student discount | met | live |
| FR-23 | Receipt and refund | met | live, also after an outage |
| FR-24 | Admin manages coupons | met | live |
| FR-25 | Delivery request when ready | met | live, also after an outage |
| FR-26, 27 | Couriers see and accept requests | met | live, two at once |
| FR-28, 30 | Status notifications to customer, restaurant and courier | met | live, no duplicates with two copies |
| FR-29 | Admin manages locations | met | live |
| FR-31 | Admin manages users | met | live; a deactivated user cannot log in |
| FR-32, 33 | Audit log and reports | met | live |
| VR-A2 | Admin manages discount rules | met | live |
| UC-01 step 4 | Taken to the page for the role | met | web pages in api-gateway, checked in Chrome for all four roles |
| UC-04 | See the total, then pay; retry a declined payment | met | live, OrderFlowIntegrationTest |
| UC-08 | Cancel before preparation, with refund | met | live |

## Non-functional requirements

| ID | Requirement | Status | Evidence or gap |
|---|---|---|---|
| NFR-01 | 95% under 2 s, 100 users; slow calls logged | **not met** (logging works) | see the measurements above |
| NFR-02 | BCrypt, token and role, HTTPS | met | live; the certificate is self-signed, for development only |
| NFR-03 | Others keep working, clear error, limited retries | met | live; placing a new order needs user-, restaurant-, payment- and delivery-service |
| NFR-04 | Deploy and scale each service independently | **partly verified** | see "Verified, and only possible" |
| NFR-05 | Order in at most 5 steps, clear errors | met | choose a restaurant, add an item, open the cart, choose the place, pay; one error format. Not tried with real users |
| NFR-06 | Crosscutting logic in one place | met | all shared aspects in campusdash-common, DiscountAspect in payment-service |
| NFR-07 | Audit every order change and admin action | met | live |
| NFR-08 | Order with its items; no payment without order | met | the order is saved before payment; see the note |
| NFR-09 | JSON REST APIs with OpenAPI | met | live on all five services |
| NFR-10 | Unit tests per service, aspects testable alone | met | every aspect has its own test |

Note on NFR-08: after a **declined** payment the order is removed (UC-04, 4a), but payment-service keeps the attempt, marked
FAILED. No money moved, so this is read as "no payment".

## Web pages

Added on 23/12/2026 with the owner's approval, because UC-01 asks for a page per role. They are in
`api-gateway/src/main/resources/static` (11 files) and use the existing API, plus one new endpoint in delivery-service: `GET /api/deliveries/mine`, the
courier's accepted deliveries, also approved by the owner. 45 of 45 checks in Chrome passed: every
role's pages, wrong password, invalid coupon, rejection, cancellation, expired login, and the courier page at phone width.
Retrying an unfinished payment was checked separately.

## Known limits


- A deactivated user, or one whose role changed, can use an existing token until it expires (2 hours).
- An order whose payment result is unknown blocks new orders of that customer until the payment is retried successfully or declined.
- A refund that failed permanently must be noticed by someone in the log or the table. Repeating the cancellation or rejection
  sends it again.
- Order numbers can skip (for example from 1 to 33) after order-service was killed. They are never reused.
- The database files grow by roughly 16 KB per change, because no saved change may be lost. This suits development and a demo,
  not long real use.
- To empty the project, delete the `data` folders of **all** services, not of one.
- The JWT secret, first admin password and HTTPS certificate are public development defaults. RUNNING.md lists what to set.
- When user-service is down, new orders get a 503 instead of being charged without the student discount.
- The rush-hour limit can be exceeded slightly when two copies accept orders at exactly the same moment.

## Changes per service, compared with GitHub

- **campusdash-common**: the single home of the shared aspects. New: audit of admin actions, retry on a declined result,
  rush-hour limit counted in the database, PerformanceAspect moved in.
- **order-service**: total shown before payment; one lock per customer or order; no double orders; declined payments retried;
  unique order reference; status first, then refund; limited sending of messages; mocks off; data in a file.
- **payment-service**: real student check; discount rules editable by the admin; receipts private; decline rule by amount instead
  of a fixed customer number; payments tied to the order's reference; data in a file.
- **delivery-service**: couriers notified of new requests; read/unread notifications; an order whose location was deactivated
  still gets its delivery; no duplicates with several copies; H2 file by default, SQL Server optional.
- **restaurant-service**: restaurant location; shared role check; audit; data in a file.
- **user-service**: audit; data in a file.
- **api-gateway**: HTTPS; clear 503 when a service is down; new routes; internal endpoints also blocked for `HEAD`.
- **scripts and guides**: start and demo cover all six services from any folder.

## Restructuring

Done on 23/12/2026 at the owner's request, after the tests above and with the same behaviour:

- One `pom.xml`, Maven wrapper and `.gitignore` in the project folder replace the wrapper and `.gitignore` of every module.
- `database/` and `docs/DELIVERY-API.md` moved from delivery-service to the project folder.
- `OrderService` (883 lines) was split: `CartService` has the cart and its price, `OrderReportService` the reports and the audit
  log. order-service uses the shared `CurrentUser` instead of its own `Actor`.
- Removed: the second copy of the contracts document and the `.github` folder, which only held files of a VS Code extension
  (VS Code may create it again).

Run again afterwards, from a clean copy: all 188 tests, `start-all.ps1`, `demo.ps1`, 53 of 53 end-to-end checks, 45 of 45
checks in Chrome, and 11 of 11 checks with two copies of order-service.

## Files

The lists below are from before the restructuring.

Not listed: `.idea/` and `data/` from GitHub (editor settings and a database file) were not copied to the local project. The files
in `docs/` are the originals. This report itself is also new.

### Modified (94)

**(project folder)**
- `.gitignore`
- `README.md`
- `RUNNING.md`

**api-gateway**
- `README.md`
- `src/main/java/com/example/api_gateway/AccessRules.java`
- `src/main/java/com/example/api_gateway/ApiGatewayApplication.java`
- `src/main/java/com/example/api_gateway/AuthenticationFilter.java`
- `src/main/resources/application.properties`
- `src/test/java/com/example/api_gateway/ApiGatewayTest.java`

**campusdash-common**
- `README.md`
- `pom.xml`
- `src/main/java/com/example/campusdashcommon/AuditAspect.java`
- `src/main/java/com/example/campusdashcommon/CurrentUser.java`
- `src/main/java/com/example/campusdashcommon/Retry.java`
- `src/main/java/com/example/campusdashcommon/RetryAspect.java`
- `src/main/java/com/example/campusdashcommon/SecurityAspect.java`
- `src/main/java/com/example/campusdashcommon/ThrottlingAspect.java`
- `src/test/java/com/example/campusdashcommon/RetryAspectTest.java`
- `src/test/java/com/example/campusdashcommon/ThrottlingAspectTest.java`

**delivery-service**
- `README.md`
- `docs/DELIVERY-API.md`
- `pom.xml`
- `src/main/java/com/example/delivery_service/DeliveryServiceApplication.java`
- `src/main/java/com/example/delivery_service/client/OrderServiceAdapter.java`
- `src/main/java/com/example/delivery_service/client/OrderServiceClient.java`
- `src/main/java/com/example/delivery_service/controller/CampusLocationController.java`
- `src/main/java/com/example/delivery_service/controller/DeliveryController.java`
- `src/main/java/com/example/delivery_service/controller/NotificationController.java`
- `src/main/java/com/example/delivery_service/dto/Contracts.java`
- `src/main/java/com/example/delivery_service/model/Delivery.java`
- `src/main/java/com/example/delivery_service/model/Notification.java`
- `src/main/java/com/example/delivery_service/model/RecipientType.java`
- `src/main/java/com/example/delivery_service/repository/DeliveryRepository.java`
- `src/main/java/com/example/delivery_service/repository/NotificationRepository.java`
- `src/main/java/com/example/delivery_service/service/CampusLocationService.java`
- `src/main/java/com/example/delivery_service/service/DeliveryService.java`
- `src/main/java/com/example/delivery_service/service/NotificationService.java`
- `src/main/resources/application.properties`
- `src/test/java/com/example/delivery_service/DeliveryFlowIntegrationTest.java`
- `src/test/java/com/example/delivery_service/model/DeliveryTest.java`
- `src/test/java/com/example/delivery_service/repository/RepositoryTest.java`
- `src/test/java/com/example/delivery_service/service/DeliveryServiceTest.java`
- `src/test/java/com/example/delivery_service/service/NotificationServiceTest.java`

**order-service**
- `pom.xml`
- `src/main/java/com/example/order_service/OrderServiceApplication.java`
- `src/main/java/com/example/order_service/client/Integrations.java`
- `src/main/java/com/example/order_service/client/RemoteClients.java`
- `src/main/java/com/example/order_service/controller/OrderController.java`
- `src/main/java/com/example/order_service/dto/Contracts.java`
- `src/main/java/com/example/order_service/model/Cart.java`
- `src/main/java/com/example/order_service/model/Order.java`
- `src/main/java/com/example/order_service/repository/CartRepository.java`
- `src/main/java/com/example/order_service/repository/OrderRepository.java`
- `src/main/java/com/example/order_service/service/Actor.java`
- `src/main/java/com/example/order_service/service/OrderService.java`
- `src/main/java/com/example/order_service/service/OrderWriter.java`
- `src/main/resources/application.properties`
- `src/test/java/com/example/order_service/client/IntegrationsTest.java`

**payment-service**
- `README.md`
- `pom.xml`
- `src/main/java/com/example/payment_service/PaymentServiceApplication.java`
- `src/main/java/com/example/payment_service/aspect/DiscountAspect.java`
- `src/main/java/com/example/payment_service/controller/CouponController.java`
- `src/main/java/com/example/payment_service/controller/PaymentController.java`
- `src/main/java/com/example/payment_service/dto/Contracts.java`
- `src/main/java/com/example/payment_service/model/Coupon.java`
- `src/main/java/com/example/payment_service/model/Payment.java`
- `src/main/java/com/example/payment_service/repository/PaymentRepository.java`
- `src/main/java/com/example/payment_service/service/CouponService.java`
- `src/main/java/com/example/payment_service/service/PaymentService.java`
- `src/main/resources/application.properties`
- `src/test/java/com/example/payment_service/aspect/DiscountAspectTest.java`
- `src/test/java/com/example/payment_service/service/PaymentServiceTest.java`

**restaurant-service**
- `README.md`
- `pom.xml`
- `src/main/java/com/example/restaurant_service/DataSeeder.java`
- `src/main/java/com/example/restaurant_service/RestaurantServiceApplication.java`
- `src/main/java/com/example/restaurant_service/controller/MenuItemController.java`
- `src/main/java/com/example/restaurant_service/controller/RestaurantController.java`
- `src/main/java/com/example/restaurant_service/dto/RestaurantRequests.java`
- `src/main/java/com/example/restaurant_service/model/MenuItem.java`
- `src/main/java/com/example/restaurant_service/model/Restaurant.java`
- `src/main/java/com/example/restaurant_service/security/Actor.java`
- `src/main/java/com/example/restaurant_service/service/MenuItemService.java`
- `src/main/java/com/example/restaurant_service/service/RestaurantService.java`
- `src/main/resources/application.properties`

**scripts**
- `demo.ps1`
- `start-all.ps1`

**user-service**
- `README.md`
- `src/main/java/com/example/user_service/UserServiceApplication.java`
- `src/main/java/com/example/user_service/service/AdminUserService.java`
- `src/main/java/com/example/user_service/service/ProfileService.java`
- `src/main/resources/application.properties`
- `src/test/java/com/example/user_service/AdminUserTest.java`

### Created (41)

**api-gateway**
- `src/main/java/com/example/api_gateway/GatewayErrors.java`
- `src/main/java/com/example/api_gateway/GatewayExceptionHandler.java`
- `src/main/resources/campusdash-dev.p12`

**campusdash-common**
- `src/main/java/com/example/campusdashcommon/AuditRecord.java`
- `src/main/java/com/example/campusdashcommon/AuditRecordController.java`
- `src/main/java/com/example/campusdashcommon/AuditRecordRepository.java`
- `src/main/java/com/example/campusdashcommon/AuditRecordStore.java`
- `src/main/java/com/example/campusdashcommon/AuditedAction.java`
- `src/main/java/com/example/campusdashcommon/PerformanceAspect.java`
- `src/main/java/com/example/campusdashcommon/RecentOrders.java`
- `src/test/java/com/example/campusdashcommon/AuditAspectTest.java`
- `src/test/java/com/example/campusdashcommon/CurrentUserTest.java`
- `src/test/java/com/example/campusdashcommon/PerformanceAspectTest.java`
- `src/test/java/com/example/campusdashcommon/TransactionAspectTest.java`

**delivery-service**
- `src/main/java/com/example/delivery_service/model/NotificationRead.java`
- `src/main/java/com/example/delivery_service/repository/NotificationReadRepository.java`
- `src/main/resources/application-sqlserver.properties`
- `src/main/resources/db/migration/h2/V2__courier_notices_reads_audit.sql`
- `src/main/resources/db/migration/sqlserver/V2__courier_notices_reads_audit.sql`
- `src/test/resources/config/application.properties`

**order-service**
- `src/main/java/com/example/order_service/model/OutgoingMessage.java`
- `src/main/java/com/example/order_service/repository/OutgoingMessageRepository.java`
- `src/main/java/com/example/order_service/service/DatabaseRecentOrders.java`
- `src/main/java/com/example/order_service/service/KeyedLocks.java`
- `src/main/java/com/example/order_service/service/MessageSender.java`
- `src/test/java/com/example/order_service/OrderFlowIntegrationTest.java`
- `src/test/java/com/example/order_service/model/OrderStatusTest.java`
- `src/test/java/com/example/order_service/service/KeyedLocksTest.java`
- `src/test/resources/config/application.properties`

**payment-service**
- `src/main/java/com/example/payment_service/client/StudentStatus.java`
- `src/main/java/com/example/payment_service/client/UserClient.java`
- `src/main/java/com/example/payment_service/controller/DiscountRuleController.java`
- `src/main/java/com/example/payment_service/dto/DiscountContracts.java`
- `src/main/java/com/example/payment_service/model/DiscountRules.java`
- `src/main/java/com/example/payment_service/repository/DiscountRulesRepository.java`
- `src/main/java/com/example/payment_service/service/DiscountRuleService.java`
- `src/test/java/com/example/payment_service/PaymentAdminIntegrationTest.java`
- `src/test/resources/config/application.properties`

**restaurant-service**
- `src/test/java/com/example/restaurant_service/RestaurantAdminIntegrationTest.java`
- `src/test/resources/config/application.properties`

**user-service**
- `src/test/resources/config/application.properties`

### Deleted (42)

**delivery-service**
- `src/main/java/com/example/campusdashcommon/ApiError.java`
- `src/main/java/com/example/campusdashcommon/ApiException.java`
- `src/main/java/com/example/campusdashcommon/ExceptionHandlingAspect.java`
- `src/main/java/com/example/campusdashcommon/GlobalExceptionHandler.java`
- `src/main/java/com/example/campusdashcommon/Retry.java`
- `src/main/java/com/example/campusdashcommon/RetryAspect.java`
- `src/main/java/com/example/campusdashcommon/Throttled.java`
- `src/main/java/com/example/campusdashcommon/ThrottlingAspect.java`
- `src/main/java/com/example/delivery_service/security/Actor.java`
- `src/main/java/com/example/delivery_service/security/Role.java`
- `src/main/resources/application-h2.properties`
- `src/test/java/com/example/campusdashcommon/ExceptionHandlingAspectTest.java`
- `src/test/java/com/example/campusdashcommon/RetryAspectTest.java`
- `src/test/java/com/example/campusdashcommon/ThrottlingAspectTest.java`
- `src/test/java/com/example/delivery_service/security/ActorTest.java`

**order-service**
- `src/main/java/com/example/campusdashcommon/ApiError.java`
- `src/main/java/com/example/campusdashcommon/ApiException.java`
- `src/main/java/com/example/campusdashcommon/Atomic.java`
- `src/main/java/com/example/campusdashcommon/AuditAspect.java`
- `src/main/java/com/example/campusdashcommon/Audited.java`
- `src/main/java/com/example/campusdashcommon/ExceptionHandlingAspect.java`
- `src/main/java/com/example/campusdashcommon/GlobalExceptionHandler.java`
- `src/main/java/com/example/campusdashcommon/Retry.java`
- `src/main/java/com/example/campusdashcommon/RetryAspect.java`
- `src/main/java/com/example/campusdashcommon/Throttled.java`
- `src/main/java/com/example/campusdashcommon/ThrottlingAspect.java`
- `src/main/java/com/example/campusdashcommon/TransactionAspect.java`

**payment-service**
- `src/main/java/com/example/campusdashcommon/ApiError.java`
- `src/main/java/com/example/campusdashcommon/ApiException.java`
- `src/main/java/com/example/campusdashcommon/ExceptionHandlingAspect.java`
- `src/main/java/com/example/campusdashcommon/GlobalExceptionHandler.java`
- `src/main/java/com/example/campusdashcommon/PerformanceAspect.java`
- `src/main/java/com/example/payment_service/security/Actor.java`
- `src/main/java/com/example/payment_service/security/Role.java`
- `src/test/java/com/example/campusdashcommon/PerformanceAspectTest.java`

**restaurant-service**
- `src/main/java/com/example/campusdashcommon/ApiError.java`
- `src/main/java/com/example/campusdashcommon/ApiException.java`
- `src/main/java/com/example/campusdashcommon/ExceptionHandlingAspect.java`
- `src/main/java/com/example/campusdashcommon/GlobalExceptionHandler.java`
- `src/main/java/com/example/campusdashcommon/PerformanceAspect.java`
- `src/main/java/com/example/restaurant_service/security/Role.java`
- `src/test/java/com/example/campusdashcommon/PerformanceAspectTest.java`
