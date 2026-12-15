# CampusDash – Delivery & Notification Service (Member 4)

Port **8085**. Covers FR-25 to FR-30, UC-12, UC-13, UC-17 and sequence diagram 8.3, plus the three aspects
assigned to Member 4: **ThrottlingAspect**, **RetryAspect** and **ExceptionHandlingAspect**.

Versions match the team's order-service: Java 17, Spring Boot 4.2.0, Spring Cloud 2026.0.0, springdoc 3.2.1.

## Project structure

```
src/main/java/com/example/
├── campusdashcommon/            shared aspects (same package as order-service's TransactionAspect/AuditAspect)
│   ├── ThrottlingAspect, Throttled          rush-hour limit on place order
│   ├── RetryAspect, Retry                   retry of payment / inter-service calls
│   ├── ExceptionHandlingAspect              @AfterThrowing on all controllers
│   └── GlobalExceptionHandler, ApiException, ApiError   @ControllerAdvice + error format
└── delivery_service/
    ├── DeliveryServiceApplication           also the Clock bean and OpenAPI info
    ├── controller/   DeliveryController, CampusLocationController, NotificationController
    ├── service/      DeliveryService, CampusLocationService, NotificationService
    ├── repository/   DeliveryRepository, CampusLocationRepository, NotificationRepository
    ├── model/        Delivery, CampusLocation, Notification + enums
    ├── dto/          Contracts (request/response records)
    ├── client/       OrderServiceClient (Feign), OrderServiceAdapter (@Retry)
    └── security/     Actor, Role (identity headers; temporary role check)
src/main/resources/db/migration/{sqlserver,h2}/   Flyway schema
database/sqlserver/01-create-database.sql         one-time SQL Server setup
```

The API is described in [docs/DELIVERY-API.md](docs/DELIVERY-API.md). How it is wired to order-service, and what Members 1–3 still need to do, is in
[docs/INTEGRATION-CONTRACTS.md](docs/INTEGRATION-CONTRACTS.md).

## Run

### With SQL Server (default)

1. SQL Server 2019 or later with SQL Server authentication enabled.
2. Create the database and login once, as `sa`:
   ```
   sqlcmd -S localhost -U sa -P "<sa password>" -C -v APP_PASSWORD="<app password>" -i database/sqlserver/01-create-database.sql
   ```
   For a named instance use `-S localhost\SQLEXPRESS` and enable TCP/IP in SQL Server Configuration Manager.
3. Start the service; Flyway creates the tables:
   ```
   set DELIVERY_DB_PASSWORD=<app password>
   mvnw spring-boot:run
   ```

| Variable | Default |
|---|---|
| `DELIVERY_DB_URL` | `jdbc:sqlserver://localhost:1433;databaseName=campusdash_delivery;encrypt=true;trustServerCertificate=true` |
| `DELIVERY_DB_USERNAME` | `campusdash_delivery_app` |
| `DELIVERY_DB_PASSWORD` | (empty) |
| `ORDER_SERVICE_URL` | `http://localhost:8083` |
| `CAMPUSDASH_MOCK` | `false` (`true` in the h2 profile): do not call order-service |

### Without SQL Server (development)

```
mvnw spring-boot:run -Dspring-boot.run.profiles=h2
```
In-memory H2 with four sample campus locations; order-service is not called (`campusdash.mock=true`).

Swagger UI: http://localhost:8085/swagger-ui.html – OpenAPI: http://localhost:8085/v3/api-docs

## Configuration of the aspects

| Property | Default | Meaning |
|---|---|---|
| `campusdash.retry.max-attempts` | 3 | attempts in total |
| `campusdash.retry.initial-backoff` | 500ms | wait after the first failure |
| `campusdash.retry.multiplier` | 2.0 | the wait is multiplied after each further failure |
| `campusdash.throttling.max-orders` | 20 | orders per restaurant per window |
| `campusdash.throttling.window` | 10m | sliding window |
| `campusdash.throttling.peak-start` / `peak-end` | 12:00 / 14:00 | peak hours (end exclusive), server time zone |

Throttling keeps its counters in memory, so with several instances of order-service each instance applies its
own limit.

## Tests

```
mvnw test
```
- Aspect unit tests with `AspectJProxyFactory`: `ThrottlingAspectTest`, `RetryAspectTest`, `ExceptionHandlingAspectTest`
- Unit tests: `DeliveryTest`, `ActorTest`, `DeliveryServiceTest`, `NotificationServiceTest`
- `RepositoryTest`: Flyway migration + Hibernate schema validation on H2, optimistic locking, unique constraints,
  notification visibility
- `DeliveryFlowIntegrationTest`: the whole service with a WireMock order-service (full flow of diagram 8.3,
  concurrent accept, retry, error responses, locations, notifications)
