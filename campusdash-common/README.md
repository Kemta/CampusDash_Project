# campusdash-common

The shared aspects of CampusDash, as one Maven library. Owner: Member 2.

| Order | Aspect | Applied to | Owner |
|---|---|---|---|
| -400 | ExceptionHandlingAspect + GlobalExceptionHandler | all `@RestController`s | Mohamed Amir |
| -350 | PerformanceAspect | all `@RestController`s and `@Service`s in `com.example` | Member 3 |
| -300 | **SecurityAspect** | methods with `@RequiresRole` | Member 2 |
| -250 | **LoggingAspect** | all methods of `@Service` classes in `com.example` | Member 2 |
| -200 | ThrottlingAspect | methods with `@Throttled` | Mohamed Amir |
| -100 | RetryAspect | methods with `@Retry` | Mohamed Amir |
| 0 | TransactionAspect | methods with `@Atomic` | Member 1 |
| 10 | AuditAspect | methods with `@Audited` (orders) or `@AuditedAction` (admin actions) | Member 1 |

The lower order runs first (outermost). DiscountAspect (Member 3, order -50) is in
payment-service, the only service that calculates prices.

## Build

```
mvnw.cmd install -pl campusdash-common
```
This runs the tests and puts the jar in your local Maven repository (`.m2`). Do it on every computer that builds
a service, and again after every change to this project.

## Use it in a service

1. Add the dependency:
   ```xml
   <dependency>
       <groupId>com.example</groupId>
       <artifactId>campusdash-common</artifactId>
       <version>1.0.0</version>
   </dependency>
   ```
2. Scan the package: `@SpringBootApplication(scanBasePackages = {"com.example.your_service", "com.example.campusdashcommon"})`
3. For the audit log of admin actions, let JPA find its table too and choose its address:
   `@AutoConfigurationPackage(basePackages = {"com.example.your_service", "com.example.campusdashcommon"})` and
   `campusdash.audit.path=/api/admin/audit/your-things`. order-service has its own audit log and does not need this.

The service needs a database (Spring Data JPA), because TransactionAspect needs a transaction manager.

## Check a role

```java
@RequiresRole(Role.ADMIN)
@GetMapping("/api/users")
public List<UserResponse> list() { ... }
```
The user comes from the headers `X-User-Id`, `X-Role` and `X-Restaurant-Id` that the API Gateway sets after checking
the token. To read the user in code: `CurrentUser.from(request)`.

| Situation | Answer |
|---|---|
| headers missing or invalid | `401 MISSING_IDENTITY` |
| wrong role | `403 ROLE_NOT_ALLOWED` |

`@RequiresRole` checks only the role. Whether an order belongs to this customer is still checked in the service.

## Record an admin action (NFR-07)

```java
@Atomic
@AuditedAction(action = "COUPON_EXPIRED", target = "COUPON", id = "#code", before = "@couponRepository...")
```
`id`, `before` and `after` are SpEL; `after` is the result by default. Who, when, the old and the new value are saved in
the same transaction as the change, so a failed change leaves no record. ADMIN reads them at `campusdash.audit.path`.

## Retry and throttling

- `@Retry` repeats calls that failed temporarily, never a 4xx. `@Retry(whenResult = "#result?.status() == 'FAILED'")`
  also repeats when the result says so (a declined payment).
- `@Throttled(key = "...")` counts in memory. A bean of type `RecentOrders` makes it count in a shared database
  instead, so several instances of a service share one limit.

## Logging

```
--> AuthService.login(request=LoginRequest[campusId=23P0001, password=***])
<-- AuthService.login: LoginResponse[userId=7, token=***]
```
Values named password, token, secret, hash and similar are hidden. Objects that are not records are logged by class
name only.
