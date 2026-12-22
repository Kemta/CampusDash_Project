# campusdash-common

The shared aspects of CampusDash, as one Maven library. Owner: Member 2.

| Order | Aspect | Applied to | Owner |
|---|---|---|---|
| -400 | ExceptionHandlingAspect + GlobalExceptionHandler | all `@RestController`s | Member 4 |
| -300 | **SecurityAspect** | methods with `@RequiresRole` | Member 2 |
| -250 | **LoggingAspect** | all methods of `@Service` classes in `com.example` | Member 2 |
| -200 | ThrottlingAspect | methods with `@Throttled` | Member 4 |
| -100 | RetryAspect | methods with `@Retry` | Member 4 |
| 0 | TransactionAspect | methods with `@Atomic` | Member 1 |
| 10 | AuditAspect | methods with `@Audited` | Member 1 |

The lower order runs first (outermost). DiscountAspect and PerformanceAspect (Member 3) are not here yet.

## Build

```
mvnw.cmd install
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
3. If the service has its own copy of `com/example/campusdashcommon`, delete that copy. Keep only one of the two.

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

## Logging

```
--> AuthService.login(request=LoginRequest[campusId=23P0001, password=***])
<-- AuthService.login: LoginResponse[userId=7, token=***]
```
Values named password, token, secret, hash and similar are hidden. Objects that are not records are logged by class
name only.
