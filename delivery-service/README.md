# CampusDash – Delivery & Notification Service (Mohamed Amir)

Port **8085**. Covers FR-25 to FR-30, UC-12, UC-13, UC-17 and sequence diagram 8.3, plus the three aspects
assigned to Mohamed Amir: **ThrottlingAspect**, **RetryAspect** and **ExceptionHandlingAspect**.

Versions match the team's order-service: Java 17, Spring Boot 4.2.0, Spring Cloud 2026.0.0, springdoc 3.2.1.

## Project structure

```
src/main/java/com/example/
└── delivery_service/
    ├── DeliveryServiceApplication           also the Clock bean and OpenAPI info
    ├── controller/   DeliveryController, CampusLocationController, NotificationController
    ├── service/      DeliveryService, CampusLocationService, NotificationService
    ├── repository/   DeliveryRepository, CampusLocationRepository, NotificationRepository, NotificationReadRepository
    ├── model/        Delivery, CampusLocation, Notification, NotificationRead + enums
    ├── dto/          Contracts (request/response records)
    └── client/       OrderServiceClient (Feign), OrderServiceAdapter (@Retry)
src/main/resources/db/migration/{sqlserver,h2}/   Flyway schema
../database/sqlserver/01-create-database.sql      one-time SQL Server setup
```

The aspects, `@RequiresRole` and `CurrentUser` come from [campusdash-common](../campusdash-common/README.md).

The API is described in [docs/DELIVERY-API.md](../docs/DELIVERY-API.md). How it is wired to order-service is in
[docs/INTEGRATION-CONTRACTS.md](../docs/INTEGRATION-CONTRACTS.md) (the original design document; DELIVERY-API.md has the
current fields).

## Run

All commands on this page are for the project folder. Build `campusdash-common` once first
(`mvnw install -pl campusdash-common`), then:

```
mvnw spring-boot:run -pl delivery-service
```
H2 file database (`data/deliveries.mv.db`) with four sample campus locations. The service calls order-service; set `CAMPUSDASH_MOCK=true` to run it alone.

Swagger UI: http://localhost:8085/swagger-ui.html – OpenAPI: http://localhost:8085/v3/api-docs

### With SQL Server (optional)

Tested on SQL Server 2022 Express on 2026-12-23, using databases with other names.

The database `campusdash_delivery` must be new or empty. If it already has tables from somewhere else, the script
keeps it and the service stops at startup ("Found non-empty schema(s)"). In that case use another database name in
the script and in `DELIVERY_DB_URL`.

1. SQL Server 2019 or later with SQL Server authentication enabled.
2. Create the database and login once, as `sa`:
   ```
   sqlcmd -S localhost -U sa -P "<sa password>" -C -v APP_PASSWORD="<app password>" -i database/sqlserver/01-create-database.sql
   ```
   For a named instance use `-S localhost\SQLEXPRESS` and enable TCP/IP in SQL Server Configuration Manager.
3. Start the service; Flyway creates the tables:
   ```
   set DELIVERY_DB_PASSWORD=<app password>
   mvnw spring-boot:run -pl delivery-service -Dspring-boot.run.profiles=sqlserver
   ```

| Variable | Default |
|---|---|
| `DELIVERY_DB_URL` | `jdbc:sqlserver://localhost:1433;databaseName=campusdash_delivery;encrypt=true;trustServerCertificate=true` |
| `DELIVERY_DB_USERNAME` | `campusdash_delivery_app` |
| `DELIVERY_DB_PASSWORD` | (empty) |
| `ORDER_SERVICE_URL` | `http://127.0.0.1:8083` |
| `CAMPUSDASH_MOCK` | `false`; `true`: do not call order-service |

## Configuration of the aspects

| Property | Default | Meaning |
|---|---|---|
| `campusdash.retry.max-attempts` | 3 | attempts in total |
| `campusdash.retry.initial-backoff` | 500ms | wait after the first failure |
| `campusdash.retry.multiplier` | 2.0 | the wait is multiplied after each further failure |
| `campusdash.throttling.max-orders` | 20 | orders per restaurant per window |
| `campusdash.throttling.window` | 10m | sliding window |
| `campusdash.throttling.peak-start` / `peak-end` | 12:00 / 14:00 | peak hours (end exclusive), server time zone |

order-service counts the orders in its database, so all its instances share one limit.

## Tests

```
mvnw test -pl delivery-service -am
```
- The unit tests of the aspects are in campusdash-common.
- Unit tests: `DeliveryTest`, `DeliveryServiceTest`, `NotificationServiceTest`
- `RepositoryTest`: Flyway migration + Hibernate schema validation on H2, optimistic locking, unique constraints,
  notification visibility
- `DeliveryFlowIntegrationTest`: the whole service with a WireMock order-service (full flow of diagram 8.3,
  concurrent accept, retry, error responses, locations, notifications)
