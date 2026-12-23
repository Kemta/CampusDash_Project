# CampusDash – Restaurant & Menu Service (Member 3)

Port **8082**. Covers FR-06 to FR-11. Java 17, Spring Boot 4.2.0, Spring Cloud 2026.0.0, H2 in memory.

## Run
In IntelliJ run `RestaurantServiceApplication`. Swagger UI: http://localhost:8082/swagger-ui.html

Sample data at startup: restaurant 1 "Campus Cafeteria" (open) with items 101 Chicken Sandwich 60.00,
102 French Fries 25.00 and 103 Orange Juice 20.00 (the same data as order-service's mock).

## Endpoints
| Method | Path | Who |
|---|---|---|
| POST | /api/menu/validate | order-service (service to service, FR-13) |
| GET | /api/restaurants, /api/restaurants/{id} | anyone |
| POST, PUT, DELETE | /api/restaurants, /api/restaurants/{id} | ADMIN (DELETE only deactivates) |
| PATCH | /api/restaurants/{id}/open and /close | ADMIN or staff of that restaurant |
| GET | /api/restaurants/{id}/menu?search=&category= | anyone |
| POST, PUT, DELETE | /api/restaurants/{id}/menu/{itemId} | ADMIN or staff of that restaurant |
| PATCH | /api/restaurants/{id}/menu/{itemId}/availability | ADMIN or staff of that restaurant |

Protected endpoints read the headers X-User-Id, X-Role and X-Restaurant-Id (set by the API Gateway).
This is a temporary role check until Member 2's SecurityAspect is available.

## Aspects
- ExceptionHandlingAspect / GlobalExceptionHandler (shared, Member 4): one error format for all services.
- PerformanceAspect (Member 3): times every controller and service method and logs a WARN
  `SLOW CALL ...` at `campusdash.performance.slow-threshold-ms` (default 1000 ms).

## Tests
Run `src/test/java` in IntelliJ, or `mvnw test`.