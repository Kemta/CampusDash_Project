# CampusDash – Restaurant & Menu Service (Member 3)

Port **8082**. Covers FR-06 to FR-11. Java 17, Spring Boot 4.2.0, Spring Cloud 2026.0.0, H2 (file `data/restaurants.mv.db`).

## Run
Build campusdash-common once first (`mvnw install -pl campusdash-common` in the project folder).

In IntelliJ run `RestaurantServiceApplication`. Swagger UI: http://localhost:8082/swagger-ui.html

Sample data at startup: restaurant 1 "Campus Cafeteria" (open) with items 101 Chicken Sandwich 60.00,
102 French Fries 25.00 and 103 Orange Juice 20.00 (the same data as order-service's mock).

## Endpoints
| Method | Path | Who |
|---|---|---|
| GET | /api/admin/audit/restaurants | ADMIN: who changed which restaurant or menu item |
| POST | /api/menu/validate | order-service (service to service, FR-13) |
| GET | /api/restaurants, /api/restaurants/{id} | anyone |
| POST, PUT, DELETE | /api/restaurants, /api/restaurants/{id} | ADMIN (DELETE only deactivates) |
| PATCH | /api/restaurants/{id}/open and /close | ADMIN or staff of that restaurant |
| GET | /api/restaurants/{id}/menu?search=&category= | anyone |
| POST, PUT, DELETE | /api/restaurants/{id}/menu/{itemId} | ADMIN or staff of that restaurant |
| PATCH | /api/restaurants/{id}/menu/{itemId}/availability | ADMIN or staff of that restaurant |

Protected endpoints read the headers X-User-Id, X-Role and X-Restaurant-Id (set by the API Gateway).
The role is checked by `@RequiresRole` (SecurityAspect); that staff only change their own restaurant is checked in the
service. A restaurant has a `location`, a free text such as "Student Center, ground floor".

## Aspects
All from campusdash-common:
- ExceptionHandlingAspect / GlobalExceptionHandler (shared, Mohamed Amir): one error format for all services.
- PerformanceAspect (Member 3): times every controller and service method and logs a WARN
  `SLOW CALL ...` at `campusdash.performance.slow-threshold-ms` (default 1000 ms).

## Tests
Run `src/test/java` in IntelliJ, or `mvnw test -pl restaurant-service -am` in the project folder.